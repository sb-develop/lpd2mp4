package lpd2mp4;

import imc.epresenter.player.whiteboard.EventQueue;
import imc.epresenter.player.whiteboard.ObjectQueue;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/** Draws the picture in the README from an invented slide in LECTURNITY's own format. */
public final class SamplePicture {
   private static final int INK = 0xffd00000;
   private static final double SCALE = 2;
   private final StringBuilder slide = new StringBuilder("<WB orient=bottomleft>\n");
   private int count;

   public static void main(String[] args) throws Exception {
      System.setProperty("java.awt.headless", "true");
      Locale.setDefault(Locale.ROOT);
      SamplePicture s = new SamplePicture();
      s.add("<FILLEDRECT x=0 y=0 width=720 height=540 rgb=0xffffffff></FILLEDRECT>\n");
      s.add("<FILLEDRECT x=0 y=0 width=720 height=64 rgb=0xff1f4e79></FILLEDRECT>\n");
      s.text(36, 44, 30, "bold", 0xffffffff, "Binary search");
      s.text(48, 112, 21, "normal", 0xff202020, "Find a number in a sorted list:");
      int[] numbers = {2, 5, 8, 13, 21, 34, 55, 89};
      for (int i = 0; i < numbers.length; i++) {
         int x = 60 + i * 75;
         s.add("<FILLEDRECT x=" + x + " y=150 width=68 height=50 rgb=" + (i == 3 ? "0xffffe08a" : "0xffdce9f5") + "></FILLEDRECT>\n");
         s.text(x + (numbers[i] < 10 ? 27 : 21), 183, 22, "normal", 0xff202020, "" + numbers[i]);
      }
      s.text(48, 262, 21, "normal", 0xff202020, "1.  Look at the number in the middle.");
      s.text(48, 300, 21, "normal", 0xff202020, "2.  Too small? Continue on the right. Too big? On the left.");
      s.text(48, 338, 21, "normal", 0xff202020, "3.  Repeat until it is found.");
      s.text(48, 398, 21, "bold", 0xff1f4e79, "Each step halves the list.");
      s.stroke(60, t -> 319 + 46 * Math.cos(t * 6.6 - 2), t -> 175 + 35 * Math.sin(t * 6.6 - 2) - 3 * t);
      s.stroke(40, t -> 372 + 210 * t, t -> 222 - 9 * Math.sin(t * 3.1) + 2 * Math.sin(t * 17));
      s.stroke(12, t -> 566 + 17 * t, t -> 211 + 12 * t);
      s.stroke(12, t -> 583 - 15 * t, t -> 223 + 12 * t);
      s.stroke(50, t -> 48 + 262 * t, t -> 408 + 2.5 * Math.sin(t * 11));
      s.stroke(30, t -> 350 + 40 * t, t -> 392 + (t < .35 ? 30 * t : 10.5 - 52 * (t - .35)));
      s.add("<POINTER x=505 y=186 type=online></POINTER>\n");
      s.slide.append("</WB>\n");

      ObjectQueue objects = new ObjectQueue(stream(s.slide.toString()), "Cp1252", null);
      objects.startParsing(null);
      String ids = IntStream.range(0, s.count).mapToObj(Integer::toString).collect(Collectors.joining(" "));
      EventQueue events = new EventQueue(stream("0 1 1 " + s.count + " " + ids + "\n"), objects);
      events.startParsing(null);

      BufferedImage image = new BufferedImage((int) (720 * SCALE), (int) (450 * SCALE), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      events.paint(g, 0, SCALE);
      ImageIO.write(image, "png", Path.of(args[0]).toFile());
   }

   private static InputStream stream(String s) {
      return new ByteArrayInputStream(s.getBytes(StandardCharsets.ISO_8859_1));
   }

   private void add(String element) {
      slide.append(element);
      count++;
   }

   private void text(int x, int y, int size, String weight, int rgb, String text) {
      String at = " x=" + x + " y=" + y;
      add("<TEXT" + at + " width=640 height=" + (size + 6) + ">\n<TEXTITEM" + at + " offx=0 offy=0 font=\"Liberation Sans\" size=" + size
         + " weight=" + weight + " slant=roman style=0 ttf=\"\" rgb=0x" + Integer.toHexString(rgb) + ">\n" + text + "\n</TEXTITEM>\n</TEXT>\n");
   }

   private void stroke(int points, DoubleUnaryOperator x, DoubleUnaryOperator y) {
      StringBuilder s = new StringBuilder();
      for (int i = 0; i <= points; i++) {
         double t = i / (double) points;
         s.append("<pt x=").append(Math.round(x.applyAsDouble(t))).append(" y=").append(Math.round(y.applyAsDouble(t))).append("></pt>\n");
      }
      add("<FREEHAND x=0 y=0 width=720 height=540 count=" + (points + 1) + " linewidth=3 linestyle=0 rgb=0x" + Integer.toHexString(INK) + ">\n" + s + "</FREEHAND>\n");
   }
}
