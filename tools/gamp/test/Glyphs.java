import javafx.application.*;
import javafx.scene.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.text.*;
import javafx.stage.Stage;

/** Compares the text of many fonts with the same outlines filled by Prism's rasterizer on the CPU. */
public class Glyphs extends Application {
    public void start(Stage stage) throws Exception {
        StringBuilder s = new StringBuilder();
        for (char c = 0x21; c < 0x17f; c++) if (c < 0x7f || c > 0xa0) s.append(c);
        for (char c = 0x391; c < 0x450; c++) if (Character.isLetter(c)) s.append(c);
        Pane root = new Pane();
        stage.setScene(new Scene(root, 1280, 720)); stage.show();
        String all = System.getProperty("fonts", "");
        int worst = 0;
        for (String family : all.isEmpty() ? Font.getFamilies() : java.util.List.of(all.split(","))) {
            for (float size : new float[] {13, 40}) {
                StringBuilder lines = new StringBuilder();
                int per = size < 20 ? 100 : 45;
                for (int i = 0; i < s.length(); i += per) lines.append(s, i, Math.min(s.length(), i + per)).append('\n');
                Text text = new Text(20, 60, lines.toString());
                text.setFont(Font.font(family, size));
                WritableImage a = take(text);
                Text same = new Text(20, 60, lines.toString());
                same.setFont(text.getFont());
                javafx.scene.shape.Shape outline = javafx.scene.shape.Shape.union(same, new javafx.scene.shape.Rectangle(0, 0));
                outline.setFill(Color.BLACK);
                WritableImage b = take(outline);
                long sum = 0, ink = 0; int most = 0, bad = 0;
                for (int y = 0; y < 720; y++) for (int x = 0; x < 1280; x++) {
                    int p = a.getPixelReader().getArgb(x, y) & 255, q = b.getPixelReader().getArgb(x, y) & 255, d = Math.abs(p - q);
                    sum += d; ink += 255 - q; most = Math.max(most, d); if (d > 96) bad++;
                }
                worst = Math.max(worst, bad);
                System.out.printf("%-34s %3.0f px: off by %4.1f%% of the ink, most %3d, %d pixels by more than 96%n", family, size, 100.0 * sum / Math.max(1, ink), most, bad);
            }
        }
        System.out.println("most pixels off in one: " + worst);
        Platform.exit();
    }
    static WritableImage take(Node n) {
        Scene scene = new Scene(new Pane(n), 1280, 720, Color.WHITE);
        return scene.snapshot(null);
    }
}
