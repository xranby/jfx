import java.io.File;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import javafx.animation.AnimationTimer;
import javafx.application.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.canvas.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.shape.Path;
import javafx.scene.text.*;
import javafx.scene.transform.*;
import javafx.stage.*;

/**
 * A new year's greeting to breathe with, six times a minute. H, or the button, starts a tour of what is behind it: left and
 * right turn its pages, up and down change what a page shows, and Escape goes back to breathing. F is for the whole display.
 * gamp's example NewYear2027 is the same without Java.
 *
 * One page compiles a formula with ftlc, and calls it by Java's foreign functions. ftlc is found by -Dftlc=FILE, the environment
 * variable FTLC, in gamp's directory above this one, or on the PATH.
 *
 * -Dshot=FILE [-Dtime=SECONDS] [-Dpage=N] writes a picture, and ends.
 */
public class NewYear extends Application {
    static final int LIGHTS = 2027;
    static final double WIDTH = 1280, HEIGHT = 800, BREATH = 10, GOLDEN = 2.399963229728653;
    static final Color GOLD = Color.web("#ffcc73"), ROSE = Color.web("#ff809e"), VIOLET = Color.web("#9e73ff"), TEAL = Color.web("#59d9e0");

    static double smooth(double a, double b, double v) {
        v = Math.clamp((v - a) / (b - a), 0.0, 1.0);
        return v * v * (3 - 2 * v);
    }
    static double mix(double a, double b, double k) { return a + (b - a) * k; }
    static double breath(double t) { return .5 - .5 * Math.cos(2 * Math.PI * t / BREATH); }
    static double toward(double v, double goal, double step) { return v + Math.clamp(goal - v, -step, step); }

    static final String FAMILY = Font.getFamilies().contains("Lato Light") ? "Lato Light" : "Sans";
    static Font font(double size) { return Font.font(FAMILY, size); }
    static Text text(String s, double size, Paint fill) {
        Text t = new Text(s);
        t.setFont(font(size));
        t.setFill(fill);
        return t;
    }

    static final String CSS = """
        .root { -fx-base: #241c46; -fx-accent: #ffcc73; -fx-focus-color: #59d9e0; -fx-faint-focus-color: transparent; }
        .text-field { -fx-background-color: rgba(255,255,255,.09); -fx-background-radius: 12; -fx-border-color: rgba(255,255,255,.35);
            -fx-border-radius: 12; -fx-text-fill: white; -fx-prompt-text-fill: rgba(255,255,255,.5); -fx-font-size: 19; -fx-padding: 9 14 9 14;
            -fx-highlight-fill: #59d9e0; }
        .text-field:focused { -fx-border-color: #59d9e0; }
        .button, .toggle-button { -fx-background-color: rgba(255,255,255,.08); -fx-background-radius: 20; -fx-border-color: rgba(255,255,255,.3);
            -fx-border-radius: 20; -fx-text-fill: white; -fx-font-size: 16; -fx-padding: 6 16 6 16; }
        .button:hover, .toggle-button:hover { -fx-background-color: rgba(255,255,255,.2); }
        .toggle-button:selected { -fx-background-color: rgba(89,217,224,.35); -fx-border-color: #59d9e0; }
        .slider .track { -fx-background-color: rgba(255,255,255,.25); -fx-pref-height: 3; }
        .slider .thumb { -fx-background-color: #ffcc73; -fx-background-radius: 12; -fx-padding: 10; }
        """;

    //
    // The sky, the flower and the lights
    //

    final Pane root = new Pane();
    final Group content = new Group();              // 1280 by 800, whatever the window is
    static final LinearGradient NIGHT = down("#02040f", "#070a22", "#150a26", "#170922"), MORNING = down("#1b2056", "#3a2c68", "#8a4a63", "#b8654f");
    final Color[] aurora = {Color.web("#0d6e60"), Color.web("#2348a0"), Color.web("#4b2ea0"), Color.web("#6e1f66"), Color.web("#c07a60")};
    /** The sky has no edges, so it is drawn small, and made larger. */
    final Canvas small = new Canvas(320, 200);
    final Canvas canvas = new Canvas();
    final Group flower = new Group(), words = new Group(), tour = new Group();
    final Group[] layers = new Group[4];
    final Image blue = sprite(Color.web("#a8c4ff")), warm = sprite(Color.web("#ffb8a0")), golden = sprite(Color.web("#ffd98f"));

    final double[] restX = new double[LIGHTS], restY = new double[LIGHTS], goalX = new double[LIGHTS], goalY = new double[LIGHTS],
            seed = new double[LIGHTS], seed2 = new double[LIGHTS];

    double time, story, touring, gather, live;
    boolean onTour;
    int page;

