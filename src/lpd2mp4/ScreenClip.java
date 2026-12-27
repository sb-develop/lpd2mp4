package lpd2mp4;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Reads an AVI screen recording in the LSGC codec. Frames must be fetched in rising order. */
final class ScreenClip {
   private static final int IDENTITY_FRAME = 127;
   private static final int HAS_MOTION = 0x0100;
   private static final int HAS_POINTER = 0x0400;
   private static final int HAS_CLICKS = 0x0800;
   private static final int CLICK_MARK = 0x74;
   private static final int RGB24 = -24;
   private static final int MAX_SIDE = 8192;
   private static final int MAX_POINTER_SIDE = 1024;
   private static final int MAX_NESTING = 8;

   int width;
   int height;
   int damagedFrames;
   private double frameMs;
   private final ByteBuffer avi;
   private final List<int[]> frames = new ArrayList<>();
   private int videoStream = -1;
   private int streams;
   private String handler = "";

   private int[] screen;
   private int next;
   private BufferedImage current;
   private byte[] pointer;
   private int pointerX;
   private int pointerY;
   private int pointerW;
   private int pointerH;
   private final List<int[]> clicks = new ArrayList<>();

   ScreenClip(byte[] file) throws IOException {
      avi = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
      walk(0, file.length, 0);
      if (videoStream < 0 || width <= 0) throw new IOException("no video in screen clip");
      if (!handler.equalsIgnoreCase("LSGC")) throw new IOException("unsupported clip codec " + handler);
      if (width > MAX_SIDE || height < 1 || height > MAX_SIDE || !(frameMs > 0) || frameMs > 1e6 || frames.isEmpty()) {
         throw new IOException("damaged header in screen clip");
      }
      screen = new int[width * height];
   }

   int durationMs() {
      return (int) Math.round(frames.size() * frameMs);
   }

   int indexAt(int ms) {
      return Math.max(0, Math.min(frames.size() - 1, (int) (ms / frameMs)));
   }

   BufferedImage frame(int index) {
      while (next <= index) decode(frames.get(next++));
      if (current == null) current = render();
      return current;
   }

   private void walk(int from, int to, int depth) {
      int at = from;
      while (at + 8 <= to) {
         String id = tag(at);
         int size = avi.getInt(at + 4);
         if (size < 0 || at + 8L + size > to) size = to - at - 8;
         int body = at + 8;
         if (id.equals("RIFF") || id.equals("LIST")) {
            if (depth < MAX_NESTING) walk(body + 4, body + size, depth + 1);
         }
         else if (id.equals("strh")) {
            if (tag(body).equals("vids") && videoStream < 0) {
               videoStream = streams;
               handler = tag(body + 4);
               frameMs = 1000.0 * avi.getInt(body + 20) / avi.getInt(body + 24);
            }
            streams++;
         } else if (id.equals("strf") && videoStream == streams - 1) {
            width = avi.getInt(body + 4);
            height = Math.abs(avi.getInt(body + 8));
            if (!tag(body + 16).isBlank()) handler = tag(body + 16);
         } else if (id.equals(String.format("%02ddc", videoStream)) || id.equals(String.format("%02ddb", videoStream))) {
            frames.add(new int[] {body, size});
         }
         at = body + size + (size & 1);
      }
   }

   private String tag(int at) {
      StringBuilder s = new StringBuilder();
      for (int i = 0; i < 4; i++) s.append((char) (avi.get(at + i) & 255));
      return s.toString();
   }

   private void decode(int[] chunk) {
      clicks.clear();
      current = null;
      if (chunk[1] < 4) return;
      int type = avi.get(chunk[0] + 1);
      int flags = (avi.get(chunk[0] + 2) & 255) << 8 | avi.get(chunk[0] + 3) & 255;
      if (type == IDENTITY_FRAME) return;

      Inflater z = new Inflater();
      z.setInput(avi.array(), chunk[0] + 4, chunk[1] - 4);
      try {
         if ((flags & HAS_MOTION) != 0) moveArea(take(z, 12));
         int areas = take(z, 2).getShort();
         for (int i = 0; i < areas; i++) readArea(z);
         if ((flags & HAS_POINTER) != 0) readPointer(z);
         if ((flags & HAS_CLICKS) != 0) readClicks(z);
      } catch (DataFormatException | IndexOutOfBoundsException | NegativeArraySizeException e) {
         damagedFrames++;
      } finally {
         z.end();
      }
   }

