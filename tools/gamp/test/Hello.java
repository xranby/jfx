import javafx.animation.AnimationTimer;
import javafx.application.*;
import javafx.collections.FXCollections;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.Circle;
import javafx.scene.text.*;
import javafx.stage.Stage;

/** Controls and text on gamp's window. -Dshot=FILE: writes a picture of it, and ends. */
public class Hello extends Application {
    public void start(Stage stage) throws Exception {
        Label title = new Label("OpenJFX on gamp: åäö ß Ω");
        title.setFont(Font.font("Sans", FontWeight.BOLD, 40));
        title.setEffect(new DropShadow(8, Color.GRAY));
        TextField field = new TextField("type here");
        Button button = new Button("Press me");
        button.setOnAction(e -> { button.setText("Pressed"); System.out.println("pressed"); });
        field.textProperty().addListener((o, a, b) -> System.out.println("text: " + b));
        ListView<String> list = new ListView<>(FXCollections.observableArrayList("One", "Two", "Three"));
        list.setPrefHeight(120);
        VBox small = new VBox(2);
        for (int size : new int[] {8, 10, 12, 14, 18, 24, 36}) {
            Text t = new Text(size + " px: The quick brown fox jumps over the lazy dog");
            t.setFont(Font.font("Sans", size)); small.getChildren().add(t);
        }
        Text turned = new Text("turned & scaled");
        turned.setFont(Font.font("Serif", 30)); turned.setRotate(-20); turned.setScaleX(1.5); turned.setFill(new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE, new Stop(0, Color.RED), new Stop(1, Color.BLUE)));
        HBox row = new HBox(16, field, button, new CheckBox("check"), new Slider(0, 10, 4), new Circle(20, Color.ORANGE), new ProgressBar(.6));
        VBox root = new VBox(14, title, row, list, small, turned);
        root.setStyle("-fx-padding: 24");
        Scene scene = new Scene(root, Integer.getInteger("w", 1280), Integer.getInteger("h", 720));
        stage.setScene(scene); stage.show();
        System.out.println("pipeline " + com.sun.prism.GraphicsPipeline.getPipeline().getClass().getSimpleName() + ", java " + System.getProperty("java.version") + " " + System.getProperty("os.arch"));
        String shot = System.getProperty("shot");
        if (shot == null) return;
        new AnimationTimer() {
            int n;
            public void handle(long now) {
                if (++n != Integer.getInteger("frames", 30)) return;
                stop();
                WritableImage image = scene.snapshot(null);
                int w = (int) image.getWidth(), h = (int) image.getHeight();
                var out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                try { javax.imageio.ImageIO.write(out, "png", new java.io.File(shot)); } catch (Exception e) { e.printStackTrace(); }
                System.out.println("picture " + w + "x" + h);
                Platform.exit();
            }
        }.start();
    }
}
