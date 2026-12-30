import javafx.application.Application;

/**
 * java Main CLASS: starts it. Java only starts a class that is an Application itself
 * if JavaFX is a module, and in a class path it is not.
 */
public class Main {
    public static void main(String[] a) throws Exception {
        Application.launch(Class.forName(a.length > 0 ? a[0] : "Hello").asSubclass(Application.class), a);
    }
}
