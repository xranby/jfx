import javafx.animation.*;
import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

/** The window follows the stage, and the other way. */
public class Resize extends Application {
    public void start(Stage stage) {
        BorderPane root = new BorderPane(new Label("center"));
        root.setTop(new Label("top left")); root.setBottom(new Label("bottom"));
        Scene scene = new Scene(root, 640, 400);
        Runnable say = () -> System.out.println("scene " + (int) scene.getWidth() + "x" + (int) scene.getHeight() + " stage at " + (int) stage.getX() + "," + (int) stage.getY() + (stage.isMaximized() ? " maximized" : "") + (stage.isFullScreen() ? " full screen" : ""));
        scene.widthProperty().addListener((o, a, b) -> Platform.runLater(say));
        stage.setTitle("Resize test"); stage.setScene(scene); stage.show(); say.run();
        Object[][] steps = {{2, "setWidth 700", (Runnable) () -> stage.setWidth(700)}, {4, "full screen", (Runnable) () -> stage.setFullScreen(true)},
            {6, "not full screen", (Runnable) () -> stage.setFullScreen(false)}, {8, "maximized", (Runnable) () -> stage.setMaximized(true)},
            {10, "not maximized", (Runnable) () -> stage.setMaximized(false)}, {16, "end", (Runnable) Platform::exit}};
        for (Object[] s : steps) {
            PauseTransition t = new PauseTransition(Duration.seconds((int) s[0]));
            t.setOnFinished(e -> { say.run(); System.out.println("- " + s[1]); ((Runnable) s[2]).run(); }); t.play();
        }
    }
}
