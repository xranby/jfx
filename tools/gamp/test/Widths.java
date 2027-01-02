import java.util.List;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.text.*;
import javafx.stage.Stage;

/**
 * Tells how wide text is in each font, to compare -Dgamp.font=freetype, which has Pango, with Typecast2: the two should say the same
 * where no letter changes with its neighbours.
 */
public class Widths extends Application {
    private static final List<String> lines = List.of("AVATAR To Te Ty. LT P, \"fi\" office waffle affluent", "Kerning: WAVE Yo Tr Ko r, f. 1771 11:45 (A) [V]",
            "Ωμέγα Αυτό ΤΑΥ Γα.", "Привет, Гамма ГА. ТУ Ую", "Åäö ÉÈ ñ ç ß Łódź Žižek", "e\u0301 a\u030a combined", "שלום עולם", "مرحبا بالعالم", "हिन्दी क्षत्रिय", "漢字かな交じり文", "a \u2192 b \u221e \u2211");

    public void start(Stage stage) {
        String fonts = System.getProperty("fonts", "");
        for (String name : fonts.isEmpty() ? Font.getFontNames() : List.of(fonts.split(","))) {
            Font font = new Font(name, 100);
            StringBuilder s = new StringBuilder(name);
            for (String line : lines) {
                Text text = new Text(line);
                text.setFont(font);
                s.append(String.format(" | %.1f", text.getLayoutBounds().getWidth()));
            }
            System.out.println(s);
        }
        Platform.exit();
    }
}
