package lpd2mp4;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Minimal Matroska stream of uncompressed pictures, so that ffmpeg receives a time stamp with each one. */
final class RawVideo {
   private static final long EIGHT_BYTE_SIZE = 1L << 56;
   private final OutputStream out;

   RawVideo(OutputStream out, int width, int height, int fps) throws IOException {
      this.out = out;
      out.write(element(0x1A45DFA3L, number(0x4286, 1), number(0x42F7, 1), number(0x42F2, 4), number(0x42F3, 8),
         text(0x4282, "matroska"), number(0x4287, 4), number(0x4285, 2)));
      out.write(bytes(0x18538067L, 4));
      out.write(new byte[] {1, -1, -1, -1, -1, -1, -1, -1});
      out.write(element(0x1549A966L, number(0x2AD7B1, 1_000_000), text(0x4D80, "lpd2mp4"), text(0x5741, "lpd2mp4")));
      byte[] video = element(0xE0, number(0xB0, width), number(0xBA, height),
         element(0x2EB524, new byte[] {'B', 'G', 'R', 24}));
      out.write(element(0x1654AE6BL, element(0xAE, number(0xD7, 1), number(0x73C5, 1), number(0x83, 1), number(0x9C, 0),
         number(0x23E383, 1_000_000_000 / fps),
         text(0x86, "V_UNCOMPRESSED"), video)));
   }

   void frame(long ms, byte[] pixels) throws IOException {
      byte[] time = number(0xE7, (int) ms);
      int block = pixels.length + 4;
      out.write(bytes(0x1F43B675L, 4));
      out.write(bytes(EIGHT_BYTE_SIZE | time.length + 9 + block, 8));
      out.write(time);
      out.write(0xA3);
      out.write(bytes(EIGHT_BYTE_SIZE | block, 8));
      out.write(new byte[] {(byte) 0x81, 0, 0, (byte) 0x80});
      out.write(pixels);
   }

   private static byte[] number(long id, int value) {
      return element(id, bytes(value, 4));
   }

   private static byte[] text(long id, String value) {
      return element(id, value.getBytes(StandardCharsets.US_ASCII));
   }

   private static byte[] element(long id, byte[]... parts) {
      int length = 0;
      for (byte[] p : parts) length += p.length;
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      o.writeBytes(bytes(id, id > 0xFFFFFF ? 4 : id > 0xFFFF ? 3 : id > 0xFF ? 2 : 1));
      o.writeBytes(bytes(EIGHT_BYTE_SIZE | length, 8));
      for (byte[] p : parts) o.writeBytes(p);
      return o.toByteArray();
   }

   private static byte[] bytes(long value, int n) {
      byte[] r = new byte[n];
      for (int i = n - 1; i >= 0; i--, value >>= 8) r[i] = (byte) value;
      return r;
   }
}
