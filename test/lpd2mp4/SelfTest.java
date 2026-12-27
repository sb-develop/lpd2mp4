package lpd2mp4;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.zip.Deflater;

/** Tests with generated data, because real recordings cannot be published. */
public final class SelfTest {
   private static final int FRAME = 8 * 44;
   private static final int FRAMES_PER_BLOCK = 313;

   public static void main(String[] args) throws Exception {
      soundSurvivesRoundTrip();
      damagedBlockBecomesSilenceAndKeepsTiming();
      screenClipShowsAreasPointerAndIdenticalFrames();
      damagedClipFrameKeepsLastPicture();
      quietSoundIsDoubledExactly();
      missingFontStyleIsNoticed();
      System.out.println("all tests passed");
   }

   private static void soundSurvivesRoundTrip() throws Exception {
      short[] tone = tone(FRAMES_PER_BLOCK * 2 + 10);
      Aqs aqs = new Aqs(encode(tone, -1));
      check(aqs.rate == 22050 && aqs.channels == 1 && aqs.sampleBytes == 2, "sound header");
      check(aqs.lostFrames == 0, "no loss expected");
      check(Arrays.equals(tone, samples(aqs)), "decoded sound differs");
   }

   private static void damagedBlockBecomesSilenceAndKeepsTiming() throws Exception {
      short[] tone = tone(FRAMES_PER_BLOCK * 3);
      Aqs aqs = new Aqs(encode(tone, 1));
      short[] got = samples(aqs);
      int block = FRAMES_PER_BLOCK * FRAME;
      check(got.length == tone.length, "length changed");
      check(aqs.lostFrames > 0 && aqs.lostFrames <= FRAMES_PER_BLOCK, "loss not reported");
      check(Arrays.equals(Arrays.copyOfRange(tone, 0, block), Arrays.copyOfRange(got, 0, block)), "block before damage");
      check(Arrays.equals(Arrays.copyOfRange(tone, 2 * block, 3 * block), Arrays.copyOfRange(got, 2 * block, 3 * block)), "block after damage");
      check(got[2 * block - 1] == 0, "damaged part is not silent");
   }

   private static void screenClipShowsAreasPointerAndIdenticalFrames() throws Exception {
      int w = 8;
      int h = 6;
      ByteBuffer key = ByteBuffer.allocate(2 + 10 + w * h * 3);
      key.putShort((short) 1).putShort((short) 0).putShort((short) 0).putShort((short) w).putShort((short) h).put((byte) -24).put((byte) 0);
      for (int i = 0; i < w * h; i++) key.put(new byte[] {10, 20, 30});
      ByteBuffer delta = ByteBuffer.allocate(2 + 10 + 2 + 10 + 4);
      delta.putShort((short) 1).putShort((short) 2).putShort((short) 0).putShort((short) 1).putShort((short) 1).put((byte) -15).put((byte) 0);
      delta.putShort((short) 0x7C00);
      delta.putShort((short) 5).putShort((short) 1).putShort((short) 1).putShort((short) 1).put((byte) -1).put((byte) -1);
      delta.put(new byte[] {1, 2, 3, -1});

      ScreenClip clip = new ScreenClip(avi(w, h, frame(0, 0, key.array()), frame(2, 0x0400, delta.array()), new byte[] {1, 127, 0, 0}));
      check(clip.durationMs() == 300, "clip duration " + clip.durationMs());
      check((clip.frame(0).getRGB(0, 0) & 0xFFFFFF) == 0x1E140A, "key frame colour");
      for (int f = 1; f <= 2; f++) {
         check((clip.frame(f).getRGB(2, h - 1) & 0xFFFFFF) == 0xFF0707, "changed pixel, stored bottom-up, frame " + f);
         check((clip.frame(f).getRGB(5, 1) & 0xFFFFFF) == 0x030201, "pointer, counted from the top, frame " + f);
         check((clip.frame(f).getRGB(0, 0) & 0xFFFFFF) == 0x1E140A, "unchanged pixel, frame " + f);
      }
   }

   private static void damagedClipFrameKeepsLastPicture() throws Exception {
      ByteBuffer key = ByteBuffer.allocate(2 + 10 + 4 * 4 * 3);
      key.putShort((short) 1).putShort((short) 0).putShort((short) 0).putShort((short) 4).putShort((short) 4).put((byte) -24).put((byte) 0);
      for (int i = 0; i < 16; i++) key.put(new byte[] {10, 20, 30});
      ByteBuffer outside = ByteBuffer.allocate(2 + 10 + 3);
      outside.putShort((short) 1).putShort((short) 0).putShort((short) 900).putShort((short) 1).putShort((short) 1).put((byte) -24).put((byte) 0);
      ScreenClip clip = new ScreenClip(avi(4, 4, frame(0, 0, key.array()), frame(2, 0, outside.array()), new byte[] {1, 2, 0, 0, 9, 9, 9}));
      check((clip.frame(2).getRGB(0, 0) & 0xFFFFFF) == 0x1E140A, "picture after damaged frames");
      check(clip.damagedFrames == 2, "damaged frames counted: " + clip.damagedFrames);
   }

   private static void quietSoundIsDoubledExactly() throws Exception {
      short[] tone = tone(FRAMES_PER_BLOCK);
      Aqs aqs = new Aqs(encode(tone, -1));
      aqs.amplify(12);
      short[] got = samples(aqs);
      check(aqs.doublings == 2, "doublings " + aqs.doublings);
      for (int i = 0; i < tone.length; i++) check(got[i] == tone[i] * 4, "sample " + i);
      aqs.amplify(12);
      check(aqs.pcm.length == tone.length * 2 && samples(aqs)[5] == got[5] * 2, "gain has to stop before the sound is cut");
   }