    static Image sprite(Color c) {
        int n = 32;
        WritableImage image = new WritableImage(n, n);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double d = Math.max(0, 1 - Math.hypot(x + .5 - n / 2.0, y + .5 - n / 2.0) / (n / 2.0));
            double a = Math.min(1, d * d * .7 + smooth(.55, .85, d));
            image.getPixelWriter().setColor(x, y, c.interpolate(Color.WHITE, smooth(.5, 1, d)).deriveColor(0, 1, 1, a));
        }
        return image;
    }

    static LinearGradient down(String... colors) {
        Stop[] stops = new Stop[colors.length];
        for (int i = 0; i < stops.length; i++) stops[i] = new Stop(i / (stops.length - 1.0), Color.web(colors[i]));
        return new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE, stops);
    }

    void sky(double w, double h, double in) {
        GraphicsContext g = small.getGraphicsContext2D();
        double sw = small.getWidth(), sh = small.getHeight();
        g.setGlobalAlpha(1);
        g.setFill(NIGHT);
        g.fillRect(0, 0, sw, sh);
        g.setGlobalAlpha(.85 * gather);
        g.setFill(MORNING);
        g.fillRect(0, 0, sw, sh);
        double[][] ways = {{.12, .12, .55}, {.85, .30, .60}, {.30, .45, .55}, {.62, .75, .60}, {.5, .45, .42}};
        for (int i = 0; i < aurora.length; i++) {
            boolean sun = i == 4;
            double x = sw * (ways[i][0] + (sun ? 0 : .13 * Math.sin(time * .06 + i * 2.1))), y = sh * (ways[i][1] + (sun ? 0 : .09 * Math.cos(time * .05 + i * 1.3)));
            double r = sw * ways[i][2] * (.92 + .08 * in);
            Color c = aurora[i];
            g.setGlobalAlpha(sun ? .10 + .20 * in + .30 * gather : (.55 + .35 * in) * (1 - .5 * gather));
            g.setFill(new RadialGradient(0, 0, x, y, r, false, CycleMethod.NO_CYCLE, new Stop(0, c), new Stop(.35, c.deriveColor(0, 1, 1, .55)),
                    new Stop(.7, c.deriveColor(0, 1, 1, .14)), new Stop(1, c.deriveColor(0, 1, 1, 0))));
            g.fillRect(0, 0, sw, sh);
        }
        // A little more than the window, for the edges of a larger picture are soft.
        small.getTransforms().setAll(new Scale(w / (sw - 4), h / (sh - 4)), new Translate(-2, -2));
    }

    static Path petal(double size, Color c) {
        Path p = new Path(new MoveTo(0, 0), new QuadCurveTo(.30 * size, -.22 * size, .23 * size, -.58 * size),
                new QuadCurveTo(.175 * size, -.86 * size, 0, -size), new QuadCurveTo(-.175 * size, -.86 * size, -.23 * size, -.58 * size),
                new QuadCurveTo(-.30 * size, -.22 * size, 0, 0), new ClosePath());
        Color clear = c.deriveColor(0, 1, 1, 0);
        p.setFill(new LinearGradient(0, 0, 0, -size, false, CycleMethod.NO_CYCLE, new Stop(0, c.deriveColor(0, 1, 1, .12)), new Stop(1, c.deriveColor(0, 1, 1, .46))));
        p.setStroke(new LinearGradient(0, 0, 0, -size, false, CycleMethod.NO_CYCLE, new Stop(.1, clear), new Stop(1, c.interpolate(Color.WHITE, .25))));
        p.setStrokeWidth(1.4);
        return p;
    }

    void flower() {
        Color[] colors = {GOLD, ROSE, VIOLET, TEAL};
        for (int k = 3; k >= 0; k--) {
            int n = k < 2 ? 8 : 16;
            Group g = layers[k] = new Group();
            for (int i = 0; i < n; i++) {
                Path p = petal(400 * largest(k), colors[k]);
                p.getTransforms().add(new Rotate(360.0 * i / n + (k % 2) * 180.0 / n));
                g.getChildren().add(p);
            }
            // Its picture turns and grows, and is not drawn again for that.
            g.setCache(true);
            g.setCacheHint(CacheHint.SPEED);
            flower.getChildren().add(g);
        }
    }
    static double largest(int k) { return .26 + .165 * k; }

    /** Where the lights are at rest, and where in 2027. */
    void scatter() {
        SnapshotParameters clear = new SnapshotParameters();
        clear.setFill(Color.WHITE);
        // Small spaces, for the digits are not to touch.
        HBox digits = new HBox(18);
        for (char c : "2027".toCharArray()) digits.getChildren().add(text("" + c, 400, Color.BLACK));
        new Scene(digits);
        WritableImage image = digits.snapshot(clear, null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        PixelReader pixels = image.getPixelReader();
        List<double[]> ink = new ArrayList<>();
        double top = h, bottom = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if ((pixels.getArgb(x, y) & 255) < 100) {
            ink.add(new double[] {x, y});
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        Random random = new Random(LIGHTS);
        List<double[]> goals = new ArrayList<>(), rest = new ArrayList<>();
        double scale = 2.3 / w, middle = (top + bottom) / 2;
        for (int i = 0; i < LIGHTS; i++) {
            // Of some places the one that is farthest from all others.
            double[] best = null;
            double far = -1;
            for (int k = 0; k < 8 && !ink.isEmpty(); k++) {
                double[] p = ink.get(random.nextInt(ink.size()));
                double x = (p[0] + random.nextDouble() - w / 2.0) * scale, y = (p[1] + random.nextDouble() - middle) * scale, near = 1e9;
                for (double[] g : goals) near = Math.min(near, (g[0] - x) * (g[0] - x) + (g[1] - y) * (g[1] - y));
                if (near > far) { far = near; best = new double[] {x, y}; }
            }
            goals.add(best != null ? best : new double[2]);
            double r = 2.1 * Math.sqrt((i + .5) / LIGHTS);
            rest.add(new double[] {r * Math.cos(i * GOLDEN), r * Math.sin(i * GOLDEN)});
        }
        // By their direction, so that they need not cross each other.
        Comparator<double[]> turned = Comparator.comparingDouble(p -> Math.atan2(p[1], p[0]));
        goals.sort(turned);
        rest.sort(turned);
        for (int i = 0; i < LIGHTS; i++) {
            restX[i] = rest.get(i)[0]; restY[i] = rest.get(i)[1];
            goalX[i] = goals.get(i)[0]; goalY[i] = goals.get(i)[1] - .08;
            seed[i] = random.nextDouble(); seed2[i] = random.nextDouble();
        }
    }

    void lights(double unit) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        double cx = canvas.getWidth() / 2, cy = canvas.getHeight() / 2, turn = time * .025, spread = mix(.92, 1, breath(time));
        double c = Math.cos(turn) * spread, s = Math.sin(turn) * spread;
        for (int i = 0; i < LIGHTS; i++) {
            double k = smooth(0, 1, gather * 1.7 - seed[i] * .7);
            double x = mix(restX[i] * c - restY[i] * s, goalX[i], k), y = mix(restX[i] * s + restY[i] * c, goalY[i], k);
            double swirl = k * (1 - k) * 3.2;
            if (swirl > .001) {
                double sc = Math.cos(swirl), ss = Math.sin(swirl), x1 = x * sc - y * ss;
                y = x * ss + y * sc;
                x = x1;
            }
            if (k < 1) {
                x += (1 - k) * .02 * Math.sin(time * .31 + seed[i] * 40);
                y += (1 - k) * .02 * Math.cos(time * .27 + seed2[i] * 40);
            }
            if (live > 0 && flow.has) {
                x = mix(x, .70 + .70 * flow.x(i), live);
                y = mix(y, .02 - .70 * flow.y(i), live);
            }
            double twinkle = .62 + .38 * Math.sin(time * (.5 + seed2[i]) + seed[i] * 60), near = Math.max(k, live);
            double size = unit * mix(.014 + .018 * seed[i] * seed[i], .025, near);
            double sx = cx + x * unit, sy = cy + y * unit;
            if (sx < -20 || sy < -20 || sx > 2 * cx + 20 || sy > 2 * cy + 20) continue;
            g.setGlobalAlpha(Math.clamp(mix(.2 + .7 * twinkle * seed[i], .7 + .3 * twinkle, near) * (live > 0 ? 1 : 1 - .5 * touring), 0.0, 1.0));
            g.drawImage(near > .5 ? golden : seed2[i] < .6 ? blue : warm, sx - size / 2, sy - size / 2, size, size);
        }
    }

    //
    // The words, each letter by itself
    //

    static final String[][] VERSES = {
        {"Breathe in", "Breathe out"}, {"Let the shoulders fall", "Let the light in"}, {"This breath", "has never happened before"},
        {"Every letter here", "is made of curves"}, {"Nothing to finish", "Nothing to begin"}, {"Only this", "and this"}, {"", ""},
        {"Happy New Year", null}, {"May it be kind to you", "and you to it"}, {"Thank you", "for being here"},
    };
    int said = -1;

    /** One Text for each letter, with its middle in the middle. */
    static Group letters(String s, double size) {
        Group g = new Group();
        double x = 0;
        for (char c : s.toCharArray()) {
            Text t = text("" + c, size, Color.WHITE);
            t.setX(x);
            g.getChildren().add(t);
            x += (c == ' ' ? size * .28 : t.getLayoutBounds().getWidth()) + size * .015;
        }
        for (Node n : g.getChildren()) ((Text) n).setX(((Text) n).getX() - x / 2);
        return g;
    }

    void say() {
        double b = story / BREATH, t = b - Math.floor(b);
        int verse = (int) b % VERSES.length, half = VERSES[verse][1] == null || t < .5 ? 0 : 1;
        boolean whole = VERSES[verse][1] == null;
        if (said != verse * 2 + half) {
            said = verse * 2 + half;
            words.getChildren().setAll(letters(VERSES[verse][half], whole ? 66 : 44));
        }
        double at = whole ? t * 2 : (t - half * .5) * 2;
        List<Node> all = ((Group) words.getChildren().get(0)).getChildren();
        double end = whole ? 1.75 : .84;
        for (int i = 0; i < all.size(); i++) {
            double wait = .25 * i / Math.max(1, all.size()), in = smooth(.03 + wait, .28 + wait, at), out = smooth(end + wait * .3, end + .15, at);
            Node n = all.get(i);
            n.setOpacity(in * (1 - out) * .95);
            n.setTranslateY((1 - in) * 22 - out * 18);
            n.setRotate((1 - in) * (i % 2 == 0 ? 14 : -14));
        }
        words.setOpacity(1 - touring);
        words.setLayoutX(WIDTH / 2);
        words.setLayoutY(whole ? 706 : 716);
    }

    //
    // The tour
    //

    abstract class Page {
        final String title;
        final Group nodes = new Group();
        Page(String title, String... lines) {
            this.title = title;
            Text t = text(title, 46, GOLD);
            t.relocate(48, 52);
            nodes.getChildren().add(t);
            lines(48, 150, lines);
        }
        void lines(double x, double y, String... lines) {
            for (String line : lines) {
                Text t = text(line, 24, Color.WHITE);
                t.setX(x); t.setY(y + 10);
                nodes.getChildren().add(t);
                y += 37;
            }
        }
        <T extends Region> T add(T n, double x, double y, double width) {
            n.setLayoutX(x); n.setLayoutY(y); n.setPrefWidth(width);
            nodes.getChildren().add(n);
            return n;
        }
        void change(int by) { }
        void frame(double dt) { }
        void shown() { }
    }

    static String[] m(String... s) { return s; }

    class History extends Page {
        static final String[][] MOMENTS = {
            m("December 2008", "JavaFX 1.0", "Rich pictures for Java, at first", "with a script language of its own."),
            m("2011", "JavaFX 2.0", "It is all Java now, and becomes", "open source: OpenJFX."),
            m("2011", "Curves on the GPU", "Rami Santina describes how to draw NURBS shapes", "that are sharp at any size. JogAmp's Graph uses it."),
            m("10 May 2024", "gamp begins", "Sven Göthel brings what JogAmp does to C++", "and WebAssembly."),
            m("29 December 2026", "ftlc compiles Java", "The Faster Than Light Compiler builds OpenJDK 25,", "and is the JIT compiler inside it."),
            m("30 December 2026", "JavaFX on gamp", "Window, keys, touch and the curves of this text", "come from gamp, on a desktop or a bare console."),
            m("2027", "You are here", "All that came before made this moment possible.", "What comes next is not written yet."),
        };
        final Slider slider = new Slider(0, MOMENTS.length - 1, 0);
        final Text when = text("", 28, TEAL), what = text("", 68, Color.WHITE), one = text("", 26, Color.WHITE), two = text("", 26, Color.WHITE);
        double fade = 1;
        int shown = -1;
        History() {
            super("How we got here");
            when.setX(48); when.setY(200); what.setX(48); what.setY(284); one.setX(48); one.setY(350); two.setX(48); two.setY(388);
            nodes.getChildren().addAll(when, what, one, two);
            add(slider, 48, 560, 1184);
            slider.setBlockIncrement(1);
            for (int i = 0; i < MOMENTS.length; i++) {
                String s = MOMENTS[i][0];
                Text year = text(s.substring(s.length() - 4), 18, Color.web("#ffffffaa"));
                year.setX(60 + i * 1160.0 / (MOMENTS.length - 1) - year.getLayoutBounds().getWidth() / 2);
                year.setY(620);
                nodes.getChildren().add(year);
            }
        }
        @Override void change(int by) { slider.setValue(Math.round(slider.getValue()) - by); }
        @Override void frame(double dt) {
            int at = (int) Math.round(slider.getValue());
            fade = toward(fade, at == shown ? 1 : 0, dt * 4);
            if (at != shown && fade == 0) {
                shown = at;
                when.setText(MOMENTS[at][0]); what.setText(MOMENTS[at][1]); one.setText(MOMENTS[at][2]); two.setText(MOMENTS[at][3]);
            }
            for (Text t : new Text[] {when, what, one, two}) { t.setOpacity(fade); t.setTranslateX(18 * (1 - fade)); }
        }
    }

    class Zoom extends Page {
        final TextField field = new TextField("åå&");
        final Slider size = new Slider(20, 460, 150);
        final Text big = text("", 150, Color.WHITE), number = text("", 40, GOLD);
        final Group turned = new Group(big);
        Zoom() {
            super("Text without pixels", "Write something, and make it as large", "as you like. gamp draws the letters", "from their curves, each time anew:", "it may turn and grow, and stays sharp.");
            add(field, 48, 330, 380);
            field.setText("Hej 2027");
            add(size, 48, 410, 380);
            number.setX(48); number.setY(500);
            big.textProperty().bind(field.textProperty());
            big.setTextOrigin(VPos.CENTER);
            Rectangle clip = new Rectangle(480, 110, 770, 570);
            Group box = new Group(turned);
            box.setClip(clip);
            nodes.getChildren().addAll(number, box);
        }
        @Override void change(int by) { size.setValue(size.getValue() * Math.pow(1.15, by)); }
        double now = 150;
        @Override void frame(double dt) {
            now += (size.getValue() - now) * (1 - Math.exp(-dt * 6));
            // By a transform, as an animation would.
            double k = now / 150;
            big.setX(-big.getLayoutBounds().getWidth() / 2);
            turned.getTransforms().setAll(new Translate(865, 395), new Rotate(8 * Math.sin(time * .5)), new Scale(k, k));
            number.setText(Math.round(now) + " pixels high");
        }
    }

    class Curve extends Page {
        final Circle[] points = {point(560, 600, Color.WHITE), point(800, 170, TEAL), point(1180, 600, Color.WHITE)};
        final Path shape = new Path();
        final Line left = line(), right = line(), between = line();
        final Circle pen = new Circle(9, GOLD), p1 = new Circle(6, ROSE), p2 = new Circle(6, ROSE);
        final Slider slider = new Slider(0, 1, .5);
        boolean moved;
        Curve() {
            super("A curve you can hold", "Three points make a curve.", "Two dots walk along the lines,", "and a third walks between them:", "where it goes is the curve.", "", "Take the three points and move them.");
            add(slider, 48, 420, 380);
            slider.valueProperty().addListener((o, a, b) -> { if (slider.isValueChanging() || slider.isPressed()) moved = true; });
            shape.setFill(Color.web("#ffcc7340"));
            shape.setStroke(GOLD);
            shape.setStrokeWidth(3);
            nodes.getChildren().addAll(shape, left, right, between, p1, p2, pen);
            nodes.getChildren().addAll(points);
        }
        Line line() { Line l = new Line(); l.setStroke(Color.web("#ffffff66")); l.setStrokeWidth(1.5); return l; }
        Circle point(double x, double y, Color c) {
            Circle p = new Circle(x, y, 15, c);
            p.setStroke(Color.web("#ffffff55")); p.setStrokeWidth(8); p.setStrokeType(StrokeType.OUTSIDE);
            p.setCursor(Cursor.HAND);
            p.setOnMouseDragged(e -> { p.setCenterX(Math.clamp(e.getX(), 480, 1250)); p.setCenterY(Math.clamp(e.getY(), 110, 690)); });
            return p;
        }
        @Override void change(int by) { moved = true; slider.setValue(slider.getValue() + by * .04); }
        @Override void shown() { moved = false; }
        @Override void frame(double dt) {
            if (!moved) slider.setValue(.5 - .5 * Math.cos(time * .8));
            double t = slider.getValue();
            Circle a = points[0], c = points[1], b = points[2];
            shape.getElements().setAll(new MoveTo(a.getCenterX(), a.getCenterY()),
                    new QuadCurveTo(c.getCenterX(), c.getCenterY(), b.getCenterX(), b.getCenterY()));
            join(left, a, c); join(right, c, b);
            place(p1, a, c, t); place(p2, c, b, t);
            join(between, p1, p2);
            place(pen, p1, p2, t);
        }
        void join(Line l, Circle a, Circle b) { l.setStartX(a.getCenterX()); l.setStartY(a.getCenterY()); l.setEndX(b.getCenterX()); l.setEndY(b.getCenterY()); }
        void place(Circle p, Circle a, Circle b, double t) { p.setCenterX(mix(a.getCenterX(), b.getCenterX(), t)); p.setCenterY(mix(a.getCenterY(), b.getCenterY(), t)); }
    }

    /** Formulas as C, by ftlc to machine code, and by a method handle back into Java. */
    static class Flow {
        final String ftlc = find();
        final MemorySegment xy = Arena.global().allocate(ValueLayout.JAVA_FLOAT, LIGHTS * 2L), old = Arena.global().allocate(ValueLayout.JAVA_FLOAT, LIGHTS * 2L);
        MethodHandle now, before;
        double age = 10, milliseconds;
        String error, next;      // next is what was asked for meanwhile
        boolean has, busy;
        int count;

        static String find() {
            List<String> places = new ArrayList<>();
            if (System.getProperty("ftlc") != null) places.add(System.getProperty("ftlc"));
            if (System.getenv("FTLC") != null) places.add(System.getenv("FTLC"));
            for (File d = new File("").getAbsoluteFile(); d != null; d = d.getParentFile()) places.add(d + "/ftlc/build/bin/ftlc");
            for (String d : Objects.requireNonNullElse(System.getenv("PATH"), "").split(":")) places.add(d + "/ftlc");
            for (String p : places) if (new File(p).isFile() && new File(p).canExecute()) return p;
            return null;
        }

        void compile(String formula) {
            if (ftlc == null) return;
            if (busy) {
                next = formula;
                return;
            }
            busy = true;
            String name = "flow" + ProcessHandle.current().pid() + "_" + count + ".so";
            CompletableFuture.supplyAsync(() -> {
                java.nio.file.Path dir = null;
                try {
                    dir = Files.createTempDirectory("javafx-flow");
                    java.nio.file.Path c = dir.resolve("flow.c"), so = dir.resolve(name), errors = dir.resolve("errors");
                    Files.writeString(c, """
                        #include <math.h>
                        #define sin sinf
                        #define cos cosf
                        #define tan tanf
                        #define sqrt sqrtf
                        #define exp expf
                        #define pow powf
                        #define abs fabsf
                        __attribute__((visibility("default"))) void flow(float *xy, int n, float t) {
                          for (int i = 0; i < n; ++i) {
                            float u = (i + 0.5f) / n, r = sqrtf(u), a = i * 2.39996323f, x = 0, y = 0;
                        """ + formula + ";\n    xy[2 * i] = x; xy[2 * i + 1] = y;\n  }\n}\n");
                    long begin = System.nanoTime();
                    // The libraries stay loaded, and ftlc gives each its addresses by its name.
                    int rc = new ProcessBuilder(ftlc, "-O2", "-shared", c.toString(), "-o", so.toString()).redirectErrorStream(true)
                            .redirectOutput(errors.toFile()).start().waitFor();
                    double ms = (System.nanoTime() - begin) / 1e6;
                    if (rc != 0) {
                        String s = Files.readAllLines(errors).stream().filter(l -> l.contains("error:")).findFirst().orElse("error: ftlc cannot compile this");
                        throw new IllegalArgumentException(s.substring(s.indexOf("error:")));
                    }
                    MethodHandle h = Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup(so, Arena.global()).find("flow").orElseThrow(),
                            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_FLOAT));
                    return Map.entry(h, ms);
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e.toString());
                } finally {
                    if (dir != null) for (String f : new String[] {"flow.c", name, "errors", ""}) dir.resolve(f).toFile().delete();
                }
            }).whenComplete((made, e) -> Platform.runLater(() -> {
                busy = false;
                count++;
                error = e == null ? null : (e.getCause() != null ? e.getCause() : e).getMessage();
                if (next != null) {
                    String waiting = next;
                    next = null;
                    compile(waiting);
                }
                if (e != null) return;
                before = now != null ? now : made.getKey();
                now = made.getKey();
                milliseconds = made.getValue();
                age = 0;
            }));
        }

        void frame(double t, double dt) {
            if (now == null) return;
            age += dt;
            try {
                now.invokeExact(xy, LIGHTS, (float) t);
                if (age < 1.6) before.invokeExact(old, LIGHTS, (float) t);
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
            has = true;
        }
        double at(long i) {
            double v = xy.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            if (age < 1.6) v = mix(old.getAtIndex(ValueLayout.JAVA_FLOAT, i), v, smooth(0, 1.6, age));
            return Double.isFinite(v) ? v : 0;
        }
        double x(int i) { return at(2L * i); }
        double y(int i) { return at(2L * i + 1); }
    }
    final Flow flow = new Flow();

    class Compiler extends Page {
        static final String[][] FORMULAS = {
            m("Sunflower", "x = r*cos(a + t/9); y = r*sin(a + t/9)"),
            m("Heart", "float k = sin(a); x = r*k*k*k; y = r*(.8*cos(a) - .3*cos(2*a) - .12*cos(3*a) - .06*cos(4*a))"),
            m("Galaxy", "float w = a - t/4 + .35*sin(2*(a - t/4) + 6*r); x = r*cos(w); y = .6*r*sin(w)"),
            m("Rose", "float k = cos(2.5*a)*(.85 + .15*r); x = k*cos(a + t/7); y = k*sin(a + t/7)"),
            m("Water", "x = 2*u - 1; y = .5*r*sin(a) + .18*sin(7*u + t)"),
        };
        final TextField field = new TextField();
        final ToggleGroup group = new ToggleGroup();
        final Text result = text("", 28, GOLD), frame = text("One picture at 60 a second lasts 16.7 ms.", 20, Color.web("#ffffffbb"));
        final Rectangle bar = new Rectangle(48, 440, 0, 5), scale = new Rectangle(48, 500, 16.7 * 8, 5);
        int choice;
        Compiler() {
            super("Compiled while you watch", "Write where the lights shall be: ftlc makes", "machine code of it, and Java calls that.");
            FlowPane choices = add(new FlowPane(8, 8), 48, 240, 430);
            for (String[] f : FORMULAS) {
                ToggleButton b = new ToggleButton(f[0]);
                b.setFocusTraversable(false);
                b.setToggleGroup(group);
                b.setOnAction(e -> choose(Arrays.asList(FORMULAS).indexOf(f)));
                choices.getChildren().add(b);
            }
            add(field, 48, 332, 430);
            field.setOnAction(e -> { group.selectToggle(null); flow.compile(field.getText()); });
            result.setX(48); result.setY(424); frame.setX(48); frame.setY(487);
            bar.setFill(GOLD); scale.setFill(TEAL);
            nodes.getChildren().addAll(result, frame, bar, scale);
            lines(48, 560, "r and a: a sunflower's radius and angle", "u: 0 to 1 along the 2027 lights", "t: seconds. Enter compiles it.");
        }
        void choose(int i) {
            choice = Math.floorMod(i, FORMULAS.length);
            group.selectToggle(group.getToggles().get(choice));
            field.setText(FORMULAS[choice][1]);
            field.positionCaret(0);
            flow.compile(field.getText());
        }
        @Override void change(int by) { choose(choice - by); }
        @Override void shown() { if (flow.now == null) choose(1); }
        @Override void frame(double dt) {
            String s = flow.ftlc == null ? "No ftlc was found: -Dftlc=FILE" : flow.error != null ? flow.error
                    : flow.count == 0 ? "" : String.format(Locale.ROOT, "Compiled in %.1f ms", flow.milliseconds);
            result.setFill(flow.error != null || flow.ftlc == null ? ROSE : GOLD);
            result.setFont(font(flow.error != null ? 18 : 28));
            result.setText(s);
            bar.setWidth(flow.error != null ? 0 : Math.min(430, flow.milliseconds * 8) * smooth(0, .6, flow.age));
        }
    }

    class Wish extends Page {
        final TextField field = new TextField();
        final List<Node> rising = new ArrayList<>();
        final Map<Node, double[]> ways = new IdentityHashMap<>();
        Wish() {
            super("Make a wish", "Write one for the new year,", "press Enter, and let it go.", "", "Nobody keeps it: it is gone", "when it reaches the sky.");
            field.setPromptText("I wish ...");
            add(field, 48, 360, 420);
            field.setOnAction(e -> {
                // What is still on its way has had its time.
                for (double[] w : ways.values()) w[0] = Math.max(w[0], w[1] + 8);
                release(field.getText());
                field.clear();
            });
        }
        @Override void shown() { if (rising.isEmpty()) release("peace for everyone"); }
        void release(String s) {
            Group g = letters(s, 44);
            int i = 0;
            for (Node n : g.getChildren()) ways.put(n, new double[] {0, i++ * .09, Math.random(), Math.random()});
            for (Node n : List.copyOf(g.getChildren())) {
                n.setLayoutX(820); n.setLayoutY(640);
                n.setOpacity(0);
                rising.add(n);
                nodes.getChildren().add(n);
            }
        }
        @Override void frame(double dt) {
            for (Iterator<Node> all = rising.iterator(); all.hasNext(); ) {
                Node n = all.next();
                double[] w = ways.get(n);
                w[0] += dt;
                double t = w[0] - w[1], up = Math.max(0, t - 1.2);
                n.setOpacity(smooth(0, .8, t) * (1 - smooth(4, 8, up)));
                n.setTranslateY(-9 * up * up - 14 * up);
                n.setTranslateX(Math.sin(up * (.8 + w[2]) + w[3] * 6) * 16 * Math.min(up, 3));
                n.setRotate(Math.sin(up * .9 + w[2] * 6) * 22 * smooth(0, 3, up));
                double k = 1 - .5 * smooth(1, 8, up);
                n.setScaleX(k); n.setScaleY(k);
                if (up > 8) { all.remove(); ways.remove(n); nodes.getChildren().remove(n); }
            }
        }
    }

    Page[] pages;
    final Group holder = new Group();
    final HBox dots = new HBox(12);
    final Text help = text("←  →   pages        ↑  ↓   change        esc   breathe", 18, Color.web("#ffffffcc"));
    final Text hint = text("H   the story behind it        F   whole display", 18, Color.web("#ffffffcc"));
    double turned = 10, hinted = 12;

    void tour() {
        pages = new Page[] {new History(), new Zoom(), new Curve(), new Compiler(), new Wish()};
        Button back = new Button("‹"), on = new Button("›"), end = new Button("×");
        for (Button b : new Button[] {back, on, end}) b.setFocusTraversable(false);
        back.setOnAction(e -> turn(-1)); on.setOnAction(e -> turn(1)); end.setOnAction(e -> tour(false));
        back.relocate(48, 728); on.relocate(1190, 728); end.relocate(1190, 44);
        dots.setAlignment(Pos.CENTER);
        for (Page p : pages) dots.getChildren().add(new Circle(4));
        dots.setLayoutX(WIDTH / 2 - pages.length * 10); dots.setLayoutY(724);
        for (Text t : new Text[] {help, hint}) { t.setX(WIDTH / 2 - t.getLayoutBounds().getWidth() / 2); t.setY(770); }
        tour.getChildren().addAll(holder, back, on, end, dots, help);
        hint.setOnMouseClicked(e -> tour(true));
    }
    void tour(boolean on) {
        onTour = on;
        if (on) show(page);
        root.requestFocus();
        hinted = 8;
    }
    void turn(int by) { if (onTour) show(Math.floorMod(page + by, pages.length)); }
    void show(int which) {
        page = which;
        turned = 0;
        holder.getChildren().setAll(pages[page].nodes);
        for (int i = 0; i < pages.length; i++) {
            Circle c = (Circle) dots.getChildren().get(i);
            c.setFill(i == page ? GOLD : Color.web("#ffffff88"));
            c.setRadius(i == page ? 7 : 4);
        }
        pages[page].shown();
        root.requestFocus();
    }

    void key(KeyEvent e) {
        hinted = Math.max(hinted, 5);
        boolean writing = root.getScene().getFocusOwner() instanceof TextInputControl;
        switch (e.getCode()) {
            case ESCAPE -> { if (writing) root.requestFocus(); else if (onTour) tour(false); else Platform.exit(); }
            case UP, DOWN -> { if (onTour) pages[page].change(e.getCode() == KeyCode.UP ? 1 : -1); }
            case LEFT, RIGHT -> { if (writing) return; turn(e.getCode() == KeyCode.LEFT ? -1 : 1); }
            case H -> { if (writing) return; tour(!onTour); }
            case F -> { if (writing) return; Stage s = (Stage) root.getScene().getWindow(); s.setFullScreen(!s.isFullScreen()); }
            default -> { return; }
        }
        e.consume();
    }

    //
    // Time
    //

    void update(double dt) {
        time += dt;
        turned += dt;
        hinted = Math.max(0, hinted - dt);
        if (!onTour) story += dt;
        touring = toward(touring, onTour ? 1 : 0, dt / 1.5);
        double b = story / BREATH % VERSES.length;
        gather = toward(gather, onTour ? 0 : smooth(6, 6.95, b) * (1 - smooth(9, 9.9, b)), dt / 2);
        boolean flowing = onTour && pages[page] instanceof Compiler && flow.now != null;
        live = toward(live, flowing ? 1 : 0, dt / 1.5);
        if (live > 0 || flowing) flow.frame(time, dt);
        if (touring > 0) pages[page].frame(dt);
    }

    void draw() {
        double w = root.getWidth(), h = root.getHeight(), scale = Math.min(w / WIDTH, h / HEIGHT), unit = 400 * scale, in = breath(time);
        if (w <= 0 || h <= 0) return;
        sky(w, h, in);
        if (canvas.getWidth() != w) canvas.setWidth(w);
        if (canvas.getHeight() != h) canvas.setHeight(h);
        lights(unit);

        content.getTransforms().setAll(new Translate((w - WIDTH * scale) / 2, (h - HEIGHT * scale) / 2), new Scale(scale, scale));
        flower.setLayoutX(WIDTH / 2); flower.setLayoutY(HEIGHT / 2 - 40);
        flower.setOpacity((1 - .72 * gather) * (1 - touring));
        flower.setVisible(touring < 1);
        for (int k = 0; k < 4; k++) {
            double open = smooth(.06 * k, .76 + .08 * k, in), size = (.20 + .115 * k + (.06 + .05 * k) * open) / largest(k);
            layers[k].setScaleX(size); layers[k].setScaleY(size);
            layers[k].setRotate((k % 2 == 0 ? -1.15 : 1.15) * time);
            layers[k].setOpacity(.7 + .3 * open);
        }
        say();
        tour.setVisible(touring > 0);
        tour.setOpacity(smooth(.2, 1, touring));
        double a = smooth(0, .7, turned);
        holder.setOpacity(a);
        holder.setTranslateX(24 * (1 - a));
        hint.setOpacity(smooth(0, 2, hinted) * (1 - touring) * smooth(1, 4, time));
        hint.setVisible(touring < .5);
    }

    @Override public void start(Stage stage) {
        flower();
        scatter();
        tour();
        content.getChildren().addAll(flower, words, tour, hint);
        root.getChildren().addAll(small, canvas, content);
        for (Node n : root.getChildren()) n.setMouseTransparent(n != content);
        root.setFocusTraversable(true);
        root.setOnMousePressed(e -> { hinted = Math.max(hinted, 5); root.requestFocus(); });
        boolean desktop = System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null || System.getProperty("shot") != null;
        Rectangle2D all = Screen.getPrimary().getBounds();
        Scene scene = new Scene(root, Integer.getInteger("w", desktop ? 1280 : (int) all.getWidth()), Integer.getInteger("h", desktop ? 800 : (int) all.getHeight()), Color.BLACK);
        scene.getStylesheets().add("data:text/css;base64," + Base64.getEncoder().encodeToString(CSS.getBytes()));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
        stage.setTitle("Happy New Year");
        stage.setScene(scene);
        stage.show();
        root.requestFocus();

        String shot = System.getProperty("shot");
        new AnimationTimer() {
            long last;
            int frames;
            @Override public void handle(long now) {
                if (shot == null) {
                    if (last != 0) update(Math.min(.1, (now - last) / 1e9));
                } else if (frames == 0) {
                    double end = Double.parseDouble(System.getProperty("time", "5"));
                    time = story = Math.max(0, end - 12);
                    if (Integer.getInteger("page") != null) { page = Integer.getInteger("page") - 1; tour(true); }
                    while (time < end - .5) update(1 / 30.0);
                } else {
                    update(1 / 60.0);
                    if (flow.busy) frames--;
                }
                last = now;
                draw();
                if (shot != null && ++frames == 150) { stop(); save(scene.snapshot(null), shot); Platform.exit(); }
                count(now);
            }
        }.start();
    }

    // -Dfps=true tells how many pictures there are a second.
    private long since;
    private int pictures;
    void count(long now) {
        if (!Boolean.getBoolean("fps")) return;
        if (since == 0) since = now;
        if (now - since < 2_000_000_000L) { pictures++; return; }
        System.out.printf(Locale.ROOT, "%.1f pictures a second%n", pictures * 1e9 / (now - since));
        since = now;
        pictures = 0;
    }

    static void save(WritableImage image, String file) {
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        var out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        try { javax.imageio.ImageIO.write(out, "png", new File(file)); } catch (Exception e) { e.printStackTrace(); }
        System.out.println(file);
    }
}
