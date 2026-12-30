import javafx.animation.AnimationTimer;
import javafx.application.*;
import javafx.scene.*;
import javafx.scene.layout.Pane;
import javafx.scene.text.*;
import javafx.stage.Stage;

/** Text that grows and turns: how many frames a second, and how much of the CPU. */
public class Zoom extends Application {
    public void start(Stage stage) {
        int lines = Integer.getInteger("lines", 12), frames = Integer.getInteger("frames", 300);
        Pane root = new Pane();
        for (int i = 0; i < lines; i++) {
            Text t = new Text(60, 60 + i * 640f / lines, "Line " + i + ": The quick brown fox jumps over the lazy dog, åäö");
            t.setFont(Font.font("Sans", 20)); root.getChildren().add(t);
        }
        stage.setScene(new Scene(root, 1280, 720)); stage.show();
        var cpu = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        new AnimationTimer() {
            int n; long begin, used;
            public void handle(long now) {
                if (n == 60) { begin = now; used = cpu.getProcessCpuTime(); }
                for (Node t : root.getChildren()) { double k = 1 + .8 * Math.sin(n * .03); t.setScaleX(k); t.setScaleY(k); t.setRotate(10 * Math.sin(n * .02)); }
                if (n++ == 60 + frames) {
                    stop();
                    double s = (now - begin) / 1e9;
                    System.out.printf("%.1f frames a second, CPU %.2f ms a frame%n", frames / s, (cpu.getProcessCpuTime() - used) / 1e6 / frames);
                    Platform.exit();
                }
            }
        }.start();
    }
}
