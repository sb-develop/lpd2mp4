package imc.lecturnity.util;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UnsupportedEncodingException;
import java.util.Properties;

/** Reduced version of the OpenLECTURNITY class: only what the slide code needs, without windows and DLLs. */
public class FileUtils {
   private static boolean s_bWasUtf8Reader = false;

   public static BufferedReader createBufferedReader(InputStream inputStream, String strCodepage) {
      boolean utf8 = false;
      BufferedInputStream in = new BufferedInputStream(inputStream);
      try {
         in.mark(3);
         utf8 = in.read() == 0xef && in.read() == 0xbb && in.read() == 0xbf;
         if (!utf8) in.reset();
      } catch (IOException exc) {
         exc.printStackTrace();
      }

      String encoding = "Cp1252";
      if (utf8) encoding = "UTF-8";
      else if (strCodepage != null && (strCodepage.startsWith("Cp") || strCodepage.toLowerCase().startsWith("utf"))) {
         encoding = strCodepage;
      }
      s_bWasUtf8Reader = encoding.toLowerCase().replace("-", "").equals("utf8");
      try {
         return new BufferedReader(new InputStreamReader(in, encoding));
      } catch (UnsupportedEncodingException exc) {
         return new BufferedReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.ISO_8859_1));
      }
   }

   public static BufferedReader createBufferedReader(
      InputStream inputStream, String strCodepage, boolean bShowWarning, java.awt.Component parent) {
      return createBufferedReader(inputStream, strCodepage);
   }

   public static boolean WasUtf8Reader() {
      return s_bWasUtf8Reader;
   }

   public static Properties CreateProperties(InputStream in) {
      Properties props = new Properties();
      try {
         if (in != null) props.load(createBufferedReader(in, null));
      } catch (IOException exc) {
         exc.printStackTrace();
      }
      return props;
   }

   public static boolean isInteger(String str) {
      for (int i = 0; i < str.length(); ++i) if (!Character.isDigit(str.charAt(i))) return false;
      return true;
   }

   public static boolean isCodepageMismatch(String strFilename) {
      return false;
   }

   public static String makeBuggedFilename(String strFilename, String strInputEncoding) {
      return strFilename;
   }

   /** Undoes a file name that was read as UTF-8 although it was stored in the given encoding, or the reverse. */
   public static String makeUnbuggedFilename(String strFilename, String strOutputEncoding) {
      try {
         return new String(strFilename.getBytes(java.nio.charset.StandardCharsets.UTF_8), strOutputEncoding);
      } catch (UnsupportedEncodingException exc) {
         return strFilename;
      }
   }
}
