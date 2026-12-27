package imc.lecturnity.util;

/** Reduced version of the OpenLECTURNITY class: there is no native library here. */
public class NativeUtils {
   public static final int FULL_VERSION                  = 0;
   public static final int EVALUATION_VERSION            = 1;
   public static final int UNIVERSITY_VERSION            = 2;
   public static final int UNIVERSITY_EVALUATION_VERSION = 3;
   public static final int VERSION_ERROR = -1;
   public static final int SUCCESS              = 0;
   public static final int NO_REDIST_PACKAGE    = -21;
   public static final int SYSTEM_NEEDS_REBOOT  = -22;

   public static boolean isLibraryLoaded() {
      return false;
   }

   public static String getEnvVariable(String name) {
      return System.getenv(name);
   }

   public static String getLanguageCode() {
      return "en";
   }

   public static boolean startFile(String file) {
      return false;
   }
}