   private static ByteBuffer take(Inflater z, int n) throws DataFormatException {
      byte[] b = new byte[n];
      for (int got = 0; got < n; ) {
         int k = z.inflate(b, got, n - got);
         if (k == 0) throw new DataFormatException("frame ends early");
         got += k;
      }
      return ByteBuffer.wrap(b);
   }

   private void moveArea(ByteBuffer b) {
      int x = b.getShort();
      int y = b.getShort();
      int w = b.getShort();
      int h = b.getShort();
      int dx = b.getShort();
      int dy = b.getShort();
      for (int i = 0; i < h; i++) {
         int row = dy > 0 ? y + h - 1 - i : y + i;
         System.arraycopy(screen, row * width + x, screen, (row + dy) * width + x + dx, w);
      }
   }

   private void readArea(Inflater z) throws DataFormatException {
      ByteBuffer b = take(z, 10);
      int x = b.getShort();
      int y = b.getShort();
      int w = b.getShort();
      int h = b.getShort();
      boolean rgb24 = b.get() == RGB24;
      for (int row = y; row < y + h; row++) {
         ByteBuffer line = take(z, w * (rgb24 ? 3 : 2));
         for (int col = x; col < x + w; col++) {
            int rgb;
            if (rgb24) {
               rgb = line.get() & 255 | (line.get() & 255) << 8 | (line.get() & 255) << 16;
            } else {
               int v = line.getShort();
               rgb = (v & 0x7c00) << 9 | (v & 0x03e0) << 6 | (v & 0x001f) << 3 | 0x070707;
            }
            screen[row * width + col] = rgb;
         }
      }
   }

   private void readPointer(Inflater z) throws DataFormatException {
      ByteBuffer b = take(z, 10);
      pointerX = b.getShort();
      pointerY = b.getShort();
      pointerW = b.getShort();
      pointerH = b.getShort();
      if (pointerW < 0 || pointerH < 0 || pointerW > MAX_POINTER_SIDE || pointerH > MAX_POINTER_SIDE) throw new DataFormatException("pointer size");
      b.get();
      if ((b.get() & 255) == 255) pointer = take(z, pointerW * pointerH * 4).array();
   }

   private void readClicks(Inflater z) throws DataFormatException {
      ByteBuffer b = take(z, 2);
      if ((b.get() & 255) != CLICK_MARK) return;
      int count = b.get() & 255;
      if (count == 0) return;
      ByteBuffer c = take(z, count * 6);
      for (int i = 0; i < count; i++) {
         clicks.add(new int[] {c.getShort(), c.getShort(), (c.get() & 255) == 255 ? 0xFF0000 : 0x0000FF, c.get() & 255});
      }
   }

   /** The stored picture is bottom-up; pointer and click positions count from the top. */
   private BufferedImage render() {
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < height; y++) image.setRGB(0, height - 1 - y, width, 1, screen, y * width, width);
      java.awt.Graphics2D g = image.createGraphics();
      for (int[] c : clicks) {
         g.setColor(new java.awt.Color(c[2]));
         g.drawOval(c[0] - c[3], c[1] - c[3], 2 * c[3] - 1, 2 * c[3] - 1);
      }
      g.dispose();
      if (pointer != null && pointer.length == pointerW * pointerH * 4) {
         for (int y = 0; y < pointerH; y++) {
            for (int x = 0; x < pointerW; x++) {
               int i = 4 * (y * pointerW + x);
               int px = pointerX + x;
               int py = pointerY + y;
               if (pointer[i + 3] != -1 || px < 0 || py < 0 || px >= width || py >= height) continue;
               image.setRGB(px, py, pointer[i] & 255 | (pointer[i + 1] & 255) << 8 | (pointer[i + 2] & 255) << 16);
            }
         }
      }
      return image;
   }
}
