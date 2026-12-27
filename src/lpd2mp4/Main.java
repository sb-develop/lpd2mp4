package lpd2mp4;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Command line: converts LECTURNITY .lpd recordings to .mp4. */
public final class Main {
   private static final String USAGE = """
      Usage: lpd2mp4 [options] <file.lpd>...
        -o <file or folder>   where to write (default: next to the .lpd)
        --height <pixels>     picture height (default 1080)
        --fps <n>             pictures per second (default 15)
        --crf <n>             quality, lower is better (default 23, with camera 21, with --archive 32)
        --archive             AV1 video and lossless FLAC sound: smaller, needs a current player
        --keep-volume         do not adjust the volume (default: bring all lectures to -20 LUFS)
        --overwrite           replace an existing .mp4
      Needs ffmpeg on the PATH.""";
   private static final double TARGET_LUFS = -20;
   private static final double SILENT_LUFS = -69;
   private static final int MIN_CAMERA_WIDTH = 360;
   private static final int CANVAS_WIDTH_AT_1080 = 1920;

   private Path output;
   private int height = 1080;
   private int fps = 15;
   private int crf = -1;
   private boolean archive;
   private boolean keepVolume;
   private boolean overwrite;
   private final List<Path> inputs = new ArrayList<>();
   private final Set<Path> written = new HashSet<>();
   private volatile Process ffmpeg;
   private volatile Path part;
   private volatile Path temp;

