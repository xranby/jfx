import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

/** Prints what arrives of the mouse and the keys. */
public class Input extends Application {
    public void start(Stage stage) {
        TextField field = new TextField(); field.setLayoutX(20); field.setLayoutY(20); field.setPrefWidth(300);
        Button button = new Button("Press me"); button.setLayoutX(20); button.setLayoutY(80); button.setPrefSize(200, 60);
        button.setOnAction(e -> System.out.println("button pressed"));
        ComboBox<String> combo = new ComboBox<>(); combo.getItems().addAll("One", "Two", "Three"); combo.setLayoutX(20); combo.setLayoutY(200); combo.setPrefWidth(200);
        combo.valueProperty().addListener((o, a, b) -> System.out.println("chosen " + b));
        field.textProperty().addListener((o, a, b) -> System.out.println("text '" + b + "'"));
        Pane root = new Pane(field, button, combo);
        Scene scene = new Scene(root, 800, 600);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> System.out.println("mouse " + e.getButton() + " at " + (int) e.getSceneX() + "," + (int) e.getSceneY() + " clicks " + e.getClickCount()));
        scene.addEventFilter(ScrollEvent.SCROLL, e -> System.out.println("scroll " + Math.signum(e.getDeltaY())));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> { System.out.println("key " + e.getCode() + (e.isShiftDown() ? " shift" : "") + (e.isControlDown() ? " ctrl" : "")); if (e.getCode() == KeyCode.ESCAPE) Platform.exit(); });
        stage.setScene(scene); stage.show(); System.out.println("shown");
    }
}
