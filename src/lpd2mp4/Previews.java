package lpd2mp4;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/** Compares our slides with the small preview pictures that the recorder stored in the file. */
final class Previews {
   private static final Pattern NAME = Pattern.compile("^200_.*_(\\d+)_thumb\\.png$");
   private static final int W = 50;
   private static final int H = 36;
   private static final double LIKELY_WRONG = 0.4;
   private static final double SURELY_WRONG = 0.6;

   int total;
   int different;

   Previews(Lecture lecture, Board board, int durationMs) {
      TreeMap<Integer, String> pages = new TreeMap<>();
      for (Object name : lecture.files.getArchivedFiles().keySet()) {
         Matcher m = NAME.matcher(name.toString());
         if (m.find()) pages.put(Integer.parseInt(m.group(1)), name.toString());
      }
      double[] previous = null;
      for (Map.Entry<Integer, String> page : pages.entrySet()) {
         BufferedImage stored = load(lecture, page.getValue());
         if (stored == null) continue;
         double[] expected = shrink(stored);
         Integer nextPage = pages.higherKey(page.getKey());
         int end = (nextPage == null ? durationMs : nextPage) - 1;
         double own = 2;
         double[] drawn = null;
         for (int ms : new int[] {page.getKey(), Math.max(page.getKey(), end - 200), Math.max(page.getKey(), end)}) {
            board.paintSlide(ms);
            drawn = shrink(board.image);
            own = Math.min(own, distance(drawn, expected));
         }
         double neighbour = previous == null ? 2 : distance(previous, expected);
         total++;
         if (own > SURELY_WRONG || own > LIKELY_WRONG && own >= neighbour) different++;
         previous = drawn;
      }
   }

   private static BufferedImage load(Lecture lecture, String name) {
      try {
         return ImageIO.read(new ByteArrayInputStream(lecture.read(name)));
      } catch (Exception e) {
         return null;
      }
   }

   private static double distance(double[] a, double[] b) {
      double ma = 0, mb = 0, ab = 0, aa = 0, bb = 0;
      for (int i = 0; i < a.length; i++) {
         ma += a[i] / a.length;
         mb += b[i] / a.length;
      }
      for (int i = 0; i < a.length; i++) {
         ab += (a[i] - ma) * (b[i] - mb);
         aa += (a[i] - ma) * (a[i] - ma);
         bb += (b[i] - mb) * (b[i] - mb);
      }
      if (aa < 1 || bb < 1) return Math.abs(ma - mb) < 12 ? 0 : 1;
      return 1 - ab / Math.sqrt(aa * bb);
   }

   private static double[] shrink(BufferedImage image) {
      double[] r = new double[W * H];
      for (int y = 0; y < H; y++) {
         for (int x = 0; x < W; x++) {
            int x0 = x * image.getWidth() / W;
            int y0 = y * image.getHeight() / H;
            int x1 = Math.max(x0 + 1, (x + 1) * image.getWidth() / W);
            int y1 = Math.max(y0 + 1, (y + 1) * image.getHeight() / H);
            double sum = 0;
            for (int yy = y0; yy < y1; yy++) {
               for (int xx = x0; xx < x1; xx++) {
                  int c = image.getRGB(xx, yy);
                  sum += (c >> 16 & 255) * 0.3 + (c >> 8 & 255) * 0.6 + (c & 255) * 0.1;
               }
            }
            r[y * W + x] = sum / ((x1 - x0) * (y1 - y0));
         }
      }
      return r;
   }
}
