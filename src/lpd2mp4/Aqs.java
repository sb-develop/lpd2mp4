package lpd2mp4;

import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Decoder for the AQS sound format. Unlike the original player it survives damaged blocks:
 * they become silence and the timing of everything after them is kept.
 */
final class Aqs {
   private static final int MAGIC = 0x61717366;
   private static final int BLOCK_MARK = 0xAA;
   private static final int BLOCK_HEADER = 5;
   private static final int SILENT_PREDICTOR = 7;
   private static final double DOUBLING_DB = 6.02;
   private static final double MAX_CUT_SHARE = 0.0002;

   private final byte[] data;
   private long bit;
   int rate;
   int channels;
   int sampleBytes;
   private int frameSamples;
   private int frameCount;
   private int framesPerBlock;
   private int validInLastFrame = -1;
   private int[] blockSizes;
   int lostFrames;
   int doublings;
   byte[] pcm;

   Aqs(byte[] data) throws IOException {
      this.data = data;
      readHeader();
      decode();
   }

   double seconds() {
      return pcm.length / (double) (channels * sampleBytes) / rate;
   }

   double lostSeconds() {
      return lostFrames * (double) frameSamples / rate;
   }

   /**
    * Makes quiet sound louder by doubling it, which can be undone exactly. Only samples beyond
    * the maximum are cut, and the gain stops before more than a few of them would be.
    */
   void amplify(double wantedDb) {
      if (sampleBytes != 2) return;
      ShortBuffer samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
      int shift = Math.max(0, (int) Math.round(wantedDb / DOUBLING_DB));
      while (shift > 0 && shareAbove(samples, Short.MAX_VALUE >> shift) > MAX_CUT_SHARE) shift--;
      if (shift == 0) return;
      for (int i = 0; i < samples.limit(); i++) {
         samples.put(i, (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, samples.get(i) << shift)));
      }
      doublings = shift;
   }

   private static double shareAbove(ShortBuffer samples, int limit) {
      long n = 0;
      for (int i = 0; i < samples.limit(); i++) if (Math.abs((int) samples.get(i)) > limit) n++;
      return n / (double) Math.max(1, samples.limit());
   }

   void writeWav(Path target) throws IOException {
      ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
      h.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length + 36);
      h.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1);
      h.putShort((short) channels).putInt(rate).putInt(rate * channels * sampleBytes);
      h.putShort((short) (channels * sampleBytes)).putShort((short) (sampleBytes * 8));
      h.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length);
      try (OutputStream out = Files.newOutputStream(target)) {
         out.write(h.array());
         out.write(pcm);
      }
   }

   private void readHeader() throws IOException {
      if (bits(32) != MAGIC) throw new IOException("not an AQS sound file");
      bits(8);
      boolean hasIndex = bits(1) == 1;
      int base = bits(4) == 0 ? 8000 : 11025;
      rate = base * bits(4);
      sampleBytes = bits(3);
      channels = bits(4);
      frameSamples = bits(8) * 8;
      frameCount = bits(32);
      bits(24);
      boolean padded = (bits(8) & 1) != 0;
      framesPerBlock = (int) (rate * 5 / (float) frameSamples);
      if (hasIndex) {
         blockSizes = new int[bits(24) - (padded ? 1 : 0)];
         for (int i = 0; i < blockSizes.length; i++) blockSizes[i] = bits(24);
         if (padded) validInLastFrame = bits(24);
      }
      bit = (bit + 7) / 8 * 8;
   }

   private void decode() {
      long samples = (long) frameCount * frameSamples;
      if (validInLastFrame >= 0) samples -= frameSamples - validInLastFrame;
      pcm = new byte[Math.toIntExact(samples * channels * sampleBytes)];
      if (sampleBytes == 1) Arrays.fill(pcm, (byte) 128);

      int offset = (int) (bit / 8);
      int frame = 0;
      for (int block = 0; frame < frameCount && offset + BLOCK_HEADER <= data.length; block++) {
         bit = offset * 8L;
         int headerFrames = peek(12);
         boolean intact = peek(8) == BLOCK_MARK;
         int headerSize = peek(20);
         int wanted = Math.min(framesPerBlock, frameCount - frame);
         if (intact && headerFrames <= wanted) wanted = headerFrames;
         boolean indexed = blockSizes != null && block < blockSizes.length;
         if (!indexed && !intact) break;
         int size = indexed ? blockSizes[block] : headerSize;

         int decoded = decodeBlock(offset + BLOCK_HEADER + size, wanted, frame);
         silence(frame + decoded, frame + wanted);
         lostFrames += wanted - decoded;
         frame += wanted;
         offset += BLOCK_HEADER + size;
         if (wanted == 0) break;
      }
      lostFrames += frameCount - frame;
   }

   private int peek(int n) {
      try {
         return bits(n);
      } catch (EOFException e) {
         return -1;
      }
   }

   /** Returns how many frames could be decoded before the data ended or turned out damaged. */
   private int decodeBlock(int end, int frames, int firstFrame) {
      int[][] history = new int[channels][3];
      int f = 0;
      try {
         for (; f < frames; f++) {
            for (int c = 0; c < channels; c++) {
               if (!decodeFrame(history[c], c, firstFrame + f)) return f;
            }
            if ((bit + 7) / 8 > end) return f;
         }
      } catch (EOFException e) {
         return f;
      }
      return f;
   }

   private boolean decodeFrame(int[] last, int channel, int frame) throws EOFException {
      int predictor = bits(3);
      if (predictor == SILENT_PREDICTOR) {
         for (int s = 0; s < frameSamples; s++) put(frame, s, channel, 0);
         Arrays.fill(last, 0);
         return true;
      }
      if (predictor > 3) return false;
      int shift = bits(5);
      int limit = sampleBytes == 1 ? 127 : 32767;
      for (int s = 0; s < frameSamples; s++) {
         int length = 0;
         while (bits(1) == 0) if (++length > 32) return false;
         int value = length < 2 ? length : bits(length - 1) | 1 << (length - 1);
         if (bits(1) != 0) value = ~value;
         value += switch (predictor) {
            case 1 -> last[0];
            case 2 -> 2 * last[0] - last[1];
            case 3 -> 3 * last[0] - 3 * last[1] + last[2];
            default -> 0;
         };
         last[2] = last[1];
         last[1] = last[0];
         last[0] = value;
         put(frame, s, channel, shift == 0 ? value : Math.max(-limit - 1, Math.min(limit, value << shift)));
      }
      return true;
   }

   private void silence(int from, int to) {
      for (int f = from; f < to; f++)
         for (int s = 0; s < frameSamples; s++)
            for (int c = 0; c < channels; c++) put(f, s, c, 0);
   }

   private void put(int frame, int sample, int channel, int value) {
      long i = (((long) frame * frameSamples + sample) * channels + channel) * sampleBytes;
      if (i + sampleBytes > pcm.length) return;
      if (sampleBytes == 1) {
         pcm[(int) i] = (byte) (value + 128);
      } else {
         pcm[(int) i] = (byte) value;
         pcm[(int) i + 1] = (byte) (value >> 8);
      }
   }

   private int bits(int n) throws EOFException {
      int v = 0;
      for (int i = 0; i < n; i++) {
         int at = (int) (bit >> 3);
         if (at >= data.length) throw new EOFException();
         v = v << 1 | data[at] >> (7 - (int) (bit & 7)) & 1;
         bit++;
      }
      return v;
   }
}
