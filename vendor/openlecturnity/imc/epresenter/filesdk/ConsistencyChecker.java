package imc.epresenter.filesdk;

/** Reduced version of the OpenLECTURNITY class: unpacked recordings (.lrd) are not supported here. */
public class ConsistencyChecker {
   public static boolean checkForConsistency(String configFile) {
      return false;
   }

   public static String getLastConsistencyError() {
      return "unpacked recordings are not supported, only .lpd files";
   }

   public static PresentationData getLastPresentationData() {
      return null;
   }
}
