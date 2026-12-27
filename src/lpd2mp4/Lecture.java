package lpd2mp4;

import imc.epresenter.filesdk.FileResources;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The parts of an .lpd file that matter for playback. */
final class Lecture {
   record Clip(String name, int startMs) {}

   final FileResources files;
   final String codepage;
   final String audio;
   String events;
   String objects;
   String camera;
   int width;
   int height;
   final List<Clip> clips = new ArrayList<>();

   Lecture(Path lpd) throws Exception {
      files = FileResources.createFileResources(lpd.toString());
      String config = new String(readAll(files.createConfigFileInputStream()), StandardCharsets.ISO_8859_1);
      String page = first(config, "(?i)<CODEPAGE>(.*?)<");
      codepage = page != null && page.toLowerCase().contains("utf") ? "UTF-8" : "Cp1252";
      audio = first(config, "<AUDIO>(.*?)</AUDIO>");

      List<String> options = new ArrayList<>();
      Matcher m = Pattern.compile("<OPT>(.*?)</OPT>").matcher(config);
      while (m.find()) options.add(m.group(1).trim());
      for (int i = 0; i < options.size(); i++) {
         String o = options.get(i);
         if (o.endsWith(".evq")) events = o;
         else if (o.endsWith(".obj")) objects = o;
         else if (o.matches("\\d+x\\d+")) {
            width = Integer.parseInt(o.substring(0, o.indexOf('x')));
            height = Integer.parseInt(o.substring(o.indexOf('x') + 1));
         } else if (o.equals("-video") && i + 1 < options.size()) camera = options.get(++i);
         else if (o.equals("-multi")) {
            while (i + 2 < options.size() && options.get(i + 2).matches("\\d+")) {
               clips.add(new Clip(options.get(i + 1), Integer.parseInt(options.get(i + 2))));
               i += 2;
            }
         }
      }
      if (audio == null || events == null || objects == null || width == 0) {
         throw new IOException("no slides or no sound found in " + lpd);
      }
   }

   byte[] read(String name) throws Exception {
      return readAll(files.createInputStream(name));
   }

   void save(String name, Path target) throws Exception {
      byte[] buffer = new byte[1 << 16];
      try (InputStream in = files.createInputStream(name); OutputStream out = Files.newOutputStream(target)) {
         for (int n; (n = in.read(buffer)) >= 0; ) out.write(buffer, 0, n);
      }
   }

   // Why: the archive stream reports nothing available between blocks, so
   // InputStream.readAllBytes() returns only the first 16 KB.
   private static byte[] readAll(InputStream stream) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buffer = new byte[1 << 16];
      try (InputStream in = stream) {
         for (int n; (n = in.read(buffer)) >= 0; ) out.write(buffer, 0, n);
      }
      return out.toByteArray();
   }

   private static String first(String text, String regex) {
      Matcher m = Pattern.compile(regex).matcher(text);
      return m.find() ? m.group(1).trim() : null;
   }
}
