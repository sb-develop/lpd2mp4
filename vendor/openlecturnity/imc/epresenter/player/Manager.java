package imc.epresenter.player;

/** Replaces the OpenLECTURNITY window class of the same name: messages go to stderr, no windows. */
public class Manager {
   public static final int WARNING = 0;
   public static final int ERROR = 1;
   public static final int INFO = 2;

   public static String getLocalized(String key) {
      return key;
   }

   public static void showError(String message, int kind, Throwable cause) {
      System.err.println("note: " + message.replace('\n', ' '));
   }
}