   public static void main(String[] args) {
      System.setProperty("java.awt.headless", "true");
      Locale.setDefault(Locale.ROOT);
      // Why: the file index of an .lpd is a serialized Java object; accept nothing else from it.
      ObjectInputFilter.Config.setSerialFilter(ObjectInputFilter.Config.createFilter(
         "maxdepth=4;maxarray=1000000;imc.epresenter.filesdk.FileStruct;java.lang.String;!*"));
      Main main = new Main();
      try {
         main.parse(args);
      } catch (IllegalArgumentException e) {
         System.err.println(e.getMessage() + "\n" + USAGE);
         System.exit(2);
      }
      Runtime.getRuntime().addShutdownHook(new Thread(main::cleanUp));
      int failed = 0;
      for (Path in : main.inputs) {
         try {
            main.convert(in);
         } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            failed++;
            System.err.println("FAILED " + in + ": " + e);
            if (System.getenv("LPD2MP4_DEBUG") != null) e.printStackTrace();
         }
      }
      System.exit(failed == 0 ? 0 : 1);
   }

   private void parse(String[] args) {
      for (int i = 0; i < args.length; i++) {
         switch (args[i]) {
            case "-o" -> output = Path.of(value(args, ++i));
            case "--height" -> height = Integer.parseInt(value(args, ++i)) / 2 * 2;
            case "--fps" -> fps = Integer.parseInt(value(args, ++i));
            case "--crf" -> crf = Integer.parseInt(value(args, ++i));
            case "--archive" -> archive = true;
            case "--keep-volume" -> keepVolume = true;
            case "--overwrite" -> overwrite = true;
            default -> {
               if (args[i].startsWith("-")) throw new IllegalArgumentException("unknown option " + args[i]);
               inputs.add(Path.of(args[i]));
            }
         }
      }
      if (inputs.isEmpty()) throw new IllegalArgumentException("no input file");
      if (height < 2 || fps < 1) throw new IllegalArgumentException("height and fps must be positive");
      if (inputs.size() > 1 && output != null && !Files.isDirectory(output)) {
         throw new IllegalArgumentException("-o must be an existing folder when there are several files");
      }
   }

   private static String value(String[] args, int i) {
      if (i >= args.length) throw new IllegalArgumentException("value missing after " + args[i - 1]);
      return args[i];
   }

   private void convert(Path in) throws Exception {
      String name = in.getFileName().toString().replaceFirst("(?i)\\.lpd$", "") + ".mp4";
      Path target = output == null ? in.resolveSibling(name) : Files.isDirectory(output) ? output.resolve(name) : output;
      target = target.toAbsolutePath().normalize();
      if (target.toString().toLowerCase().endsWith(".lpd")) throw new IOException("refusing to write a video to " + target);
      if (!written.add(target)) throw new IOException(target + " was already written in this run");
      if (Files.exists(target) && !overwrite) throw new IOException(target + " exists (use --overwrite)");
      part = target.resolveSibling(target.getFileName() + ".part");
      temp = Files.createTempDirectory("lpd2mp4");
      try {
         Lecture lecture = new Lecture(in);
         Aqs sound = new Aqs(lecture.read(lecture.audio));
         Path wav = temp.resolve("sound.wav");
         if (archive && !keepVolume) sound.amplify(TARGET_LUFS - loudness(sound, wav));
         sound.writeWav(wav);
         double seconds = sound.seconds();
         Path camera = null;
         if (lecture.camera != null) {
            camera = temp.resolve("camera.avi");
            lecture.save(lecture.camera, camera);
         }
         Board board = new Board(lecture, height);
         Previews previews = new Previews(lecture, board, (int) (seconds * 1000));
         encode(board, wav, camera, seconds, part);
         Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);

         System.out.printf("OK %s: %d:%02d min, %d of %d slides differ from the stored previews%n",
            target, (int) seconds / 60, (int) seconds % 60, previews.different, previews.total);
         for (String problem : board.problems()) System.out.println("  " + problem);
         if (sound.lostFrames > 0) System.out.printf("  %.1f s of damaged sound replaced by silence%n", sound.lostSeconds());
         if (!board.missingFonts.isEmpty()) System.out.println("  fonts not installed, substituted: " + board.missingFonts);
      } finally {
         cleanUp();
      }
   }

   private synchronized void cleanUp() {
      try {
         if (ffmpeg != null) ffmpeg.destroyForcibly().waitFor();
         if (part != null) Files.deleteIfExists(part);
         if (temp != null && Files.exists(temp)) {
            try (var files = Files.list(temp)) {
               for (Path f : files.toList()) Files.delete(f);
            }
            Files.delete(temp);
         }
      } catch (IOException | InterruptedException e) {
         System.err.println("note: could not remove temporary files: " + e);
      }
   }

   private void encode(Board board, Path wav, Path camera, double seconds, Path target) throws Exception {
      int width = board.image.getWidth();
      String toYuv = "out_color_matrix=bt709:out_range=tv:flags=accurate_rnd+full_chroma_int+bicubic";
      String slides = "[0:v]scale=" + toYuv + ":sws_dither=none,format=yuv420p,setsar=1";
      boolean onlyChanges = archive && camera == null;
      if (!onlyChanges) slides += ",fps=" + fps;
      List<String> cmd = new ArrayList<>(List.of("ffmpeg", "-v", "error", "-y", "-f", "matroska", "-i", "pipe:0", "-i", "file:" + wav));
      String filter;
      if (camera == null) {
         filter = slides + "[v]";
      } else {
         int canvas = CANVAS_WIDTH_AT_1080 * height / 1080 / 2 * 2;
         int cameraWidth = Math.max(MIN_CAMERA_WIDTH * height / 1080, canvas - width) / 2 * 2;
         cmd.addAll(List.of("-i", "file:" + camera));
         filter = slides + ",pad=" + (width + cameraWidth) + ":" + height + ":0:0:black[s];[2:v]scale=" + cameraWidth + ":-2:" + toYuv
            + ",format=yuv420p,setsar=1,fps=" + fps + "[c];[s][c]overlay=" + width + ":0:eof_action=repeat[v]";
      }
      cmd.addAll(List.of("-filter_complex", filter, "-map", "[v]", "-map", "1:a", "-af", archive ? "apad" : soundFilter(wav)));
      cmd.addAll(List.of("-t", "" + seconds, "-crf", "" + (crf >= 0 ? crf : archive ? 32 : camera == null ? 23 : 21)));
      if (archive) {
         cmd.addAll(List.of("-c:v", "libsvtav1", "-preset", "6", "-g", "300", "-svtav1-params", "lp=2:scm=" + (camera == null ? 1 : 0)));
         if (onlyChanges) cmd.addAll(List.of("-fps_mode", "vfr", "-enc_time_base", "1:" + fps));
         cmd.addAll(List.of("-c:a", "flac", "-compression_level", "12"));
      } else {
         // Why: the slow preset halves still slides, but gains nothing on camera pictures.
         cmd.addAll(camera == null
            ? List.of("-c:v", "libx264", "-preset", "slow", "-tune", "animation", "-g", "" + fps * 30)
            : List.of("-c:v", "libx264", "-preset", "veryfast", "-g", "" + fps * 10));
         cmd.addAll(List.of("-c:a", "aac", "-b:a", "96k"));
      }
      cmd.addAll(List.of("-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv"));
      cmd.addAll(List.of("-movflags", "+faststart", "-f", "mp4", "file:" + target));

      ProcessBuilder builder = new ProcessBuilder(cmd)
         .redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT);
      builder.environment().put("SVT_LOG", "1");
      ffmpeg = builder.start();
      try (OutputStream pipe = new BufferedOutputStream(ffmpeg.getOutputStream(), 1 << 20)) {
         sendPictures(board, seconds, new RawVideo(pipe, width, height, fps));
      } catch (IOException e) {
         throw new IOException("ffmpeg stopped with code " + ffmpeg.waitFor(), e);
      }
      int code = ffmpeg.waitFor();
      if (code != 0) throw new IOException("ffmpeg stopped with code " + code);
   }

   private void sendPictures(Board board, double seconds, RawVideo video) throws IOException {
      int frames = (int) Math.ceil(seconds * fps);
      int nextEvent = 0;
      int lastSent = 0;
      int clipState = -1;
      for (int f = 0; f < frames; f++) {
         int ms = (int) (f * 1000L / fps);
         boolean changed = f == 0;
         while (nextEvent < board.eventTimes.length && board.eventTimes[nextEvent] <= ms) {
            nextEvent++;
            changed = true;
         }
         int state = board.clipState(ms);
         if (state != clipState) {
            clipState = state;
            changed = true;
         }
         if (changed) board.paint(ms);
         if (changed || f == frames - 1 || f - lastSent >= fps) {
            video.frame(ms, board.pixels);
            lastSent = f;
         }
      }
   }

   private String soundFilter(Path wav) throws Exception {
      if (keepVolume) return "apad";
      double loudness = loudness(wav);
      if (loudness <= SILENT_LUFS) return "apad";
      return String.format("highpass=f=60,volume=%.1fdB,aresample=88200,alimiter=limit=0.89:level=false:attack=3:release=50,aresample=22050,apad",
         TARGET_LUFS - loudness);
   }

   private static double loudness(Aqs sound, Path wav) throws Exception {
      sound.writeWav(wav);
      double loudness = loudness(wav);
      return loudness <= SILENT_LUFS ? TARGET_LUFS : loudness;
   }

   private static double loudness(Path wav) throws Exception {
      Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-hide_banner", "-i", "file:" + wav, "-af", "highpass=f=60,ebur128", "-f", "null", "-")
         .redirectErrorStream(true).start();
      String log = new String(p.getInputStream().readAllBytes());
      p.waitFor();
      Matcher m = Pattern.compile("I:\\s+(-?[\\d.]+) LUFS").matcher(log);
      double loudness = -70;
      while (m.find()) loudness = Double.parseDouble(m.group(1));
      return loudness;
   }
}