   private static short[] tone(int frames) {
      short[] s = new short[frames * FRAME];
      for (int i = 0; i < s.length; i++) s[i] = (short) (3000 * Math.sin(i / 9.0) + 1);
      return s;
   }

   private static short[] samples(Aqs aqs) {
      short[] s = new short[aqs.pcm.length / 2];
      ByteBuffer.wrap(aqs.pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
      return s;
   }

   private static byte[] encode(short[] sound, int damagedBlock) {
      int frames = sound.length / FRAME;
      int blocks = (frames + FRAMES_PER_BLOCK - 1) / FRAMES_PER_BLOCK;
      byte[][] body = new byte[blocks][];
      for (int b = 0; b < blocks; b++) {
         Bits bits = new Bits();
         int last = 0;
         for (int f = b * FRAMES_PER_BLOCK; f < Math.min(frames, (b + 1) * FRAMES_PER_BLOCK); f++) {
            bits.put(1, 3);
            bits.put(0, 5);
            for (int s = f * FRAME; s < (f + 1) * FRAME; s++) {
               int v = sound[s] - last;
               last = sound[s];
               int m = v < 0 ? ~v : v;
               int length = 32 - Integer.numberOfLeadingZeros(m);
               bits.put(0, length);
               bits.put(1, 1);
               if (length > 1) bits.put(m & (1 << length - 1) - 1, length - 1);
               bits.put(v < 0 ? 1 : 0, 1);
            }
         }
         body[b] = bits.bytes();
         if (b == damagedBlock) Arrays.fill(body[b], body[b].length / 2, body[b].length, (byte) 0);
      }
      Bits out = new Bits();
      out.put(0x61717366, 32);
      out.put(1, 8);
      out.put(1, 1);
      out.put(1, 4);
      out.put(2, 4);
      out.put(2, 3);
      out.put(1, 4);
      out.put(FRAME / 8, 8);
      out.put(frames, 32);
      out.put(0, 24);
      out.put(0, 8);
      out.put(blocks, 24);
      for (byte[] b : body) out.put(b.length, 24);
      out.align();
      for (int b = 0; b < blocks; b++) {
         out.put(Math.min(FRAMES_PER_BLOCK, frames - b * FRAMES_PER_BLOCK), 12);
         out.put(0xAA, 8);
         out.put(body[b].length, 20);
         for (byte x : body[b]) out.put(x & 255, 8);
      }
      return out.bytes();
   }

   private static byte[] frame(int type, int flags, byte[] content) {
      Deflater z = new Deflater();
      z.setInput(content);
      z.finish();
      byte[] packed = new byte[content.length + 100];
      int n = z.deflate(packed);
      z.end();
      return ByteBuffer.allocate(4 + n).put((byte) 1).put((byte) type).putShort((short) flags).put(packed, 0, n).array();
   }

   private static byte[] avi(int w, int h, byte[]... frames) throws Exception {
      ByteBuffer strh = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN);
      strh.put("vidsLSGC".getBytes(StandardCharsets.US_ASCII)).putInt(20, 1).putInt(24, 10);
      ByteBuffer strf = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN);
      strf.putInt(40).putInt(w).putInt(h).putShort((short) 1).putShort((short) 24).put("LSGC".getBytes(StandardCharsets.US_ASCII));
      ByteArrayOutputStream movi = new ByteArrayOutputStream();
      for (byte[] f : frames) movi.write(chunk("00dc", f));
      byte[] strl = list("LIST", "strl", chunk("strh", strh.array()), chunk("strf", strf.array()));
      return list("RIFF", "AVI ", list("LIST", "hdrl", strl), list("LIST", "movi", movi.toByteArray()));
   }

   private static byte[] list(String id, String type, byte[]... parts) throws Exception {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      o.write(type.getBytes(StandardCharsets.US_ASCII));
      for (byte[] p : parts) o.write(p);
      return chunk(id, o.toByteArray());
   }

   private static byte[] chunk(String id, byte[] body) {
      return ByteBuffer.allocate(8 + body.length + (body.length & 1)).order(ByteOrder.LITTLE_ENDIAN)
         .put(id.getBytes(StandardCharsets.US_ASCII)).putInt(body.length).put(body).array();
   }

   private static void missingFontStyleIsNoticed() {
      String objects = "<TEXTITEM font=\"Arial\" size=14 weight=bold slant=roman ttf=\"ARIAL.TTF\">\n"
         + "<TEXTITEM font=\"Courier New\" size=14 weight=normal slant=roman ttf=\"COUR.TTF\">\n";
      check(Board.lacksStyle(objects, "Arial", List.of("Arial")), "missing bold noticed");
      check(!Board.lacksStyle(objects, "Arial", List.of("Arial", "Arial Bold")), "embedded bold accepted");
      check(!Board.lacksStyle(objects, "Courier New", List.of("Courier New")), "bold of another font ignored");
   }

   private static void check(boolean ok, String what) {
      if (!ok) throw new AssertionError(what);
   }

   private static final class Bits {
      private final ByteArrayOutputStream out = new ByteArrayOutputStream();
      private int current;
      private int count;

      void put(int value, int n) {
         for (int i = n - 1; i >= 0; i--) {
            current = current << 1 | (i < 32 ? value >> i & 1 : 0);
            if (++count == 8) {
               out.write(current);
               current = 0;
               count = 0;
            }
         }
      }

      void align() {
         while (count != 0) put(0, 1);
      }

      byte[] bytes() {
         align();
         return out.toByteArray();
      }
   }
}
