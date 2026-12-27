package lpd2mp4;

import imc.epresenter.player.whiteboard.EventQueue;
import imc.epresenter.player.whiteboard.ObjectQueue;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Draws the slides, handwriting, pointer and screen clips of a lecture at any moment. */
final class Board {
   private record PlacedClip(ScreenClip clip, int start, int end) {}

   private static final Map<String, List<String>> SUBSTITUTES = Map.of(
      "Arial", List.of("Liberation Sans", "DejaVu Sans"),
      "Times New Roman", List.of("Liberation Serif", "DejaVu Serif"),
      "Courier New", List.of("Liberation Mono", "DejaVu Sans Mono"),
      "Verdana", List.of("DejaVu Sans"),
      "Calibri", List.of("Carlito", "Liberation Sans"));

   final BufferedImage image;
   final byte[] pixels;
   final Set<String> missingFonts = new TreeSet<>();
   final int[] eventTimes;
   private final double scale;
   private final Graphics2D g;
   private final EventQueue events;
   private final List<PlacedClip> clips = new ArrayList<>();
   private final List<String> unreadableClips = new ArrayList<>();

   Board(Lecture lecture, int height) throws Exception {
      scale = (double) height / lecture.height;
      int width = ((int) Math.round(lecture.width * scale) + 1) / 2 * 2;
      image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
      pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
      g = image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

      registerEmbeddedFonts(lecture);
      byte[] objects = replaceFonts(lecture.read(lecture.objects));
      ObjectQueue queue = new ObjectQueue(new ByteArrayInputStream(objects), lecture.codepage, lecture.files);
      queue.startParsing(null);
      events = new EventQueue(new ByteArrayInputStream(lecture.read(lecture.events)), queue);
      events.startParsing(null);
      eventTimes = readTimes();

      for (Lecture.Clip c : lecture.clips) {
         try {
            ScreenClip clip = new ScreenClip(lecture.read(c.name()));
            clips.add(new PlacedClip(clip, c.startMs(), c.startMs() + clip.durationMs()));
         } catch (Exception e) {
            unreadableClips.add("screen clip " + c.name() + " left out: " + e.getMessage());
         }
      }
   }

   /** What could not be shown; complete only after the last picture was painted. */
   List<String> problems() {
      List<String> all = new ArrayList<>(unreadableClips);
      for (PlacedClip c : clips) {
         if (c.clip.damagedFrames > 0) all.add(c.clip.damagedFrames + " damaged pictures in a screen clip");
      }
      return all;
   }

   void paint(int ms) {
      paintSlide(ms);
      for (PlacedClip c : clips) {
         if (ms < c.start || ms >= c.end) continue;
         BufferedImage frame = c.clip.frame(c.clip.indexAt(ms - c.start));
         double s = Math.min(scale, Math.min((double) image.getWidth() / frame.getWidth(), (double) image.getHeight() / frame.getHeight()));
         int w = (int) Math.round(frame.getWidth() * s);
         int h = (int) Math.round(frame.getHeight() * s);
         int x = (image.getWidth() - w) / 2;
         int y = (image.getHeight() - h) / 2;
         g.drawImage(frame, x, y, w, h, null);
         g.setColor(Color.gray);
         g.drawRect(x - 1, y - 1, w + 1, h + 1);
      }
   }

   void paintSlide(int ms) {
      g.setColor(Color.white);
      g.fillRect(0, 0, image.getWidth(), image.getHeight());
      events.paint(g, ms, scale);
   }

   /** A number that changes whenever a clip shows another picture, starts or ends. */
   int clipState(int ms) {
      int state = -1;
      for (int i = 0; i < clips.size(); i++) {
         PlacedClip c = clips.get(i);
         if (ms >= c.start && ms < c.end) state = i * 1_000_000 + c.clip.indexAt(ms - c.start);
      }
      return state;
   }

   private int[] readTimes() throws ReflectiveOperationException {
      Object[] all = events.getEvents();
      int[] times = new int[all.length];
      int n = 0;
      for (Object e : all) {
         if (e == null) continue;
         Field f = e.getClass().getDeclaredField("time");
         f.setAccessible(true);
         times[n++] = f.getInt(e);
      }
      times = Arrays.copyOf(times, n);
      Arrays.sort(times);
      return times;
   }

   private static void registerEmbeddedFonts(Lecture lecture) {
      GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
      Set<String> known = Set.of(ge.getAvailableFontFamilyNames());
      for (Object name : lecture.files.getArchivedFiles().keySet()) {
         if (!name.toString().toLowerCase().endsWith(".ttf")) continue;
         try {
            Font font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(lecture.read(name.toString())));
            if (!known.contains(font.getFamily())) ge.registerFont(font);
         } catch (Exception e) {
            System.err.println("note: embedded font " + name + " not usable: " + e.getMessage());
         }
      }
   }

   // Why: old recordings name PostScript fonts such as Arial-Bold or Courier.
   // The object line carries bold and italic separately, so only the family is mapped.
   private byte[] replaceFonts(byte[] objects) {
      Set<String> known = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
      Matcher m = Pattern.compile("font=(\"[^\"]*\"|\\S+)").matcher(new String(objects, StandardCharsets.ISO_8859_1));
      StringBuilder out = new StringBuilder();
      while (m.find()) {
         String original = m.group(1).replace("\"", "");
         String family = original
            .replaceFirst("^Arial-(Bold|Italic|BoldItalic)$", "Arial")
            .replaceFirst("^Helvetica(-\\w+)?$", "Arial")
            .replaceFirst("^Courier(-\\w+)?$", "Courier New")
            .replaceFirst("^Times(-\\w+)?$", "Times New Roman");
         if (!known.contains(family)) {
            for (String s : SUBSTITUTES.getOrDefault(family, List.of())) {
               if (known.contains(s)) {
                  family = s;
                  break;
               }
            }
         }
         if (!known.contains(family)) missingFonts.add(original);
         m.appendReplacement(out, Matcher.quoteReplacement("font=\"" + family + "\""));
      }
      m.appendTail(out);
      return out.toString().getBytes(StandardCharsets.ISO_8859_1);
   }
}
