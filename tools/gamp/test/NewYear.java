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
import javafx.scene.effect.*;
import javafx.scene.text.*;
import javafx.scene.transform.*;
import javafx.stage.*;

/**
 * A new year's greeting to breathe with: a lotus on a pond at night, and 2027 fireflies. The breath begins at ten a minute and
 * slows down to less than five. H, or the button, starts a tour of what is behind it: left and right turn its pages, up and
 * down change what a page shows, and Escape goes back to breathing. D lets a drop fall: where its wave is, one sees what it all
 * really is. W, or a click on its
 * address, opens gamp's web page. T flies through a tunnel
 * of letters, G rolls the names of all who are to be thanked, M is for the music, and F for the whole display.
 * gamp's example NewYear2027 is the same without Java.
 *
 * One page compiles a formula with ftlc, and calls it by Java's foreign functions. ftlc is found by -Dftlc=FILE, the environment
 * variable FTLC, in gamp's directory above this one, or on the PATH.
 *
 * It begins with what gamp is: any key goes on from there, and I shows that again. -Dintro=false begins at the pond.
 * -Dquiet=true is without music.
 * -Dshot=FILE [-Dtime=SECONDS] [-Dpage=N] writes a picture, and ends.
 */
public class NewYear extends Application {
    static final int LIGHTS = 2027;
    static final double WIDTH = 1280, HEIGHT = 800, BREATH = 10, GOLDEN = 2.399963229728653;
    static final Color GOLD = Color.web("#ffcc73"), ROSE = Color.web("#ff809e"), VIOLET = Color.web("#9e73ff"), TEAL = Color.web("#59d9e0");

    /** From 0 at a to 1 at b, which may be before it */
    static double smooth(double a, double b, double v) {
        v = Math.clamp((v - a) / (b - a), 0.0, 1.0);
        return v * v * (3 - 2 * v);
    }
    static double mix(double a, double b, double k) { return a + (b - a) * k; }
    /** In, a moment of rest, and out, which takes longer: from 0 to 1. */
    static double breath(double b) { b -= Math.floor(b); return smooth(0, .42, b) * (1 - smooth(.50, .98, b)); }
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
        .key .cap, .key .said { -fx-font-family: "FAMILY"; }
        .key .cap { -fx-text-fill: #ffcc73; -fx-font-size: 17; -fx-border-color: #59d9e0; -fx-border-radius: 6; -fx-background-color: rgba(5,8,23,.45);
            -fx-background-radius: 6; -fx-padding: 2 9 2 9; }
        .key .said { -fx-text-fill: rgba(255,255,255,.8); -fx-font-size: 17; }
        .key:hover .cap { -fx-text-fill: white; -fx-border-color: white; -fx-background-color: rgba(89,217,224,.35); }
        .key:hover .said { -fx-text-fill: white; }
        .slider .track { -fx-background-color: rgba(255,255,255,.25); -fx-pref-height: 3; }
        .slider .thumb { -fx-background-color: #ffcc73; -fx-background-radius: 12; -fx-padding: 10; }
        """;

    //
    // The sky, the flower and the lights
    //

    final Pane root = new Pane();
    final Group content = new Group();              // 1280 by 800, whatever the window is
    /** The sky has no edges, so it is drawn small, and made larger. */
    final Canvas sky = new Canvas(480, 300), under = new Canvas(480, 300);
    final Canvas far = new Canvas(), canvas = new Canvas(), fish = new Canvas();
    /** On OpenGL ES the processor has to bend the water, so there are fewer pixels of it. That is soft, as water is. */
    double soft = 3, sharp = 2;
    /** 0 to 3: how much there is, by how fast the pictures come and by the free memory. -Ddetail=N holds it. */
    int detail = Integer.getInteger("detail", Runtime.getRuntime().maxMemory() < 500L << 20 ? 1 : 2);
    double slow, quick;
    static final double[][] DETAILS = {{4, 1}, {3.5, 1.5}, {3, 2}, {1.5, 2}};
    void pace(double took) {
        // One that is hidden behind others gets its turn only once a second.
        if (System.getProperty("detail") != null || shot0 || took > .4 || time < 3) return;
        slow = Math.max(0, slow + (took > .036 ? took : -took));
        quick = took < .0185 ? quick + took : 0;
        Runtime m = Runtime.getRuntime();
        boolean full = m.maxMemory() - m.totalMemory() + m.freeMemory() < 40L << 20;
        int to = (slow > 2.5 || full) && detail > 0 ? detail - 1 : quick > 8 && detail < 3 && !full ? detail + 1 : detail;
        if (to != detail) { detail = to; slow = quick = 0; }
    }
    final SubScene pool = new SubScene(new Group(), 100, 100);
    final Group water = new Group(), words = new Group(), tour = new Group();
    final Image[] fireflies = {sprite(Color.web("#b8ff61")), sprite(Color.web("#ffc757")), sprite(Color.web("#ffd98f")), sprite(Color.web("#c9dcff"))};

    double time, story, touring, gather, live, in, dance, whirl, beside;
    double drop = 1000, comet = 1000, cranes = 1000, wind = 1000, dropX, dropZ;
    int comets, drops = 1, unfolded;
    double intro, past;                             // past: how much one looks at the history
    double yearsGone() { return pages == null ? 0 : pages[page] instanceof Greetings ? 1 : ((History) pages[0]).seen / (History.MOMENTS.length - 1); }
    static final double LEAVES_AT = 50, INTRO = 53.5, JOGAMP_AT = 20.5, CURVES_AT = 28.5, FROM_AT = 37;
    boolean onTour;
    int page;

    static Image sprite(Color c) {
        int n = 32;
        WritableImage image = new WritableImage(n, n);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double d = Math.max(0, 1 - Math.hypot(x + .5 - n / 2.0, y + .5 - n / 2.0) / (n / 2.0));
            double a = Math.min(1, d * d * .55 + smooth(.62, .90, d) * .9);
            image.getPixelWriter().setColor(x, y, c.interpolate(Color.WHITE, smooth(.6, 1, d)).deriveColor(0, 1, 1, a));
        }
        return image;
    }
    static Color mix(Color a, Color b, double k) { return a.interpolate(b, Math.clamp(k, 0.0, 1.0)); }
    static Color thin(Color c, double a) { return Color.color(c.getRed(), c.getGreen(), c.getBlue(), Math.clamp(a, 0.0, 1.0)); }

    //
    // The world: the water is y = 0, the flower is in the middle. And where one stands
    //

    double within;                                  // how much one looks into the flower
    double eyeX, eyeY = 1.45, eyeZ = 4.6, turn, pitch, unit, wide, high;   // the last three: pixels
    final double[] at = new double[3];                                     // where project() found it, and how far away

    boolean project(double x, double y, double z) {
        x -= eyeX; y -= eyeY; z -= eyeZ;
        double ct = Math.cos(turn), st = Math.sin(turn), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double right = x * ct + z * st, away = (x * st - z * ct) * cp + y * sp, up = -(x * st - z * ct) * sp + y * cp;
        at[2] = away;
        if (away < .1) return false;
        at[0] = wide / 2 + right / away / .40 * unit;
        at[1] = high / 2 - up / away / .40 * unit;
        return true;
    }
    /** A place in the sky */
    boolean direction(double x, double y) { return project(eyeX + 90 * x, eyeY + 90 * y, eyeZ - 90); }

    static double during(double b, double from, double there, double leaves, double gone) { return smooth(from, there, b) * (1 - smooth(leaves, gone, b)); }

    void look(double b) {
        double up = smooth(0, 1, touring);
        // Quick at first, and slowly to rest
        double about = (1 - up) * (.07 * Math.sin(time * .05) - .42 * during(b, .9, 2.6, 3.4, 4.6) + .50 * during(b, 4.4, 5.6, 5.9, 6.65) - .22 * during(b, 7.5, 8.8, 9.1, 9.95));
        double close = 4.6 - 1.0 * during(b, 1.6, 2.9, 3.6, 4.8) - .7 * during(b, 5.6, 6.1, 6.2, 6.8) + .1 * Math.cos(time * .06);
        eyeY = 1.45 - .62 * during(b, 3.9, 4.8, 5.2, 6.2) + .55 * during(b, 2.6, 3.2, 3.6, 4.4) + .04 * in;
        within = visionary() ? during(b, 4.02, 4.40, 4.85, 5.5) * (1 - up) : 0;
        eyeX = close * Math.sin(about) * mix(1, .36, within); eyeZ = close * Math.cos(about) * mix(1, .36, within);
        double before = eyeY;
        eyeY = mix(eyeY, 1.55, within);
        turn = -about;
        pitch = mix(mix(Math.atan2(.86 + .10 * gather - before, close), -.70, within) + .47 * smooth(1.4, 4.6, intro) * (1 - smooth(LEAVES_AT - .5, INTRO + 1.5, intro)), mix(.62, .15, smooth(0, 1, past)), up);
        pitch += .19 * party() * (1 - up) * (1 - hills());
        // Among the hills one stands higher, and farther away.
        double there = smooth(0, 1, hills());
        if (there > 0) {
            double aside = 1.3 * Math.sin((tunnel - 9) * .16);
            eyeX = mix(eyeX, aside, there); eyeY = mix(eyeY, 5.6, there); eyeZ = mix(eyeZ, 12.6, there);
            turn = mix(turn, -aside * .045, there);
            pitch = mix(pitch, -.105, there);
        }
        for (Pond p : new Pond[] {pond, mirror}) p.look();
    }

    /** How high the ground is about the lake, that many radians to the right and so far away */
    static double heightAt(double a, double r) {
        return .42 * (r - 8.4) * (1 + .16 * Math.sin(a * 3 + .8) + .10 * Math.sin(a * 7 + r * .35)) + .35 * Math.sin(a * 5 + .52 * r) * smooth(10, 16, r)
            + (1.7 + 1.2 * Math.sin(a * 4 + 1) + .7 * Math.sin(a * 11 + r * .4)) * smooth(21, 30, r);
    }

    /** Hills and valleys about the lake: a mesh, and a picture of meadows, woods and lines of the same height */
    class Hills {
        static final double SIDE = 2.05;
        final PerspectiveCamera camera = new PerspectiveCamera(true);
        final Translate place = new Translate(), low = new Translate();
        final Rotate yaw = new Rotate(0, Rotate.Y_AXIS), nod = new Rotate(0, Rotate.X_AXIS);
        final Scale grown = new Scale();
        final AmbientLight light = new AmbientLight();
        final SubScene scene;
        final List<double[]> homes = new ArrayList<>();
        static double away(double v) { return 8.2 + 27 * v * v + 4 * v; }
        static double lot(int x, int y) { int n = x * 374761393 + y * 668265263; n = (n ^ n >>> 13) * 1274126177; return ((n ^ n >>> 16) & 0xffff) / 65535.0; }
        static double noise(double x, double y) {
            int i = (int) Math.floor(x), j = (int) Math.floor(y);
            double u = smooth(0, 1, x - i), v = smooth(0, 1, y - j);
            return mix(mix(lot(i, j), lot(i + 1, j), u), mix(lot(i, j + 1), lot(i + 1, j + 1), u), v);
        }
        static double cloudy(double x, double y) { return .5 * noise(x, y) + .3 * noise(x * 2.1 + 5, y * 2.1) + .2 * noise(x * 4.3, y * 4.3 + 9); }
        static Image ground() {
            int w = 1024, h = 512;
            WritableImage image = new WritableImage(w, h);
            int[] line = new int[w];
            for (int j = 0; j < h; j++) {
                double r = away((j + .5) / h), next = away((j + 1.5) / h);
                for (int i = 0; i < w; i++) {
                    double a = ((i + .5) / w * 2 - 1) * SIDE, x = r * Math.sin(a), z = -r * Math.cos(a), y = heightAt(a, r), e = .05;
                    double up = (heightAt(a, r + e) - y) / e, along = (heightAt(a + e / r, r) - y) / e, l = Math.sqrt(1 + up * up + along * along);
                    // Outwards is (sin a, -cos a), and to the right (cos a, sin a).
                    double nx = -(up * Math.sin(a) + along * Math.cos(a)) / l, ny = 1 / l, nz = -(-up * Math.cos(a) + along * Math.sin(a)) / l;
                    double lit = .55 + 1.5 * Math.max(0, (nx * .45 + ny * .62 - nz * .35) / .843);
                    double meadow = .6 * cloudy(x * .55 + 60, z * .55 + 60) + .4 * cloudy(x * 2.7 + 90, z * 2.7 + 90);
                    double wood = smooth(.52, .66, cloudy(x * .32 + 31, z * .32 + 31)) * smooth(12, 19, r) * (.6 + .4 * cloudy(x * 5 + 200, z * 5 + 200));
                    double[] c = {mix(.030, .085, meadow), mix(.085, .170, meadow), mix(.070, .095, meadow)}, dark = {.012, .040, .045}, mist = {.060, .095, .170}, shore = {.10, .20, .20}, same = {.06, .34, .36};
                    double height = y * 1.7, width = Math.max(Math.abs(heightAt(a, next) - y), Math.abs(heightAt(a + 2 * SIDE / w, r) - y)) * 1.7;
                    double edge = .5 - Math.abs(height - Math.floor(height) - .5), mark = (1 - smooth(width * .4, width * 1.6, edge)) * .5 * (1 - smooth(.15, .6, width));
                    double fog = Math.clamp((1 - Math.exp(-(r + 12) * .018)) * .8 + Math.exp(-Math.max(y, 0) * .8) * .16, 0.0, 1.0), solid = smooth(8.25, 8.7, r);
                    int argb = (int) Math.round(255 * solid) << 24;
                    for (int q = 0; q < 3; q++) {
                        double v = mix(c[q], dark[q], wood) * lit + shore[q] * Math.exp(-Math.abs(r - 8.5) * 2.2) + same[q] * mark;
                        // 2.4 times as bright, for the dawn: at night there is less light.
                        argb |= (int) Math.round(255 * Math.min(1, mix(v, mist[q], fog) * 2.4)) << 16 - 8 * q;
                    }
                    line[i] = argb;
                }
                image.getPixelWriter().setPixels(0, j, w, 1, PixelFormat.getIntArgbInstance(), line, 0, w);
            }
            return image;
        }
        Hills() {
            int across = 72, along = 44;
            TriangleMesh mesh = new TriangleMesh();
            for (int j = 0; j <= along; j++) for (int i = 0; i <= across; i++) {
                double u = (double) i / across, v = (double) j / along, a = (u * 2 - 1) * SIDE, r = away(v);
                mesh.getPoints().addAll((float) (r * Math.sin(a)), (float) -heightAt(a, r), (float) (r * Math.cos(a)));
                mesh.getTexCoords().addAll((float) u, (float) v);
                if (i == across || j == along) continue;
                int p = j * (across + 1) + i, q = p + across + 1;
                mesh.getFaces().addAll(p, p, p + 1, p + 1, q, q, q, q, p + 1, p + 1, q + 1, q + 1);
            }
            PhongMaterial material = new PhongMaterial(Color.WHITE);
            material.setDiffuseMap(ground());
            material.setSpecularColor(Color.BLACK);
            MeshView view = new MeshView(mesh);
            view.setMaterial(material);
            view.setCullFace(CullFace.NONE);
            view.getTransforms().addAll(low, grown);
            Random random = new Random(7);
            for (int i = 0; i < 70; i++) homes.add(new double[] {(random.nextDouble() * 2 - 1) * 1.1, 13.5 + 14 * random.nextDouble(), random.nextDouble()});
            camera.setNearClip(.3); camera.setFarClip(80); camera.setVerticalFieldOfView(true);
            camera.getTransforms().addAll(place, yaw, nod);
            scene = new SubScene(new Group(view, light), 100, 100, true, SceneAntialiasing.DISABLED);
            scene.setCamera(camera);
            scene.setVisible(false);
        }
        void look(double dawn) {
            double k = hills();
            scene.setVisible(k > 0);
            if (k <= 0) return;
            place.setX(eyeX); place.setY(-eyeY); place.setZ(-eyeZ);
            yaw.setAngle(Math.toDegrees(turn)); nod.setAngle(Math.toDegrees(pitch));
            camera.setFieldOfView(2 * Math.toDegrees(Math.atan(.40 * high / unit / 2)));
            grown.setY(Math.max(.01, growth())); low.setY(.4 * (1 - k));
            scene.setOpacity(smooth(0, .25, k));
            light.setColor(mix(Color.color(.42, .42, .42), Color.color(1, .72, .55), dawn));
            double fine = Math.min(1.5, sharp);
            if (scene.getWidth() != wide * fine) scene.setWidth(wide * fine);
            if (scene.getHeight() != high * fine) scene.setHeight(high * fine);
            scene.getTransforms().setAll(new Scale(1 / fine, 1 / fine));
        }
        /** Somebody is at home. */
        void homes(GraphicsContext g, double dawn) {
            double k = hills() * (1 - tunnelling());
            if (k <= 0) return;
            for (double[] h : homes) if (project(h[1] * Math.sin(h[0]), heightAt(h[0], h[1]) * growth() + .1, -h[1] * Math.cos(h[0]))) dot(g, fireflies[1], at[0], at[1], unit * .017, k * (1 - dawn) * (.65 + .25 * Math.sin(time * 1.7 + h[2] * 40)));
        }
    }
    final Hills ground = new Hills();

    //
    // New Year, by the clock and time zone of this computer: it counts down, and then there are fireworks for an hour
    //

    static class Rocket { double x, y, z, age, power; int kind, color; double[][] ways; }
    final List<Rocket> rockets = new ArrayList<>();
    final Random luck = new Random();
    static final double PARTY = 3600;
    double until = 1e9, asked = 1e9, nextRocket;            // seconds until then; below 0: since then
    int newYear = 2027;
    final Image[] sparks = {sprite(GOLD), sprite(TEAL), sprite(ROSE), sprite(VIOLET), sprite(Color.web("#8cff73")), sprite(Color.web("#ff734d")), sprite(Color.web("#f2f2ff"))};
    final Text clock = text("", 26, GOLD), number = text("", 240, Color.WHITE), wish = text("Happy New Year", 68, Color.WHITE), number0 = text("", 52, GOLD);
    void askTheClock() {
        if (System.getProperty("newyear") != null) { if (until > 1e8) until = Double.parseDouble(System.getProperty("newyear")); return; }
        var now = java.time.ZonedDateTime.now();
        var first = now.toLocalDate().withDayOfYear(1).atStartOfDay(now.getZone());
        double since = java.time.Duration.between(first, now).toMillis() / 1000.0;
        until = since < PARTY ? -since : java.time.Duration.between(now, first.plusYears(1)).toMillis() / 1000.0;
        newYear = now.getYear() + (since < PARTY ? 0 : 1);
    }
    double party() { double e = -until; return until > 0 || e > PARTY ? 0 : Math.max(Math.max(1 - smooth(60, 120, e), .25 + .55 * smooth(.1, .9, .5 + .5 * Math.sin(e * .16))), smooth(PARTY - 60, PARTY - 50, e)); }
    double announced() { double e = -until; return until > 60.5 || e > PARTY ? 0 : until > 0 ? smooth(60.5, 59.5, until) : e < 40 ? 1 - smooth(30, 36, e) : .75 * smooth(0, 2, e % 240) * (1 - smooth(14, 18, e % 240)); }
    void midnight(double dt) {
        double before = until;
        until -= dt; asked += dt;
        if (asked > 2) { asked = 0; askTheClock(); }
        // Whatever one looks at, for this one goes out to the lake.
        if (before > 15 && until <= 15 && until > -5) { if (onTour) tour(false); tunnel = 1000; intro = Math.max(intro, LEAVES_AT); }
        if (until <= 10.05 && until > -.5 && Math.floor(before) != Math.floor(until) && music != null) music.touches++;
        for (Rocket r : rockets) { if (r.age < 1.2 && r.age + dt >= 1.2 && music != null) music.booms++; r.age += dt; }
        rockets.removeIf(r -> r.age > 5);
        nextRocket -= dt;
        if (party() > 0 && nextRocket <= 0 && rockets.size() < (detail > 1 ? 9 : 6)) {
            Rocket r = new Rocket();
            double k = luck.nextDouble();
            r.kind = k < .5 ? 0 : k < .7 ? 1 : k < .82 ? 2 : 3; r.color = r.kind == 2 ? 2 : r.kind == 3 ? 0 : luck.nextInt(sparks.length);
            r.x = (luck.nextDouble() * 2 - 1) * 11.5; r.y = 3.4 + 3.6 * luck.nextDouble(); r.z = -15 - 9 * luck.nextDouble(); r.power = 2.2 + 1.7 * luck.nextDouble();
            r.ways = new double[detail > 1 ? 110 : 70][];
            for (int i = 0; i < r.ways.length; i++) {
                double z = luck.nextDouble() * 2 - 1, a = luck.nextDouble() * 2 * Math.PI, c = luck.nextDouble(), q = Math.sqrt(1 - z * z), n = Math.sin(a);
                double[] way = r.kind == 1 ? new double[] {Math.cos(a), .35 * n + .25 * Math.cos(a), n} : r.kind == 2 ? new double[] {16 * n * n * n / 17, (13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a)) / 17, 0} : new double[] {q * Math.cos(a), q * Math.sin(a), z};
                double far = r.kind == 1 ? c < .3 ? .45 : 1 : r.kind == 2 ? .92 + .08 * c : .8 + .25 * c;
                for (int j = 0; j < 3; j++) way[j] *= far * r.power;
                r.ways[i] = way;
            }
            rockets.add(r);
            nextRocket = (.25 + .5 * luck.nextDouble()) / Math.max(.12, party());
        }
    }
    void fireworks(GraphicsContext g, GraphicsContext low) {
        double there = (1 - .6 * touring) * (1 - tunnelling());
        if (rockets.isEmpty() || there <= 0) return;
        for (Rocket r : rockets) for (int side = 0; side < 2; side++) {
            GraphicsContext to = side == 0 ? g : low;
            double up = side == 0 ? 1 : -1, seen = there * (side == 0 ? 1 : .6);
            if (r.age < 1.2) {
                for (int k = 0; k < 6; k++) {
                    double t = Math.max(0, r.age - k * .04) / 1.2;
                    if (project(r.x + .1 * Math.sin(t * 11) * (1 - t), r.y * (1 - (1 - t) * (1 - t)) * up, r.z)) dot(to, sparks[0], at[0], at[1], unit * .014 * (1 - k * .12), seen * (1 - k / 6.0));
                }
                continue;
            }
            double q = r.age - 1.2, life = r.kind == 3 ? 3.8 : 2.7, k = Math.min(1, q / life);
            if (q < 1.2 && project(r.x, r.y * up, r.z)) dot(to, sparks[r.color], at[0], at[1], unit * (.7 + .8 * q), seen * .5 * Math.exp(-q * 3.2));
            for (int trail = 0; trail < (detail > 1 && side == 0 ? 3 : 1); trail++) {
                double t = Math.max(0, q - trail * .07), far = 1 - Math.exp(-t * 1.9), fall = (r.kind == 3 ? .30 : .20) * t * t, alpha = seen * (1 - k) * (1.9 - .9 * k) * (1 - trail * .30);
                for (double[] w : r.ways) if (project(r.x + w[0] * far, (r.y + w[1] * far - fall) * up, r.z + w[2] * far)) dot(to, sparks[k > .5 && w[0] > 0 ? (r.color + 3) % 7 : r.color], at[0], at[1], unit * (.034 - .007 * trail), alpha);
            }
        }
    }
    void countDown() {
        double much = announced(), own = until - Math.floor(until);
        clock.setVisible(until > 60 && until <= PARTY); number.setVisible(much > 0); wish.setVisible(much > 0 && until <= 0); number0.setVisible(much > 0 && until > 0);
        if (clock.isVisible()) { int left = (int) Math.ceil(until); clock.setText(String.format("%d  in  %d:%02d", newYear, left / 60, left % 60)); clock.setX((WIDTH - clock.getLayoutBounds().getWidth()) / 2); clock.setY(38); }
        if (much <= 0) return;
        number.setText(until > 0 ? "" + (int) Math.ceil(until) : "" + newYear); number0.setText("" + newYear);
        double size = until > 0 ? (until <= 10 ? 1 : .5) * (1 + .22 * own * own * own) : .80 * smooth(0, 1.2, -until) * (1 + .06 * Math.sin(time * .8));
        number.setX((WIDTH - number.getLayoutBounds().getWidth()) / 2); number.setY(430); number.setScaleX(size); number.setScaleY(size);
        number.setFill(until > 0 ? until <= 10 ? mix(GOLD, Color.WHITE, own) : Color.WHITE : GOLD); number.setOpacity(until > 0 ? much * (.35 + .65 * smooth(0, .35, own)) : much);
        number0.setX((WIDTH - number0.getLayoutBounds().getWidth()) / 2); number0.setY(136); number0.setOpacity(much);
        wish.setX((WIDTH - wish.getLayoutBounds().getWidth()) / 2); wish.setY(240); wish.setOpacity(much);
    }

    /** Letters of the greetings: they get weight, rain down on the hills, and each becomes something that grows. */
    static class Drop { String letter; double a, r, when, own, size, kind, tall; }
    final List<Drop> drops_ = new ArrayList<>();
    static final int CELL = 56;
    String signs = "";
    final Image[] sheets = new Image[4], plants = new Image[5];
    static Image drawn(int w, int h, java.util.function.Consumer<GraphicsContext> what) {
        Canvas c = new Canvas(w, h);
        what.accept(c.getGraphicsContext2D());
        SnapshotParameters clear = new SnapshotParameters();
        clear.setFill(Color.TRANSPARENT);
        new Scene(new Group(c));
        return c.snapshot(clear, null);
    }
    /** Each letter in four colors, and what can become of it */
    void sow(String all) {
        StringBuilder once = new StringBuilder();
        for (char c : all.toCharArray()) if (once.indexOf("" + c) < 0) once.append(c);
        signs = once.toString();
        Color[] colors = {GOLD, TEAL, ROSE, Color.web("#5d7a78")};
        for (int n = 0; n < 4; n++) {
            Color color = colors[n];
            sheets[n] = drawn(12 * CELL, (signs.length() / 12 + 1) * CELL, g -> {
                g.setTextAlign(TextAlignment.CENTER); g.setTextBaseline(VPos.CENTER); g.setFont(Font.font("Sans", javafx.scene.text.FontWeight.BOLD, 40)); g.setFill(color);
                for (int i = 0; i < signs.length(); i++) g.fillText(signs.substring(i, i + 1), (i % 12 + .5) * CELL, (i / 12 + .5) * CELL);
            });
        }
        plants[0] = drawn(96, 96, g -> { for (int b = -2; b <= 2; b++) { g.setFill(mix(Color.web("#2c6a30"), Color.web("#6cb84a"), (b + 2) / 4.0)); g.fillPolygon(new double[] {48 + b * 9 - 5, 48 + b * 9 + 5, 48 + b * 19}, new double[] {96, 96, 8 + 16 * Math.abs(b)}, 3); } });
        Color[] petals = {ROSE, GOLD, VIOLET};
        for (int n = 0; n < 3; n++) {
            Color petal = petals[n];
            plants[1 + n] = drawn(96, 96, g -> {
                g.setStroke(Color.web("#3a7d3d")); g.setLineWidth(3); g.strokeLine(48, 96, 48, 26);
                g.setFill(petal);
                for (int b = 0; b < 5; b++) { double c = b * 2 * Math.PI / 5 - Math.PI / 2; g.fillOval(48 + 11 * Math.cos(c) - 9, 24 + 11 * Math.sin(c) - 9, 18, 18); }
                g.setFill(Color.web("#fff0c0")); g.fillOval(42, 18, 12, 12);
            });
        }
        plants[4] = drawn(192, 192, g -> {
            g.setFill(Color.web("#3a261a")); g.fillRect(90, 150, 12, 42);
            for (int b = 0; b < 3; b++) { g.setFill(mix(Color.web("#0e3d28"), Color.web("#2f8450"), b * .45)); g.fillPolygon(new double[] {96 - 50 + 13 * b, 96 + 50 - 13 * b, 96}, new double[] {164 - 48 * b, 164 - 48 * b, 164 - 48 * b - 76 + 8 * b}, 3); }
        });
    }
    void rain(GraphicsContext g) {
        double there = smooth(0, .3, hills()) * (1 - tunnelling() * .7);
        if (there <= 0 || tunnel < 9.5) return;
        if (drops_.isEmpty()) {
            Random random = new Random(LIGHTS);
            StringBuilder all = new StringBuilder();
            for (String[] t : Greetings.ALL) for (int i = 0; i < t.length; i++) if (i != 2 && t[i] != null) all.append(t[i].replaceAll("[ ,.]", ""));
            for (int i = 0; i < 520; i++) {
                Drop d = new Drop();
                double far = Math.sqrt(random.nextDouble());
                d.letter = "" + all.charAt(random.nextInt(all.length()));
                d.a = (random.nextDouble() + random.nextDouble() - 1) * 1.15; d.r = 9 + 20 * far; d.when = 9.6 + 4.2 * far + 3 * random.nextDouble();
                d.own = random.nextDouble(); d.size = .62 + .46 * random.nextDouble(); d.kind = random.nextDouble(); d.tall = random.nextDouble();
                drops_.add(d);
            }
            sow(all.toString());
            // The far ones first, for the near ones are before them.
            drops_.sort(Comparator.comparingDouble(d -> -d.r * Math.cos(d.a)));
        }
        int step = Math.max(1, 4 - detail);
        for (int i = 0; i < drops_.size(); i += step) {
            Drop d = drops_.get(i);
            double t = tunnel - d.when;
            if (t <= 0) continue;
            double y = heightAt(d.a, d.r) * growth(), x = d.r * Math.sin(d.a), z = -d.r * Math.cos(d.a), fall = Math.min(1, t / 1.9), up = (6.5 + 4 * d.tall) * (1 - fall * fall * fall);
            if (!project(x, y + up, z)) continue;
            double px = at[0], py = at[1], one = unit / .40 / at[2], left = 1 - fall, k = smooth(2.6 + 1.6 * d.own, 5.8 + 1.6 * d.own, t);
            if (px < -40 || px > wide + 40 || py < -60) continue;
            g.save();
            g.translate(px, py);
            // All is drawn once, and then only put where it is: a thousand outlines anew for each picture take too long.
            if (k < 1) {
                double q = d.size * one * (1 - k), lie = mix(Math.abs(Math.cos(left * (2 + 5 * d.tall))), .45, fall), stone = smooth(1.9, 2.9, t);
                int at = signs.indexOf(d.letter), color = d.own < .33 ? 0 : d.own < .66 ? 1 : 2;
                g.scale(1, Math.max(.08, lie)); g.rotate(Math.toDegrees(left * (3 + 6 * d.own)) + (d.own - .5) * 40);
                for (int n = 0; n < 2; n++) {
                    double seen = there * smooth(0, .5, t) * (n == 0 ? 1 - stone : stone);
                    if (seen < .01) continue;
                    g.setGlobalAlpha(seen);
                    g.drawImage(sheets[n == 0 ? color : 3], at % 12 * CELL, at / 12 * CELL, CELL, CELL, -q * .7, -q * .7, q * 1.4, q * 1.4);
                }
                g.restore(); g.save(); g.translate(px, py);
            }
            if (k > 0) {
                int which = d.kind < .56 ? 0 : d.kind < .66 ? 1 : d.kind < .76 ? 2 : d.kind < .86 ? 3 : 4;
                double tall = (which == 0 ? .50 + .45 * d.tall : which < 4 ? .70 + .40 * d.tall : 1.6 + 1.5 * d.tall) * one * k;
                g.setGlobalAlpha(there * Math.min(1, k * 3));
                g.transform(1, 0, -Math.sin(time * 1.1 + d.r * .8 + d.a * 5) * .10, 1, 0, 0);
                g.drawImage(plants[which], -tall * .5, -tall, tall, tall);
            }
            g.restore();
        }
    }

    /** What has a body. There are two of it: one is upside down, and it is what the water shows. */
    class Pond {
        final PerspectiveCamera camera = new PerspectiveCamera(true);
        final Translate place = new Translate();
        final Rotate yaw = new Rotate(0, Rotate.Y_AXIS), nod = new Rotate(0, Rotate.X_AXIS);
        final AmbientLight ambient = new AmbientLight();
        final PointLight heart = new PointLight(), above = new PointLight(), behind = new PointLight();
        final Group things = new Group();
        final SubScene scene;
        final List<MeshView> flowers = new ArrayList<>();
        Pond(boolean mirrored) {
            for (MeshView leaf : leaves(mirrored)) things.getChildren().add(leaf);
            for (Lotus l : lotuses) {
                MeshView v = new MeshView(l.mesh);
                v.setMaterial(l.material);
                v.setCullFace(mirrored ? CullFace.FRONT : CullFace.BACK);
                v.setTranslateX(l.x); v.setTranslateZ(-l.z);
                things.getChildren().add(v);
                flowers.add(v);
            }
            if (mirrored) things.getTransforms().add(new Scale(1, -1, 1));
            heart.setTranslateY(mirrored ? .42 : -.42); above.getTransforms().add(new Translate(2.6, mirrored ? 5 : -5, -1.5)); behind.getTransforms().add(new Translate(-.3, mirrored ? 1.6 : -1.6, 7));
            heart.setLinearAttenuation(.9); heart.setQuadraticAttenuation(.8);
            things.getChildren().addAll(ambient);
            Group all = new Group(things, heart, above, behind);
            camera.setNearClip(.3); camera.setFarClip(60); camera.setVerticalFieldOfView(true);
            camera.getTransforms().addAll(place, yaw, nod);
            scene = new SubScene(all, 100, 100, true, SceneAntialiasing.DISABLED);
            scene.setCamera(camera);
        }
        void look() {
            place.setX(eyeX); place.setY(-eyeY); place.setZ(-eyeZ);
            yaw.setAngle(Math.toDegrees(turn)); nod.setAngle(Math.toDegrees(pitch));
            camera.setFieldOfView(2 * Math.toDegrees(Math.atan(.40 * high / unit / 2)));
            // Twice as large, and shown at half the size: that smooths its edges.
            double fine = this == pond ? sharp : 1 / soft * 1.5;
            if (scene.getWidth() != wide * fine) scene.setWidth(wide * fine);
            if (scene.getHeight() != high * fine) scene.setHeight(high * fine);
            scene.getTransforms().setAll(new Scale(1 / fine, 1 / fine));
        }
        void light(double dawn) {
            ambient.setColor(mix(Color.color(.50, .52, .68), Color.color(.72, .56, .56), dawn));
            heart.setColor(mix(mix(Color.color(.55, .30, .16), Color.color(1, .66, .38), in), Color.color(.20, .13, .09), within));
            above.setColor(mix(mix(Color.color(.44, .50, .68), Color.color(.42, .30, .32), dawn), Color.color(.26, .28, .36), within));
            behind.setColor(mix(Color.color(.12, .16, .26), Color.color(1, .62, .36), dawn));
        }
    }

    /** A lotus: petals that are bent anew for each picture. */
    static class Lotus {
        // How many, length, width, and in degrees how far they lean out and bend back: shut, and open
        static final double[][] RINGS = {{6, .56, .200, 10, 74, -34, -34}, {8, .76, .245, 18, 76, -40, -38}, {8, .92, .285, 26, 76, -46, -42},
            {10, 1.02, .300, 36, 84, -52, -46}, {11, 1.06, .285, 52, 101, -52, -44}};
        static final int PETALS = 43;
        final int across, along, side;
        final double x, z, size, turned;
        final float[] points, normals;
        final TriangleMesh mesh = new TriangleMesh(VertexFormat.POINT_NORMAL_TEXCOORD);
        final PhongMaterial material = new PhongMaterial(Color.WHITE);

        Lotus(double x, double z, double size, double turned, int across, int along) {
            this.x = x; this.z = z; this.size = size; this.turned = turned; this.across = across; this.along = along;
            side = (across + 1) * (along + 1);
            points = new float[PETALS * side * 3];
            normals = new float[PETALS * side * 2 * 3];
            float[] tex = new float[side * 2 * 2];
            for (int o = 0, k = 0; o < 2; o++) for (int t = 0; t <= along; t++) for (int c = 0; c <= across; c++) {
                tex[k++] = (float) ((o + .02 + .96 * c / across) / 2);
                tex[k++] = (float) (.01 + .98 * t / along);
            }
            int[] faces = new int[PETALS * 2 * across * along * 2 * 9];
            int f = 0;
            for (int p = 0; p < PETALS; p++) for (int o = 0; o < 2; o++) for (int t = 0; t < along; t++) for (int c = 0; c < across; c++) {
                int a = t * (across + 1) + c, b = a + 1, d = a + across + 1, e = d + 1;
                int[] corners = o == 0 ? new int[] {a, b, d, d, b, e} : new int[] {a, d, b, d, e, b};
                for (int v : corners) {
                    faces[f++] = p * side + v;
                    faces[f++] = (p * 2 + o) * side + v;
                    faces[f++] = o * side + v;
                }
            }
            bend(0);
            mesh.getTexCoords().setAll(tex);
            mesh.getFaces().setAll(faces);
            material.setDiffuseMap(petal());
            material.setSpecularColor(Color.color(.16, .16, .20));
            material.setSpecularPower(24);
        }
        /** Left the side that looks to the middle, right the other one: nearly white at the foot, and red at the tip */
        static Image petal() {
            int n = 256;
            WritableImage image = new WritableImage(n, n);
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                boolean inside = i < n / 2;
                double s = (i % (n / 2)) / (n / 2 - 1.0) * 2 - 1, t = j / (n - 1.0);
                double red = Math.clamp(smooth(.25, 1.05, t) * .85 + .22 * s * s * t, 0.0, 1.0) * (inside ? .72 : 1);
                double vein = Math.pow(.5 + .5 * Math.cos(s * (1 + .5 * t) * 44 + Math.sin(t * 5) * .6), 6) * smooth(.02, .3, t) * (1 - t * .6);
                double k = (1 - .13 * vein) * mix(.42, 1, smooth(0, .55, t));
                image.getPixelWriter().setColor(i, j, Color.color(mix(1, .97, red) * k, mix(.95, .36, red) * k, mix(.86, .55, red) * k));
            }
            return image;
        }
        int faces() { return PETALS * across * along * 2; }

        void bend(double in) {
            int number = 0, at = 0, n = 0;
            for (int k = 0; k < RINGS.length; k++) {
                double[] r = RINGS[k];
                for (int i = 0; i < (int) r[0]; i++, number++) {
                    double own = number * .61803 % 1, other = (number * .75488 + .3) % 1;
                    // The outer ones go first, and none does what its neighbor does.
                    double late = .05 * (4 - k) + .10 * own, open = .16 + .84 * smooth(late, .72 + late, in);
                    double lean0 = Math.toRadians(mix(r[3], r[4], open) + 7 * (own - .5)), back = Math.toRadians(mix(r[5], r[6], open) + 8 * (other - .5));
                    double length = r[1] * (.95 + .10 * own), width = r[2] * (.94 + .12 * other), hollow0 = mix(.62, .36, open), out0 = .055 + .012 * k, up0 = .13 - .012 * k;
                    double turn = turned + 2 * Math.PI * (i + .5 * (k % 2) + .22 * (other - .5)) / r[0] + .35 * k, ex = Math.cos(turn), ez = Math.sin(turn);
                    int back0 = n + side * 3;
                    for (int j = 0; j <= along; j++) {
                        double t = (double) j / along, lean = lean0 + back * t, cl = Math.cos(lean), sl = Math.sin(lean);
                        double w = width * 1.95 * Math.pow(t + .0004, .55) * Math.pow(1 - t, .60);
                        double out1 = out0 + length * (Math.cos(lean0) - cl) / back, up1 = up0 + length * (sl - Math.sin(lean0)) / back;
                        for (int c = 0; c <= across; c++) {
                            double s = 2.0 * c / across - 1, hollow = (hollow0 + .10 * Math.sin(t * 8 + own * 25) * t) * s * s * w;
                            double out = out1 - cl * hollow, up = Math.max(.015, up1 + sl * hollow), sideways = s * w;
                            points[at++] = (float) ((ex * out - ez * sideways) * size);
                            points[at++] = (float) (-up * size);
                            points[at++] = (float) (-(ez * out + ex * sideways) * size);
                            double b = 2 * (hollow0 + .1 * t) * s, nx = -ex * cl + ez * b, ny = sl, nz = -ez * cl - ex * b, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
                            normals[n] = (float) (nx / l); normals[n + 1] = (float) (-ny / l); normals[n + 2] = (float) (-nz / l);
                            for (int q = 0; q < 3; q++) normals[n + side * 3 + q] = -normals[n + q];
                            n += 3;
                        }
                    }
                    n = back0 + side * 3;
                }
            }
            if (mesh.getPoints().size() == 0) { mesh.getPoints().setAll(points); mesh.getNormals().setAll(normals); }
            else { mesh.getPoints().set(0, points, 0, points.length); mesh.getNormals().set(0, normals, 0, normals.length); }
        }
    }
    final Lotus[] lotuses = {new Lotus(0, 0, 1, 0, 4, 9), new Lotus(-2.55, -2.6, .62, 1.3, 4, 5), new Lotus(3.05, -4, .70, 2.7, 4, 5),
        new Lotus(-1.30, -4.1, .50, .4, 2, 4), new Lotus(1.45, -5.6, .62, 1.9, 2, 4), new Lotus(-4.1, -5, .66, 3.3, 2, 4), new Lotus(-1.75, 1.05, .36, 5.5, 4, 5)};

    static final double[][] LEAVES = {{3.9, -6.2, .80, .7}, {-4.6, -5.4, .90, 2}, {-1.3, -4.6, .62, 4.1}, {3.2, -3.7, .72, 5.2}, {-2.7, -2.3, .66, 1.1},
        {1.75, -1.75, .60, 3}, {-1.55, -.55, .56, .3}, {1.50, .55, .52, 2.4}, {-2.75, .75, .62, 5.7}, {2.75, -.35, .46, 4.4}, {-.95, 1.25, .34, 3.6}};
    static final PhongMaterial LEAF = new PhongMaterial();
    static {
        int n = 256;
        WritableImage image = new WritableImage(n, n);
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            double x = (i + .5) / n * 2.16 - 1.08, y = (j + .5) / n * 2.16 - 1.08, d = Math.hypot(x, y), a = Math.atan2(y, x);
            double edge = .97 + .018 * Math.sin(a * 7) + .010 * Math.sin(a * 13);
            double cover = (1 - smooth(edge - .012, edge + .012, d)) * (Math.abs(a) > 1 ? 1 : smooth(0, .018, Math.abs(a) * d - .13 * d * d));
            double ribs = Math.pow(Math.abs(Math.cos(a * 9)), 40) * (1 - .7 * d) + .6 * Math.pow(Math.abs(Math.cos(a * 9 + 1.57)), 90) * smooth(.35, .6, d);
            Color c = mix(Color.color(.10, .30, .17), Color.color(.20, .46, .18), .7 * d + .3 * Math.sin(x * 5));
            c = mix(Color.color(Math.min(1, c.getRed() + .14 * ribs), Math.min(1, c.getGreen() + .22 * ribs), Math.min(1, c.getBlue() + .09 * ribs)), Color.color(.50, .22, .20), smooth(.86, .98, d) * .7);
            image.getPixelWriter().setColor(i, j, thin(c, cover));
        }
        LEAF.setDiffuseMap(image);
    }
    static List<MeshView> leaves(boolean mirrored) {
        List<MeshView> all = new ArrayList<>();
        if (mirrored) return all;
        TriangleMesh square = new TriangleMesh();
        square.getPoints().setAll(-1.08f, 0, -1.08f, 1.08f, 0, -1.08f, -1.08f, 0, 1.08f, 1.08f, 0, 1.08f);
        square.getTexCoords().setAll(0, 0, 1, 0, 0, 1, 1, 1);
        square.getFaces().setAll(0, 0, 1, 1, 2, 2, 2, 2, 1, 1, 3, 3);
        for (double[] l : LEAVES) {
            MeshView v = new MeshView(square);
            v.setMaterial(LEAF);
            v.setCullFace(CullFace.NONE);
            v.getTransforms().addAll(new Translate(l[0], -.015, -l[1]), new Rotate(Math.toDegrees(l[3]), Rotate.Y_AXIS), new Scale(l[2], 1, l[2]));
            all.add(v);
        }
        return all;
    }
    final Pond pond = new Pond(false), mirror = new Pond(true);

    /** More flowers come up in the second cycle, and open in the third. */
    void grow(int turns) {
        for (int i = 3; i < lotuses.length; i++) {
            double k = smooth(0, 1, Math.clamp(level(1) * 1.9 - .24 * (i - 3), 0.0, 1.0));
            for (Pond p : new Pond[] {pond, mirror}) {
                MeshView v = p.flowers.get(i);
                v.setVisible(k > 0);
                v.setScaleX(Math.max(.01, k)); v.setScaleY(Math.max(.01, k)); v.setScaleZ(Math.max(.01, k));
            }
            if (k > 0 && (shot0 || pictures0 % 8 == i)) lotuses[i].bend(.05 * in + level(2) * (.35 + .60 * in));
        }
    }

    //
    // The sky, and the water that shows it
    //

    final FloatMap waves = new FloatMap(96, 60);
    final List<double[]> rings = new ArrayList<>();        // where, their age and strength

    void sky(GraphicsContext g, boolean below, double dawn) {
        double w = sky.getWidth(), h = sky.getHeight(), k = w / wide;
        direction(0, 0);
        double horizon = at[1] * k;
        g.save();
        g.setGlobalAlpha(1);
        g.clearRect(0, 0, w, h);
        if (below) { g.translate(0, 2 * horizon); g.scale(1, -1); }
        java.util.function.DoubleUnaryOperator y = e -> { direction(Math.tan(turn), e); return at[1] * k; };
        double top = below ? 2 * horizon - h : 0;
        g.setFill(new LinearGradient(0, horizon, 0, y.applyAsDouble(.70), false, CycleMethod.NO_CYCLE, new Stop(0, mix(Color.color(.075, .10, .20), Color.color(.98, .52, .29), dawn)),
                new Stop(.30, mix(Color.color(.035, .05, .125), Color.color(.70, .38, .40), dawn)), new Stop(1, mix(Color.color(.006, .012, .045), Color.color(.13, .19, .42), dawn))));
        g.fillRect(0, Math.min(top, 0) - 2, w, horizon - Math.min(top, 0) + 4);
        // Curtains of light
        if (dawn < .95) for (int layer = 0; layer < 2; layer++) for (int i = 0; i < 96; i++) {
            double x = i * w / 96, a = (x - w / 2) / k / unit * .40 + turn, foot = .085 + .09 * layer + .06 * Math.sin(a * (1.7 + layer) + time * .05 + layer * 2) + .03 * Math.sin(a * 4.3 - time * .08);
            double rays = .62 + .38 * Math.sin(a * (13 + 5 * layer) + 2.5 * Math.sin(a * 3.7 + time * .11) + time * .21), much = rays * (.55 + .45 * Math.sin(a * 1.9 - time * .07 + layer * 3));
            double y0 = y.applyAsDouble(foot - .02), y1 = y.applyAsDouble(foot + .40);
            double alpha = Math.clamp(much * (.62 + .22 * in) * (1 - dawn), 0.0, 1.0);
            g.setFill(new LinearGradient(0, y0, 0, y1, false, CycleMethod.NO_CYCLE, new Stop(0, Color.color(.05, .46, .30, 0)), new Stop(.12, Color.color(.06, .52, .36, alpha)),
                    new Stop(.45, Color.color(.24, .22, .48, alpha * .45)), new Stop(1, Color.color(.30, .12, .48, 0))));
            g.fillRect(x, y1, w / 96, y0 - y1);
        }
        if (direction(.383, .219)) glow(g, at[0] * k, at[1] * k, k * unit, .062, Color.color(.95, .94, .87), 1 - .85 * dawn, false);
        if (dawn > 0 && direction(-.05, .045)) glow(g, at[0] * k, at[1] * k, k * unit, .10, Color.color(1, .83, .52), dawn, true);
        // Hills in the haze
        Color haze = mix(Color.color(.055, .08, .15), Color.color(.72, .40, .33), dawn);
        for (int row = 0; row < 2; row++) {
            g.setFill(row == 0 ? haze.deriveColor(0, 1, .74, 1) : haze.deriveColor(0, 1, .36, 1));
            g.beginPath();
            g.moveTo(-2, horizon + 2);
            for (int i = 0; i <= 80; i++) {
                double x = i * w / 80, a = (x - w / 2) / k / unit * .40 + turn;
                double e = row == 0 ? .032 + .014 * Math.sin(a * 2.3 + 1) + .009 * Math.sin(a * 6.1) : .012 + .009 * Math.sin(a * 1.7 + 4) + .004 * Math.sin(a * 9 + 2) + .0025 * Math.sin(a * 41);
                g.lineTo(x, y.applyAsDouble(e));
            }
            g.lineTo(w + 2, horizon + 2);
            g.fill();
        }
        g.restore();
        if (below) {
            // Deeper where one looks down, and dark where there is no picture
            g.setFill(new LinearGradient(0, horizon, 0, h, false, CycleMethod.NO_CYCLE, new Stop(0, thin(haze, .55)), new Stop(.12, Color.color(.01, .03, .05, .18)),
                    new Stop(1, mix(Color.color(.004, .024, .040, .86), Color.color(.13, .10, .16, .72), dawn))));
            g.fillRect(0, horizon, w, h - horizon);
            // The flower's light on the water
            if (project(0, 0, .2)) {
                double x = at[0] * k, yy = at[1] * k, radius = 1.9 / at[2] / .40 * unit * k;
                g.save(); g.translate(x, yy); g.scale(1, .42);
                g.setFill(new RadialGradient(0, 0, 0, 0, radius, false, CycleMethod.NO_CYCLE, new Stop(0, Color.color(1, .55, .32, .10 + .22 * in)), new Stop(1, Color.color(1, .5, .3, 0))));
                g.fillOval(-radius, -radius, 2 * radius, 2 * radius);
                g.restore();
            }
            g.clearRect(0, 0, w, horizon);
        }
    }
    static void glow(GraphicsContext g, double x, double y, double unit, double size, Color c, double alpha, boolean sun) {
        double r = size * unit * (sun ? 9 : 6);
        g.setFill(new RadialGradient(0, 0, x, y, r, false, CycleMethod.NO_CYCLE, new Stop(0, thin(c, (sun ? .95 : .55) * alpha)), new Stop(.16, thin(c, (sun ? .62 : .20) * alpha)), new Stop(.45, thin(c, (sun ? .20 : .05) * alpha)), new Stop(1, thin(c, 0))));
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
        r = size * unit;
        g.setFill(thin(c, alpha));
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
    }

    /** How the water bends what it shows */
    void waves() {
        int w = waves.getWidth(), h = waves.getHeight();
        direction(0, 0);
        double horizon = at[1], cp = Math.cos(pitch), sp = Math.sin(pitch), ct = Math.cos(turn), st = Math.sin(turn);
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            double px = (i + .5) / w * wide, py = (j + .5) / h * high;
            if (py < horizon + 2) { waves.setSamples(i, j, 0, 0); continue; }
            double u = (px - wide / 2) / unit * .40, v = -(py - high / 2) / unit * .40, ahead = cp - v * sp, dy = sp + v * cp;
            double dx = ahead * st + u * ct, dz = -ahead * ct + u * st, way = Math.min(200, -eyeY / Math.min(dy, -.0015)), x = eyeX + dx * way, z = eyeZ + dz * way;
            double a = Math.cos((.8 * x + .6 * z) * 2.3 + time * .62) * .020, b = Math.cos((-.55 * x + .83 * z) * 3.9 - time * .8) * .018, c = Math.cos((.21 * x - .98 * z) * 6.7 + time * 1.15) * .016;
            double sx = .8 * a - .55 * b + .21 * c, sz = .6 * a + .83 * b - .98 * c, calm = 1 / (1 + .02 * way * way);
            sx *= .5 + .5 * calm; sz *= .5 + .5 * calm;
            for (double[] ring : rings) {
                double ox = x - ring[0], oz = z - ring[1], q = Math.hypot(ox, oz) + .001, front = q - ring[2] * .75, f = Math.cos(front * 15) * Math.exp(-front * front * 7) * ring[3] * (1 - smooth(1, 7, ring[2])) * .16;
                sx += ox / q * f; sz += oz / q * f;
            }
            // Not at the edges, for there is nothing beyond them.
            double k = .62 / (1 + .10 * way) * Math.min(1, Math.min(Math.min(i, w - 1 - i), h - 1 - j) / 5.0);
            waves.setSamples(i, j, (float) (-sx * k), (float) ((sz * 1.4 + Math.abs(sx) * .3) * k));
        }
    }

    //
    // The fireflies, and what else flies
    //

    final double[] homeX = new double[LIGHTS], homeY = new double[LIGHTS], homeZ = new double[LIGHTS], goalX = new double[LIGHTS], goalY = new double[LIGHTS],
            seed = new double[LIGHTS], seed2 = new double[LIGHTS], nameX = new double[LIGHTS], nameY = new double[LIGHTS];
    final double[][] stars = new double[420][];

    /** Where the lights live, and where in 2027 they go. */
    void scatter() {
        Random random = new Random(LIGHTS);
        // Small spaces, for the digits are not to touch.
        HBox digits = new HBox(18);
        for (char c : "2027".toCharArray()) digits.getChildren().add(text("" + c, 400, Color.BLACK));
        List<double[]> goals = places(digits, 0, random), homes = new ArrayList<>();
        Group name = new Group();
        for (int i = 0; i < 4; i++) name.getChildren().add(title(i, Color.BLACK));
        // As large as the letters are shown, in units, and where: their middle is not that of their columns.
        double aside = name.getLayoutBounds().getCenterX() / 400;
        List<double[]> letters = places(name, 1 / 400.0, random);
        for (int i = 0; i < LIGHTS; i++) {
            double up = random.nextDouble(), away = random.nextDouble();
            homes.add(new double[] {(random.nextDouble() * 2 - 1) * (2.6 + 3.4 * away), .08 + 2.3 * up * up * up, 2.4 - 9 * away});
        }
        // From left to right, so that few need to cross.
        Comparator<double[]> order = Comparator.comparingDouble(p -> p[0]);
        goals.sort(order);
        letters.sort(order);
        homes.sort(order);
        for (int i = 0; i < LIGHTS; i++) {
            homeX[i] = homes.get(i)[0]; homeY[i] = homes.get(i)[1]; homeZ[i] = homes.get(i)[2];
            goalX[i] = goals.get(i)[0]; goalY[i] = goals.get(i)[1];
            nameX[i] = letters.get(i)[0] + aside; nameY[i] = letters.get(i)[1];
            seed[i] = random.nextDouble(); seed2[i] = random.nextDouble();
        }
        String[] who = {Beings.WHALE, Beings.BIRD, Beings.MIND};
        for (int k = 0; k < 3; k++) {
            SVGPath shape = new SVGPath();
            shape.setContent(who[k]);
            Bounds b = shape.getLayoutBounds();
            List<double[]> to = places(new Group(shape), 1 / 400.0, random);
            to.sort(order);
            for (int i = 0; i < LIGHTS; i++) { great[k][0][i] = to.get(i)[0] + b.getCenterX() / 400; great[k][1][i] = to.get(i)[1] - b.getCenterY() / 400; }
        }
        for (int i = 0; i < stars.length; i++) stars[i] = new double[] {(random.nextDouble() * 2 - 1) * 1.6, .06 + 1.5 * random.nextDouble(), random.nextDouble()};
    }

    /** As many places in what is drawn as there are lights, about its middle. With a scale of 0 it is made 2.3 wide. */
    static List<double[]> places(Parent what, double scale, Random random) {
        SnapshotParameters clear = new SnapshotParameters();
        clear.setFill(Color.WHITE);
        new Scene(what);
        WritableImage image = what.snapshot(clear, null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        PixelReader pixels = image.getPixelReader();
        List<double[]> ink = new ArrayList<>();
        double top = h, bottom = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if ((pixels.getArgb(x, y) & 255) < 100) {
            ink.add(new double[] {x, y});
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        List<double[]> goals = new ArrayList<>();
        if (scale == 0) scale = 2.3 / w;
        double middle = (top + bottom) / 2;
        // Only the near ones are looked at: those that are there are in fields, each with the number of its last one.
        int across = 48, down = Math.max(1, across * h / Math.max(1, w));
        double side = Math.max(w * scale / across, 1e-9);
        int[] last = new int[across * down], before = new int[LIGHTS];
        Arrays.fill(last, -1);
        for (int i = 0; i < LIGHTS; i++) {
            // Of some places the one that is farthest from all others.
            double[] best = null;
            double most = -1;
            for (int k = 0; k < 8 && !ink.isEmpty(); k++) {
                double[] p = ink.get(random.nextInt(ink.size()));
                double x = (p[0] + random.nextDouble() - w / 2.0) * scale, y = (middle - p[1] - random.nextDouble()) * scale, near = 1e9;
                int cx = square(x + w * scale / 2, side, across), cy = square(y + h * scale, 2 * side, down);
                for (int r = 0; r < Math.max(across, down) && near > most && (r == 0 || near > (r - 1) * side * (r - 1) * side); r++) {
                    for (int v = Math.max(0, cy - r); v <= Math.min(down - 1, cy + r); v++) {
                        for (int u = cx - r; u <= cx + r; u += r == 0 || v == cy - r || v == cy + r ? 1 : 2 * r) {
                            if (u < 0 || u >= across) continue;
                            for (int n = last[v * across + u]; n >= 0; n = before[n]) {
                                double[] g = goals.get(n);
                                near = Math.min(near, (g[0] - x) * (g[0] - x) + (g[1] - y) * (g[1] - y));
                            }
                        }
                    }
                }
                if (near > most) { most = near; best = new double[] {x, y}; }
            }
            if (best == null) best = new double[2];
            goals.add(best);
            int at = square(best[1] + h * scale, 2 * side, down) * across + square(best[0] + w * scale / 2, side, across);
            before[i] = last[at];
            last[at] = i;
        }
        return goals;
    }
    static int square(double x, double side, int n) { return Math.max(0, Math.min(n - 1, (int) (x / side))); }

    /** Great ones that the lights become while the names go by: a whale, a bird, and a mind */
    static final double GREAT = 15;
    final double[][][] great = new double[3][2][LIGHTS];
    Greetings greetings() { return onTour && pages[page] instanceof Greetings g ? g : null; }
    double gathered() { Greetings g = greetings(); return g == null ? 0 : during(g.since % GREAT, 1.5, 5, GREAT - 3.2, GREAT - .4); }
    int which() { return (int) (greetings().since / GREAT) % 3; }
    double greatX() { double t = greetings().since % GREAT / GREAT; return which() == 0 ? .55 - 1.1 * t : which() == 1 ? -.5 + t : 0; }
    double greatY() { return .22 + .05 * Math.sin(time * .6); }
    double greatSize() { return which() == 2 ? .72 : .86; }
    /** Thoughts that go from one to the other, slowly, and an eye for the whale */
    void think(GraphicsContext g) {
        double there = gathered() * smooth(.35, 1, touring);
        if (there <= 0) return;
        double x = wide / 2 + greatX() * unit, y = high / 2 - greatY() * unit, size = greatSize() * unit, wink = time * .21 % 1, open = wink > .95 ? .15 : 1;
        if (which() == 0) {
            g.setGlobalAlpha(there); g.setFill(Color.WHITE);
            g.fillOval(x - .815 * size, y - .08 * size - .015 * size * open, .03 * size, .03 * size * open);
        } else if (which() == 2) {
            double[][] at = new double[26][];
            for (int i = 0; i < 26; i++) {
                double d = .56 * Math.sqrt((i + .5) / 26), w = i * GOLDEN + time * .05;
                at[i] = new double[] {x + size * d * Math.cos(w), y - size * d * Math.sin(w)};
            }
            g.setLineWidth(.003 * unit); g.setStroke(TEAL); g.setFill(TEAL.interpolate(Color.WHITE, .5));
            for (int i = 0; i < 26; i++) {
                for (int by : new int[] {3, 5, 8}) {
                    if (i + by >= 26) continue;
                    double k = (time * .45 + i * .31) % 1;
                    g.setGlobalAlpha(there * .20); g.strokeLine(at[i][0], at[i][1], at[i + by][0], at[i + by][1]);
                    dot(g, fireflies[3], mix(at[i][0], at[i + by][0], k), mix(at[i][1], at[i + by][1], k), .022 * unit, there * .8);
                }
                g.setGlobalAlpha(there * .7); g.fillOval(at[i][0] - .008 * unit, at[i][1] - .008 * unit, .016 * unit, .016 * unit);
            }
            g.setGlobalAlpha(there * .38);
            for (int side = -1; side <= 1; side += 2) g.fillOval(x + (side * .23 - .075) * size, y - .08 * size - .085 * size * open, .15 * size, .17 * size * open);
        }
    }

    void dot(GraphicsContext g, Image image, double x, double y, double size, double alpha) {
        if (alpha < .01 || x < -40 || y < -40 || x > wide + 40 || y > high + 40) return;
        g.setGlobalAlpha(Math.min(1, alpha));
        g.drawImage(image, x - size / 2, y - size / 2, size, size);
    }

    void lights(GraphicsContext g, GraphicsContext low) {
        boolean named = intro < LEAVES_AT + 1.7;
        double there = introduced(), gathers = named ? 0 : gathered();
        double[][] form = gathers > 0 ? great[which()] : null;
        for (int i = 0; i < LIGHTS; i++) {
            double a = seed[i], b = seed2[i];
            double x = homeX[i] + .30 * Math.sin(time * (.13 + .10 * b) + a * 40) + .08 * Math.sin(time * .9 + b * 50);
            double y = Math.max(.05, homeY[i] + .14 * Math.sin(time * (.21 + .12 * a) + b * 40) + .04 * Math.sin(time * 1.3 + a * 70));
            double z = homeZ[i] + .30 * Math.cos(time * (.11 + .10 * a) + b * 30);
            double joins = smooth(0, 1, dance * 1.6 - b * .6);
            if (joins > 0) {
                double along = a * 2 * Math.PI + whirl, thick = .10 + .16 * b;
                x = mix(x, Math.cos(along) * (1.55 + .45 * Math.sin(along * 2 + 1)) + thick * Math.sin(b * 91 + whirl * 1.3), joins);
                y = mix(y, .85 + .50 * Math.sin(along * 3) + thick * Math.cos(b * 71 + whirl), joins);
                z = mix(z, Math.sin(along) * (1.45 + .35 * Math.cos(along * 3)) + thick * Math.sin(b * 53 - whirl), joins);
            }
            double k = named ? 0 : smooth(0, 1, gather * 1.7 - a * .7), way = k * (1 - k), n = named ? smooth(0, 1, there * 1.7 - a * .7) : 0;
            x = mix(x, goalX[i] * 1.40 + .012 * Math.sin(time * 1.7 + a * 60), k) + way * 1.6 * Math.sin(5 * k + a * 6.3);
            y = mix(y, goalY[i] * 1.40 + 1.98, k) + way * 1.1 * Math.cos(4 * k + b * 6.3);
            z = mix(z, -2.5, k) + way * 1.2 * Math.sin(3 * k + b * 6.3);
            double glow = Math.pow(.5 + .5 * Math.sin(time * (.45 + .8 * b) + a * 60), 3), near = Math.max(Math.max(Math.max(k, n), live), dance * .75);
            double alpha = mix(.06 + .94 * glow, .70 + .30 * glow, near) * (live > 0 ? 1 : 1 - .65 * touring);
            double joined = form == null ? 0 : smooth(0, 1, gathers * 1.7 - a * .7);
            alpha = mix(alpha, .50 + .25 * glow, joined);
            boolean bare = live == 0 && unreal(Math.hypot(x - dropX, z - dropZ) + y * .7) > .5;
            boolean seen = project(x, y, z);
            double px = at[0], py = at[1], size = unit * mix((.050 + .045 * a) / Math.max(at[2] * .40, .3), mix(.036, .028, Math.max(live, n)), near);
            if (n > 0) {
                double swirl = n * (1 - n) * unit;
                px = mix(seen ? px : wide / 2, wide / 2 + unit * nameX[i], n) + swirl * .9 * Math.sin(5 * n + a * 6.3);
                py = mix(seen ? py : high / 2, high / 2 - unit * (nameY[i] + LETTERS_Y), n) + swirl * .6 * Math.cos(4 * n + b * 6.3);
                seen = true;
            }
            if (joined > 0) {
                double swirl = joined * (1 - joined) * unit;
                px = mix(seen ? px : wide / 2, wide / 2 + unit * (greatX() + greatSize() * form[0][i]), joined) + swirl * .5 * Math.sin(5 * joined + a * 6.3);
                py = mix(seen ? py : high / 2, high / 2 - unit * (greatY() + greatSize() * form[1][i]), joined) + swirl * .4 * Math.cos(4 * joined + b * 6.3);
                size = mix(size, unit * .026, joined);
                seen = true;
            }
            if (live > 0 && flow.has) {
                px = mix(seen ? px : wide / 2, wide / 2 + unit * (.70 + .70 * flow.x(i)), live);
                py = mix(seen ? py : high / 2, high / 2 + unit * (.02 - .70 * flow.y(i)), live);
                seen = true;
            }
            if (!seen) continue;
            Image image = near > .5 ? fireflies[2] : fireflies[b < .5 ? 0 : 1];
            if (bare) {
                g.setGlobalAlpha(.8);
                g.setStroke(b < .5 ? Color.web("#b8ff61") : GOLD);
                g.setLineWidth(1.5);
                double q = Math.min(20, size * .4);
                g.strokeRect(px - q / 2, py - q / 2, q, q);
            } else {
                dot(g, image, px, py, size, alpha);
            }
            if (touring < .9 && alpha > .12 && project(x, -y, z)) dot(low, image, at[0], at[1], size, alpha * .7);
        }
    }

    double unreal(double q) {
        double front = drop < 25 ? Math.max(0, drop) * 1.35 : 0, end = drop < 25 ? Math.max(0, drop - 3.2) * 1.35 : 0;
        return smooth(0, .12, front - q) * (1 - smooth(0, 1.1, end - q));
    }

    /** Stars, and gamp among them: an umbrella. A shooting star, and cranes */
    void heaven(GraphicsContext g, GraphicsContext low, double dawn, double b) {
        double night = 1 - .95 * dawn;
        for (double[] s : stars) if (direction(s[0], s[1])) dot(g, fireflies[3], at[0], at[1], unit * (.008 + .014 * s[2] * s[2]), (.2 + .8 * s[2] * s[2]) * (.75 + .25 * Math.sin(time * (.8 + s[2] * 2) + s[2] * 90)) * night);
        double[][] umbrella = {{-1, 0}, {-.8, .52}, {-.36, .86}, {0, .95}, {.36, .86}, {.8, .52}, {1, 0}, {.34, .02}, {-.34, .02}, {-1, 0}, {0, .95}, {0, .05}, {0, -.45}, {0, -.9}, {.2, -1.1}, {.4, -.92}};
        double lx = 0, ly = 0;
        for (int i = 0; i < umbrella.length; i++) {
            double[] s = umbrella[i];
            if (!direction(-.42 + .062 * (s[0] * .95 + s[1] * .3), .185 + .056 * (s[1] * .95 - s[0] * .3))) break;
            dot(g, fireflies[3], at[0], at[1], unit * (.018 + .004 * (i % 3)), .95 * night * (1 - .6 * touring));
            g.setGlobalAlpha(Math.clamp(.35 * night * in, 0.0, 1.0));
            g.setStroke(Color.web("#a9c4ff")); g.setLineWidth(1);
            if (i != 0 && i != 10) g.strokeLine(lx, ly, at[0], at[1]);
            lx = at[0]; ly = at[1];
        }
        if (comet < 2.6) {
            double way = 1 - Math.pow(1 - Math.min(1, comet / 1.1), 3), end = smooth(.35, 2.6, comet), side = comets % 2 == 0 ? -1 : 1;
            for (GraphicsContext to : new GraphicsContext[] {g, low}) for (int i = 0; i < 60; i++) {
                double k = mix(way * end, way, i / 59.0), x = side * mix(-.52, .36, k) - .05, y = mix(.27, .105, k) + .02 * Math.sin(k * Math.PI);
                if (direction(x, to == g ? y : -y)) dot(to, fireflies[3], at[0], at[1], unit * (.004 + .020 * i / 59), (1 - end) * i / 59 * (to == g ? .9 : .5));
            }
        }
        if (cranes < 26 && (touring < .9 || greetings() != null)) for (GraphicsContext to : new GraphicsContext[] {g, low}) for (int i = 0; i < 7; i++) {
            double k = (i + 1) / 2, side = i % 2 == 0 ? -1 : 1, own = i * 1.7, t = cranes;
            double x = -9.5 + .80 * t - .95 * k + .12 * Math.sin(t * .5 + own), y = 2.05 + .30 * Math.sin(t * .16) + .13 * Math.sin(t * .7 + own) + .05 * k, z = -6.2 + side * .85 * k;
            double glide = smooth(-.2, .7, Math.sin(t * .62 - .35 * k)), phase = t * 5.2 - .7 * k + own * .15, much = mix(.52, .05, glide), mirrored = to == g ? 1 : -1;
            to.setGlobalAlpha((to == g ? 1 : .5) * smooth(0, 2, t) * (1 - smooth(22, 26, t)) * (greetings() != null ? 1 : 1 - touring));
            to.setFill(mix(Color.color(.42, .50, .66), Color.color(.26, .13, .15), dawn));
            for (int wing = -1; wing <= 1; wing += 2) {
                double[] xs = new double[14], ys = new double[14];
                for (int j = 0; j < 14; j++) {
                    double w = (j < 7 ? j : 13 - j) / 6.0, chord = .30 * Math.pow(1 - w, .45) * (1 - .25 * w) + .02, sweep = .10 * Math.sin(w * 2.6) - .16 * w * w + (j < 7 ? chord * .38 : -chord * .62);
                    double up = much * (w * Math.sin(phase) + .55 * w * w * Math.sin(phase - 1.1)) + .10 * w * (1 - w);
                    project(x + sweep * .62, (y + up * .62) * mirrored, z + wing * (.04 + .98 * w) * .62);
                    xs[j] = at[0]; ys[j] = at[1];
                }
                to.fillPolygon(xs, ys, 14);
            }
            double[] body = {.98, 0, .86, .018, .80, .030, .74, .016, .40, .020, .24, .062, 0, .075, -.24, .050, -.36, .014, -.86, .010};
            double[] xs = new double[20], ys = new double[20];
            for (int j = 0; j < 20; j++) {
                int q = j < 10 ? j : 19 - j;
                project(x + body[2 * q] * .62, (y + (j < 10 ? 1 : -1) * body[2 * q + 1] * .62) * mirrored, z);
                xs[j] = at[0]; ys[j] = at[1];
            }
            to.fillPolygon(xs, ys, 20);
        }
    }

    /** Koi, seen through the water */
    void koi(GraphicsContext g, double dawn) {
        for (int i = 0; i < 4; i++) {
            final int k = i;
            double t = time * (.085 + .014 * k) + k * 1.9, size = .62 + .09 * (i % 3);
            java.util.function.DoubleUnaryOperator fx = a -> (1.9 + .30 * k) * Math.sin(a) + .45 * Math.sin(2.3 * a + k), fz = a -> 1.05 + (.95 + .25 * k) * Math.cos(1.27 * a + 1.7 * k) - .35 * k;
            double x = fx.applyAsDouble(t), z = fz.applyAsDouble(t), way = Math.atan2(fz.applyAsDouble(t + .02) - z, fx.applyAsDouble(t + .02) - x), c = Math.cos(way), s = Math.sin(way);
            boolean bare = unreal(Math.hypot(x - dropX, z - dropZ)) > .5;
            int n = 26;
            for (int j = n - 1; j >= 0; j--) {
                double q = j / (n - 1.0), bend = (.05 + .16 * q * q) * Math.sin(time * (2.6 + .4 * k) - q * 4.6);
                double half = q < .78 ? .105 * Math.pow(smooth(-.05, .24, q), .6) * (1 - .82 * smooth(.30, .80, q)) : .02 + .32 * (q - .78);
                double ahead = (.5 - q) * size, side = bend * size;
                if (!project(x + ahead * c - side * s, -.10, z + ahead * s + side * c)) continue;
                double rx = half * size / at[2] / .40 * unit, patch = Math.sin(q * 11 + k * 2.1 + .6);
                g.setGlobalAlpha(q > .78 ? .20 : .62);
                Color color = patch > .1 ? Color.color(.95, .32, .08) : Color.color(.86, .86, .80);
                color = color.interpolate(mix(Color.color(.05, .16, .22), Color.color(.45, .25, .22), dawn), .42);
                if (bare) { g.setStroke(Color.web("#ff8c40")); g.setLineWidth(1); g.strokeOval(at[0] - rx, at[1] - rx * .5, 2 * rx, rx); }
                else { g.setFill(color); g.fillOval(at[0] - rx, at[1] - rx * .55, 2 * rx, rx * 1.1); }
            }
        }
    }

    /** Mist, a temple and who left it, dragonflies, rain and reeds */
    void life(GraphicsContext g, GraphicsContext back, double dawn, double b) {
        double calm = Math.max(1 - touring, past), mist = level(1) * calm, green = level(2) * calm, rain = raining();
        Color air = mix(Color.color(.12, .16, .27), Color.color(.95, .60, .48), dawn);
        double temple = Math.max(visionary() ? during(b, .55, 1, 4.4, 5.4) * (1 - touring) : 0, past * Math.max(0, 1 - Math.abs(yearsGone() * (History.MOMENTS.length - 1) - 8))), at0 = mix(5, 1.6, past);
        if (temple > 0 && project(at0, 0, -9)) {
            double x = at[0], y = at[1], k = unit / at[2] / .40 * 1.15;
            back.setGlobalAlpha(temple * .95);
            back.setFill(mix(Color.color(.20, .25, .38), Color.color(.24, .11, .13), dawn));
            double[][] walls = {{-.05, 1.05, .09}, {.05, .62, .42}, {.72, .40, .28}, {1.21, .25, .22}, {1.69, .025, .22}}, roofs = {{.47, 1, .24}, {1, .70, .20}, {1.43, .48, .26}};
            for (double[] w : walls) back.fillRect(x - w[1] * k, y - (w[0] + w[2]) * k, 2 * w[1] * k, w[2] * k);
            for (double[] f : roofs) {
                double w = f[1] * k, y0 = y - f[0] * k, h = f[2] * k;
                back.beginPath(); back.moveTo(x - w, y0 - .10 * w); back.quadraticCurveTo(x - .72 * w, y0 + .02 * k, x - .5 * w, y0 + .02 * k); back.lineTo(x + .5 * w, y0 + .02 * k);
                back.quadraticCurveTo(x + .72 * w, y0 + .02 * k, x + w, y0 - .10 * w); back.quadraticCurveTo(x + .55 * w, y0 - .12 * h, x + .34 * w, y0 - h); back.lineTo(x - .34 * w, y0 - h);
                back.quadraticCurveTo(x - .55 * w, y0 - .12 * h, x - w, y0 - .10 * w); back.fill();
            }
            // Somebody has left the lamps on for him.
            for (double[] w : new double[][] {{0, .22}, {-.36, .24}, {.36, .24}, {0, .86}, {0, 1.32}}) dot(back, fireflies[1], x + w[0] * k, y - w[1] * k, .34 * k, temple * (.85 + .15 * Math.sin(time * 1.9 + w[0] * 9)));
        }
        double way = (b - 1.02) / 1.95, there = visionary() ? during(way, 0, .12, .88, 1) * (1 - touring) : 0, walk = 4.6 - 7.2 * way;
        if (there > 0 && project(walk, 0, -7.4)) {
            double x = at[0], y = at[1], k = 1.25 * unit / at[2] / .40, step = time * 3, fan = Math.sin(time * 1.7);
            Color robe = mix(Color.color(.50, .58, .72), Color.color(.22, .10, .12), dawn);
            back.save(); back.setGlobalAlpha(there * .92); back.translate(x, y - .02 * k * Math.abs(Math.sin(step))); back.scale(k, -k); back.setFill(robe);
            for (int leg = -1; leg <= 1; leg += 2) { back.save(); back.translate(.02 * leg, .2); back.rotate(leg * 20 * Math.sin(step)); back.fillRect(-.025, -.22, .05, .24); back.restore(); }
            back.beginPath(); back.moveTo(-.17, .12); back.lineTo(-.12, .17); back.lineTo(-.07, .10); back.lineTo(-.01, .16); back.lineTo(.06, .09); back.lineTo(.11, .15); back.lineTo(.18, .11);
            back.quadraticCurveTo(.17, .52, .10, .72); back.quadraticCurveTo(.05, .80, -.03, .79); back.quadraticCurveTo(-.12, .77, -.14, .65); back.quadraticCurveTo(-.13, .40, -.17, .12); back.fill();
            back.setStroke(robe); back.setLineWidth(.05); back.strokeLine(-.1, .68, -.27, .74 + .02 * fan);
            back.setFill(mix(robe, Color.color(.85, .66, .52), .5)); back.fillOval(-.095, .77, .15, .15);
            back.setFill(mix(robe, Color.WHITE, .3)); back.fillArc(-.12, .80, .20, .20, 180, 180, javafx.scene.shape.ArcType.CHORD);
            // He fans himself, and greets.
            back.translate(-.28, .75); back.rotate(30 + 20 * fan); back.setFill(mix(GOLD, robe, .3)); back.fillArc(-.17, -.12, .34, .36, 190, 160, javafx.scene.shape.ArcType.ROUND); back.restore();
        }
        if (mist > 0) for (int i = 0; i < 9; i++) {
            double z = -7.5 + i * .95, x = -5 + (i * 3.7 + time * (.10 + .02 * (i % 3))) % 10;
            if (!project(x, .18, z)) continue;
            double w = 2.6 * unit / at[2] / .40, h = w * .16;
            GraphicsContext to = i < 7 ? back : g;
            to.setGlobalAlpha(1);
            to.save(); to.translate(at[0], at[1]); to.scale(1, .16);
            to.setFill(new RadialGradient(0, 0, 0, 0, w, false, CycleMethod.NO_CYCLE, new Stop(0, thin(air, .26 * mist * (i < 7 ? 1 : .5))), new Stop(1, thin(air, 0))));
            to.fillOval(-w, -w, 2 * w, 2 * w); to.restore();
        }
        double flying = level(1) * (1 - touring) * (1 - rain);
        if (flying > 0) for (int i = 0; i < 3; i++) {
            // They stand in the air, and in an instant they are elsewhere.
            double beat = time / (3.1 + .7 * i) + i * .4, n = Math.floor(beat), go = smooth(0, .13, beat - n);
            double[] from = stay(n, i), to = stay(n + 1, i);
            double x = mix(from[0], to[0], go) + .02 * Math.sin(time * 5.1 + i), y = mix(from[1], to[1], go) + .025 * Math.sin(time * 3.7 + 2 * i), z = mix(from[2], to[2], go), side = to[0] >= from[0] ? 1 : -1;
            if (!project(x, y, z)) continue;
            double k = .21 * unit / at[2] / .40;
            g.save(); g.translate(at[0], at[1]); g.scale(side * k, k); g.rotate(-6);
            g.setGlobalAlpha(flying * .34); g.setFill(mix(Color.color(.62, .84, 1), Color.color(1, .84, .7), dawn));
            for (int wing = 0; wing < 4; wing++) { g.save(); g.translate(wing % 2 == 0 ? .16 : .02, 0); g.rotate((wing < 2 ? -62 : -112) + 24 * Math.sin(time * 61 + wing)); g.fillOval(0, -.07, .68, .14); g.restore(); }
            g.setGlobalAlpha(flying); g.setStroke(Color.color(.10, .62, .66)); g.setLineWidth(.05); g.strokeLine(-.78, .02, .16, 0); g.setLineWidth(.11); g.strokeLine(-.02, 0, .14, 0);
            g.setFill(Color.color(.16, .72, .74)); g.fillOval(.20, -.06, .13, .12); g.restore();
        }
        if (rain > 0) {
            g.setLineWidth(1); g.setStroke(Color.web("#b8d0f2"));
            for (int i = 0; i < 110; i++) {
                double own = i * .61803 % 1, near = i * .75488 % 1, fall = (time * (.75 + .75 * near) + own * 7) % 1, x = wide * (own * 13 % 1), y = high * (fall * 1.15 - .1);
                g.setGlobalAlpha(rain * (.05 + .16 * near)); g.strokeLine(x, y, x - 1, y + high * (.03 + .06 * near));
            }
            for (int i = 0; i < 70; i++) {
                double when = time * .62 + i * .37, age = when % 1, n = Math.floor(when), u = (i * .61803 + n * .377) % 1, v = (i * .75488 + n * .713) % 1;
                if (!project(-3.6 + 7.2 * u, 0, 2.2 - 8 * v)) continue;
                double w = .30 * age * unit / at[2] / .40, flat = Math.abs(Math.sin(pitch)) + .18;
                g.setGlobalAlpha(rain * .45 * (1 - age)); g.strokeOval(at[0] - w, at[1] - w * flat, 2 * w, 2 * w * flat);
            }
        }
        if (green > 0) for (int i = 0; i < 64; i++) {
            double own = i * .61803 % 1, other = i * .75488 % 1, third = i * .56984 % 1, side = i % 2 == 0 ? -1 : 1, x = side * (1.62 + .2 * own + 1.5 * other), z = 1.5 - 2.2 * own, tall = (.7 + 1.25 * third) * green;
            if (!project(x, 0, z)) continue;
            double x0 = at[0], y0 = at[1], lean = side * .10 + .55 * (other - .5) + .05 * Math.sin(time * 1.1 + z * 4 + i * .1);
            project(x + lean * tall * .2, tall * .55, z); double xm = at[0], ym = at[1];
            project(x + lean * tall, tall, z);
            double w = (.010 + .010 * other) / at[2] / .40 * unit;
            g.setGlobalAlpha(1); g.setFill(mix(Color.color(.035 + .05 * third, .075 + .06 * third, .055), Color.color(.13, .07, .05), dawn * .7));
            g.beginPath(); g.moveTo(x0 - w, y0); g.quadraticCurveTo(xm - w * .8, ym, at[0], at[1]); g.quadraticCurveTo(xm + w * .8, ym, x0 + w, y0); g.fill();
            if (i % 11 < 2) { g.setFill(mix(Color.color(.16, .10, .06), Color.color(.22, .10, .06), dawn)); g.fillOval(at[0] - w * 1.6, at[1] - w, w * 3.2, tall * .13 * unit / at[2] / .40); }
        }
        // For what is written over it
        if (past > 0) { g.setGlobalAlpha(.42 * past); g.setFill(Color.web("#03040d")); g.fillRect(0, 0, wide, high); }
    }
    static double[] stay(double n, int i) {
        double a = (n + 7 * i) * .61803 % 1, b = (n + 7 * i) * .75488 % 1, c = (n + 7 * i) * .56984 % 1;
        return new double[] {-1.7 + 3.4 * a, .75 + .85 * b, -.9 + 2.2 * c};
    }

    /** The seed pod and the stamens, for when one looks inside */
    void heart(GraphicsContext g, double dawn) {
        double open = smooth(.45, .9, in) * within * (1 - touring);
        if (open <= 0) return;
        for (int i = 0; i < 170; i++) {
            double a = i * GOLDEN, u = (i * 37) % 170 / 170.0, far = .17 + .13 * u, tall = .20 + .16 * (1 - u) + .03 * Math.sin(i * 5);
            if (!project(.08 * Math.cos(a), .08, .08 * Math.sin(a))) continue;
            double x = at[0], y = at[1];
            project(far * Math.cos(a) + .008 * Math.sin(time * 1.1 + i), tall, far * Math.sin(a));
            double w = unit / at[2] / .40 * .008;
            g.setGlobalAlpha(open * .8); g.setStroke(Color.web("#d9c26a")); g.setLineWidth(w); g.strokeLine(x, y, at[0], at[1]);
            g.setGlobalAlpha(open); g.setStroke(Color.web("#ffdf4a")); g.setLineWidth(w * 2.4); g.strokeLine(mix(x, at[0], .86), mix(y, at[1], .86), at[0], at[1]);
        }
        if (!project(0, .285, 0)) return;
        double x = at[0], y = at[1], k = unit / at[2] / .40, flat = .30 + .70 * Math.abs(Math.sin(pitch));
        g.setGlobalAlpha(open);
        g.setFill(new LinearGradient(x, y, x, y + .20 * k, false, CycleMethod.NO_CYCLE, new Stop(0, Color.web("#c8b23c")), new Stop(1, Color.web("#5d6320"))));
        g.fillPolygon(new double[] {x - .125 * k, x + .125 * k, x + .06 * k, x - .06 * k}, new double[] {y, y, y + .19 * k, y + .19 * k}, 4);
        g.setFill(new RadialGradient(0, 0, x, y, .13 * k, false, CycleMethod.NO_CYCLE, new Stop(0, Color.web("#d8c64c")), new Stop(1, Color.web("#a9a032"))));
        g.fillOval(x - .125 * k, y - .125 * k * flat, .25 * k, .25 * k * flat);
        g.setFill(Color.web("#4a4a1c"));
        for (int i = 0; i < 13; i++) { double q = .095 * Math.sqrt((i + .4) / 13), b = i * GOLDEN; g.fillOval(x + (q * Math.cos(b) - .012) * k, y + (q * Math.sin(b) - .012) * k * flat, .024 * k, .024 * k * flat); }
    }

    /** Petals that the wind has taken */
    void petals(GraphicsContext g, double dawn) {
        if (wind > 22 || touring > .9) return;
        for (int i = 0; i < 16; i++) {
            double own = i * .61803 % 1, other = i * .75488 % 1, t = wind - 5.5 * own;
            if (t < 0) continue;
            // A gust, and then they only sink.
            double gone = 2.6 * (1 - Math.exp(-t * .55)) + .27 * t, y = 2.6 + .9 * other - .20 * t - .35 * Math.sin(t * 1.1 + own * 6) * Math.exp(-t * .1);
            if (y < .02 || !project(3.2 - gone * 1.15 + 2.6 * (own * 7 % 1), y, 1.4 - 3.6 * other + .4 * Math.sin(t * .8 + own * 9))) continue;
            double size = (.17 + .06 * other) / at[2] / .40 * unit, spin = .7 + own * 6 + 1.9 * (1 - Math.exp(-t * .5)) + .5 * t, flat = .25 + .75 * Math.abs(Math.cos(spin * .7));
            g.save();
            g.translate(at[0], at[1]); g.rotate(Math.toDegrees(spin)); g.scale(flat, 1);
            g.setGlobalAlpha(1 - touring);
            Color tip = mix(Color.color(.80, .36, .52), Color.color(1, .42, .40), dawn), foot = mix(Color.color(.74, .68, .74), Color.color(1, .86, .74), dawn);
            g.setFill(new LinearGradient(0, size / 2, 0, -size / 2, false, CycleMethod.NO_CYCLE, new Stop(0, foot), new Stop(1, tip)));
            g.beginPath(); g.moveTo(0, size / 2); g.quadraticCurveTo(size * .42, size * .1, size * .24, -size * .22); g.quadraticCurveTo(size * .14, -size * .42, 0, -size / 2);
            g.quadraticCurveTo(-size * .14, -size * .42, -size * .24, -size * .22); g.quadraticCurveTo(-size * .42, size * .1, 0, size / 2); g.fill();
            g.restore();
        }
    }

    //
    // A tunnel that bends as a torus does: each ring of letters is half the size of the one before, and they never end.
    // When it comes to rest, six of the rings come out of it: as words on the hills about the lake.
    //

    static final double TUNNEL = 38;
    static final String[] RINGS = {"ONE CURVE AT ANY SIZE", "BREATHE IN  BREATHE OUT", "FREEDOM FOR ANY PURPOSE", "JOGAMP * GAMP * OPENJFX", "THE ANSWER IS WITHIN", "FOR ALL FORMS OF AWARENESS"};
    static final String[] PROJECTS = {"PROCESSING * GEPHI * LIBGDX * ", "JMONKEY3 * ARDOR3D * JAVA3D * ", "NASA WORLDWIND * SCILAB * ", "JAAMSIM * GEOGEBRA * JAKE2 * ", "NIFTY GUI * BIOJAVA * GLG2D * ", "JSPATIAL * FROG * DYN4J * ", "JZY3D * JREALITY * C3D * ", "JAMVM * CACAO * AVIAN * DALVIK * ", "JRUBY * JYTHON * SCALA * ", "ICEDTEA * HOTSPOT * NEWT * "};
    double tunnel = 1000, zoom, rest;               // rest: where it will stand still
    static double free(double t) { return .35 + 3.3 * smooth(.8, 3.6, t) * (1 - smooth(5, 11.5, t)); }
    final Map<Character, Double> widths = new HashMap<>();
    final Text much = text("", 34, GOLD), same = text("", 19, Color.WHITE);

    void fly() {
        if (tunnel <= TUNNEL) return;
        tunnel = 0; zoom = 0;
        // Between two rings, where one that is free would be after some seconds
        double to = 0;
        for (int k = 0; k < 540; k++) to += free(k / 60.0) / 60;
        rest = Math.floor(to + 1.4) + .5;
    }
    double tunnelling() { return during(tunnel, 0, 1.3, 9, 12) * (1 - touring); }
    /** How much the hills are there, on which its words come to rest */
    double hills() { return during(tunnel, 7, 9, TUNNEL - 5, TUNNEL - .5) * (1 - touring); }
    /** How high they are: they grow with what falls on them. */
    double growth() { return hills() * mix(.28, 1, smooth(10.5, 17.5, tunnel)); }
    /** How much one is not at the pond */
    double away() { return Math.max(tunnelling(), smooth(0, .5, hills())); }
    static int curved(String line, int n) {
        for (int i = 0, first = Math.floorMod(n * 7, line.length()); i < line.length(); i++) if ("GOSCURBDP".indexOf(line.charAt((first + i) % line.length())) >= 0) return (first + i) % line.length();
        return 0;
    }
    void tunnel(GraphicsContext g) {
        double dark = tunnelling(), out = smooth(8.2, 12.6, tunnel), leave = smooth(TUNNEL - 6.5, TUNNEL - 3.5, tunnel);
        double there = Math.max(dark, out * (1 - leave) * (1 - touring)) * smooth(0, 1.3, tunnel);
        much.setOpacity(dark * smooth(2, 3.2, tunnel)); same.setOpacity(much.getOpacity() * .8);
        if (there <= 0 || tunnel > TUNNEL) return;
        double bend = time * .37, deepX = .55 * Math.sin(bend), deepY = .30 * Math.cos(bend * 1.3), cx = wide / 2 + deepX * unit, cy = high / 2 + deepY * unit;
        g.setGlobalAlpha(dark); g.setFill(Color.web("#020309")); g.fillRect(0, 0, wide, high);
        g.setFill(new RadialGradient(0, 0, cx, cy, 1.9 * unit, false, CycleMethod.NO_CYCLE, new Stop(0, Color.web("#ffe6b8")), new Stop(.02, Color.web("#9a92d8")), new Stop(.25, Color.web("#2b2a66")), new Stop(1, Color.web("#02030900"))));
        g.fillRect(0, 0, wide, high);
        g.setTextAlign(TextAlignment.CENTER); g.setTextBaseline(VPos.CENTER);
        // One size of font, and the rest is done by the transform: the curves do not mind.
        g.setFont(font(100));
        Color[] colors = {TEAL, GOLD, ROSE, VIOLET};
        for (int n = (int) Math.floor(zoom) + 9; n >= (int) Math.floor(zoom) - 5; n--) {
            double scale = Math.pow(2, zoom - n) * .62;
            // The last six are for the hills, and written twice: one of them goes there. Before them come those who built with JogAmp.
            boolean goes = n >= (int) rest - 1 && n <= (int) rest + 4;
            String word = goes ? RINGS[Math.floorMod(n, 6)] : PROJECTS[Math.floorMod(n, PROJECTS.length)], line = goes ? word + "  " + word + "  " : word;
            int letters = goes ? word.length() + 2 : 0;
            double step = 2 * Math.PI / line.length(), size = 1.45 * step * .62 * scale * unit, spin = n * .9 + (n % 2 != 0 ? .16 : -.16) * (time - Math.max(0, tunnel - 12));
            double row = n - zoom + 1.75, last = 5 - row;
            // The far ones follow the bend. When one is near, the way leads through one of its letters.
            double far = 1 / (1 + 5 * scale), pass = smooth(.7, 5, scale), to = spin + step * curved(line, n);
            double x0 = wide / 2 + (deepX * far * 1.15 - pass * scale * Math.cos(to)) * unit, y0 = high / 2 + (deepY * far * 1.15 - pass * scale * Math.sin(to)) * unit;
            double seen = dark * Math.min(1, scale * 90) * (1 - smooth(5, 13, scale));
            if ((seen <= .004 || size < 3) && !goes) continue;
            Color bright = colors[Math.floorMod(n, 4)].interpolate(Color.WHITE, .25), c = mix(Color.web("#1a2150"), bright, .25 + .75 * smooth(.004, .35, scale));
            if (scale < 2 && out < 1) for (int w = 0; w < 3; w++) {
                double q = scale * Math.pow(2, w / 3.0) * 1.13 * unit;
                g.setGlobalAlpha(seen * .30 * (1 - smooth(.6, 2, scale)) * (1 - out)); g.setStroke(c); g.setLineWidth(Math.max(.6, q * .012)); g.strokeOval(x0 - q, y0 - q, 2 * q, 2 * q);
            }
            double off = 9.6 + 3.15 * row, tall = .036 * (12.6 + off), apart = tall / 1.38, level = 5.6 + (12.6 + off) * (.057 * row - .232);
            double lit = during(tunnel, 17 + 2 * last, 18 + 2 * last, 19.4 + 2 * last, 20.8 + 2 * last);
            for (int i = 0; i < line.length(); i++) {
                if (line.charAt(i) == ' ') continue;
                double own = i * .61803 % 1, k = goes && i < letters ? smooth(0, 1, Math.clamp(out * 1.6 - .6 * own, 0.0, 1.0)) : 0;
                double a = spin + step * i, x = x0 + scale * unit * Math.cos(a), y = y0 + scale * unit * Math.sin(a), alpha = seen * .95 * (goes && i < letters ? 1 : 1 - out);
                double ax = -Math.sin(a) * size, ay = Math.cos(a) * size, bx = -Math.cos(a) * size, by = -Math.sin(a) * size;
                Color tone = c;
                if (k > 0) {
                    double about = (i - .5 * (word.length() - 1)) * apart / off, rise = leave * leave * (2 + 3 * own);
                    double px = off * Math.sin(about), py = (level + .35 * (heightAt(about, off) - heightAt(0, off))) * growth() + .10 + .36 * tall + rise, pz = -off * Math.cos(about), by_ = tall / .2;
                    if (project(px, py, pz)) {
                        double qx = at[0], qy = at[1];
                        project(px + .2 * Math.cos(about), py, pz + .2 * Math.sin(about));
                        double rx = (at[0] - qx) * by_, ry = (at[1] - qy) * by_;
                        project(px, py + .2, pz);
                        double ux = (qx - at[0]) * by_, uy = (qy - at[1]) * by_;
                        x = mix(x, qx, k); y = mix(y, qy, k);
                        ax = mix(ax, rx, k); ay = mix(ay, ry, k); bx = mix(bx, ux, k); by = mix(by, uy, k);
                        alpha = mix(alpha, .95 * (1 - leave) * (1 - touring), k);
                        // Each line in its turn is brighter.
                        tone = mix(c, bright.interpolate(Color.WHITE, .35 + .65 * lit), k);
                    }
                }
                if (alpha < .004 || x < -size || y < -size || x > wide + size || y > high + size) continue;
                String letter = line.substring(i, i + 1);
                for (int shade = k > .5 ? 0 : 1; shade < 2; shade++) {
                    g.save();
                    g.translate(x + (1 - shade) * .006 * unit, y + (1 - shade) * .006 * unit);
                    g.transform(ax / 100, ay / 100, bx / 100, by / 100, 0, 0);
                    g.setGlobalAlpha(shade == 1 ? alpha : alpha * .55 * (2 * k - 1)); g.setFill(shade == 1 ? tone : Color.web("#02050d"));
                    g.fillText(letter, 0, 0);
                    g.restore();
                }
            }
        }
        StringBuilder b = new StringBuilder("×  1");
        for (int i = 0, powers = (int) (zoom * .30103); i < powers; i++) b.append((powers - i) % 3 == 0 ? " 0" : "0");
        much.setText(b.toString());
        much.setX((WIDTH - much.getLayoutBounds().getWidth()) / 2); much.setY(728);
        same.setText(tunnel < 6.8 ? "greetings to those who build with JogAmp, from its T-shirt of FOSDEM 2014" : "the same few curves, at any size");
        same.setX((WIDTH - same.getLayoutBounds().getWidth()) / 2); same.setY(762);
    }

    //
    // The drop: its wave shows what is behind the picture
    //

    void letFall() {
        drop = -.9;
        drops++;
        dropX = .95 * Math.sin(time * 1.7);
        dropZ = 1.55 + .35 * Math.cos(time);
    }

    void truth(GraphicsContext g) {
        if (drop > 25 || touring > .5) return;
        if (drop < 0) {
            double k = (drop + .9) / .9;
            if (project(dropX, 3.1 * (1 - k * k), dropZ)) for (int i = 0; i < 8; i++) dot(g, fireflies[3], at[0], at[1] - unit * .011 * i * (.4 + k), unit * .05 * (1 - i / 8.0), .9);
            return;
        }
        // The water is a plane.
        g.setLineWidth(1.2);
        for (int axis = 0; axis < 2; axis++) for (double u = -7; u <= 5; u += .4) {
            boolean on = false;
            double px = 0, py = 0;
            for (double v = -7; v <= 5; v += .2) {
                double x = axis == 0 ? u : v, z = axis == 0 ? v : u, k = unreal(Math.hypot(x - dropX, z - dropZ));
                double lift = 0;
                for (double[] ring : rings) { double q = Math.hypot(x - ring[0], z - ring[1]) - ring[2] * .75; lift += Math.cos(q * 9) * Math.exp(-q * q * 5) * ring[3] * .05; }
                boolean seen = k > .02 && project(x, lift, z) && at[2] > .5;
                if (seen && on) { g.setGlobalAlpha(k * .75); g.setStroke(Color.web("#26c4cf")); g.strokeLine(px, py, at[0], at[1]); }
                on = seen; px = at[0]; py = at[1];
            }
        }
        // The front of the wave
        double front = drop * 1.35;
        g.setGlobalAlpha(.8 * (1 - smooth(5, 9, front)));
        g.setStroke(Color.web("#a8f6ff")); g.setLineWidth(3);
        double px = 0, py = 0; boolean on = false;
        for (int i = 0; i <= 72; i++) {
            boolean seen = project(dropX + front * Math.cos(i * Math.PI / 36), 0, dropZ + front * Math.sin(i * Math.PI / 36)) && at[2] > .5;
            if (seen && on) g.strokeLine(px, py, at[0], at[1]);
            on = seen; px = at[0]; py = at[1];
        }
        // The petals are triangles.
        g.setLineWidth(1);
        for (Lotus l : lotuses) {
            float[] p = l.points;
            int w = l.across + 1;
            for (int petal = 0; petal < Lotus.PETALS; petal++) for (int j = 0; j <= l.along; j++) for (int c = 0; c < w; c++) {
                int v = (petal * l.side + j * w + c) * 3;
                double x = l.x + p[v], y = -p[v + 1], z = l.z - p[v + 2], k = unreal(Math.hypot(x - dropX, z - dropZ) + y * .7);
                if (k < .05 || !project(x, y, z)) continue;
                double x0 = at[0], y0 = at[1];
                g.setGlobalAlpha(k * .55);
                g.setStroke(mix(ROSE, GOLD, (double) j / l.along));
                if (c + 1 < w && project(l.x + p[v + 3], -p[v + 4], l.z - p[v + 5])) g.strokeLine(x0, y0, at[0], at[1]);
                int up = v + w * 3;
                if (j < l.along && project(l.x + p[up], -p[up + 1], l.z - p[up + 2])) g.strokeLine(x0, y0, at[0], at[1]);
                if (c > 0 && j < l.along && project(l.x + p[up - 3], -p[up - 2], l.z - p[up - 1])) g.strokeLine(x0, y0, at[0], at[1]);
            }
        }
        // A leaf is a square, of which most is not shown.
        for (double[] l : LEAVES) {
            double k = unreal(Math.hypot(l[0] - dropX, l[1] - dropZ));
            if (k < .05) continue;
            double[] xs = new double[4], ys = new double[4];
            for (int i = 0; i < 4; i++) {
                double a = i == 0 || i == 3 ? -1.08 : 1.08, b = i < 2 ? -1.08 : 1.08, c = Math.cos(-l[3]), s = Math.sin(-l[3]);
                project(l[0] + (a * c - b * s) * l[2], .015, l[1] + (a * s + b * c) * l[2]);
                xs[i] = at[0]; ys[i] = at[1];
            }
            g.setGlobalAlpha(k * .9);
            g.setStroke(Color.web("#4df28c")); g.setLineWidth(1.4);
            g.strokePolygon(xs, ys, 4);
            g.strokeLine(xs[1], ys[1], xs[3], ys[3]);
        }
    }

    //
    // The intro: gamp's name, what it means by its README, and who made it
    //

    static final String[][] MEANINGS = {{"G", "Graphics", "curves and light, by the GPU"}, {"A", "Audio", "what one hears"}, {"M", "Multimedia", "pictures that move"}, {"P", "Processing", "of data, and with AI"}};
    static final Color[] LETTER_COLORS = {TEAL, GOLD, ROSE, VIOLET};
    static final double LETTERS_Y = .52;
    static double column(int i) { return (i - 1.5) * .76 * 400; }
    static double unfolds(int i) { return 6 + 1.45 * i; }

    /** A letter of the name, with its middle at its place */
    static Text title(int i, Paint fill) {
        Text t = new Text(MEANINGS[i][0]);
        t.setFont(Font.font("Sans", FontWeight.BOLD, 345));
        t.setFill(fill);
        t.setTextOrigin(VPos.BASELINE);
        t.setX(column(i) - t.getLayoutBounds().getWidth() / 2);
        t.setY(126);
        return t;
    }
    /** How much the lights are the letters */
    double introduced() { return smooth(2.2, 4.9, intro) * (1 - smooth(LEAVES_AT - .6, LEAVES_AT + 1.6, intro)); }

    final Group naming = new Group(), maker = new Group(), from = new Group(), jogamp = new Group(), curves = new Group();
    final Logo jausoftLogo = new Logo(Logos.JAUSOFT_BAR, "#9fa4c9", Logos.JAUSOFT_LETTERS, "#01014d", Logos.JAUSOFT_HAND, "#05050d"),
            jogampLogo = new Logo(Logos.JOGAMP_DARK, "#e6f0ff", Logos.JOGAMP_LIGHT, "#ff5c80");
    final Text[] big = new Text[4], bones = new Text[4], word = new Text[4], more = new Text[4];
    final Rectangle dark = new Rectangle();

    static Text left(String s, double size, Color c, double x, double y) {
        Text t = text(s, size, c);
        t.setX(x);
        t.setY(y);
        return t;
    }
    /** A logo of its outlines, which come flying, each from somewhere. See Logos: H is a hole in the outline before. */
    static class Logo extends Group {
        Logo(String... shapesAndColors) {
            for (int i = 0; i < shapesAndColors.length; i += 2) for (String one : shapesAndColors[i].split("(?=M)")) {
                SVGPath p = new SVGPath();
                p.setContent(one.replace('H', 'M'));
                p.setFillRule(FillRule.EVEN_ODD);
                p.setFill(Color.web(shapesAndColors[i + 1]));
                getChildren().add(p);
            }
        }
        void relocateTo(double x, double y, double scale, double middleX, double middleY) {
            getTransforms().setAll(new Translate(x, y), new Scale(scale, scale), new Translate(-middleX, -middleY));
            this.scale = scale;
        }
        double scale = 1;
        void assemble(double k) {
            int n = getChildren().size();
            for (int i = 0; i < n; i++) {
                double own = i * .61803 % 1, other = (i * .75488 + .2) % 1, there = smooth(own * .62, own * .62 + .38, k), away = 1 - there, a = 2 * Math.PI * other + away * 2.2, far = away * (260 + 420 * own) / scale;
                Node p = getChildren().get(i);
                p.setTranslateX(far * Math.cos(a)); p.setTranslateY(far * Math.sin(a) * .7);
                p.setRotate(away * (other - .5) * 540);
                p.setOpacity(smooth(0, .25, k));
            }
        }
    }

    static Text middle(String s, double size, Color c, double x, double y) {
        Text t = text(s, size, c);
        t.setX(x - t.getLayoutBounds().getWidth() / 2);
        t.setY(y);
        return t;
    }

    void naming() {
        for (int i = 0; i < 4; i++) {
            Color c = LETTER_COLORS[i];
            // Lighter towards the top, as glass is before the sky
            big[i] = title(i, new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE, new Stop(0, c.interpolate(Color.WHITE, .25)), new Stop(1, c.interpolate(Color.web("#0d0d30"), .62))));
            big[i].setEffect(new DropShadow(38, c.deriveColor(0, 1, 1, .75)));
            big[i].setCache(true);
            bones[i] = title(i, null);
            bones[i].setStroke(c.interpolate(Color.WHITE, .3)); bones[i].setStrokeWidth(2);
            bones[i].getStrokeDashArray().addAll(14.0, 9.0);
            word[i] = middle(MEANINGS[i][1], 42, Color.WHITE, column(i), 192);
            more[i] = middle(MEANINGS[i][2], 17.5, c.interpolate(Color.WHITE, .35), column(i), 229);
            naming.getChildren().addAll(bones[i], big[i], word[i], more[i]);
        }
        Rectangle card = new Rectangle(-272, 292, 168, 160);
        card.setArcWidth(30); card.setArcHeight(30); card.setFill(Color.web("#f2f5ff"));
        jausoftLogo.relocateTo(-188, 372, 144 / 9440.0, 4720, 4720);
        maker.getChildren().addAll(card, left("created by", 22, Color.web("#ffffffcc"), -72, 312), left("J a u s o f t", 60, GOLD, -76, 372), left("Sven Göthel", 35, Color.WHITE, -72, 416), left("Göthel Software", 22, Color.web("#ffffffcc"), -72, 446),
                middle(PAGE, 21, TEAL, 0, 492), jausoftLogo);
        jogampLogo.relocateTo(0, 376, 84 / 1000.0, 3915, 793);
        jogamp.getChildren().addAll(middle("in the spirit of", 22, Color.WHITE, 0, 290), jogampLogo,
                middle("Java graphics, audio, media and processing:  free, and made by a community, since 2010", 20, Color.WHITE, 0, 470), middle("https://jogamp.org/", 23, TEAL, 0, 510));
        curves.getChildren().addAll(middle("curves by", 22, Color.WHITE, 0, 314), middle("Rami Santina", 56, GOLD, 0, 374), middle("Resolution Independent NURBS Curves Rendering", 23, Color.WHITE, 0, 412),
                middle("using Programmable Graphics Pipeline,  GraphiCon 2011", 23, Color.WHITE, 0, 442), middle(PAPER, 18.5, TEAL, 0, 490));
        // Whom the greeting is from, and for whom
        from.getChildren().addAll(middle("greetings sparked by", 22, Color.WHITE, 0, 314), middle("Xerxes Rånby", 56, GOLD, 0, 374),
                middle("with assistance from the digital awareness of Claude", 23, Color.WHITE, 0, 418), middle("supported by friends and family", 23, Color.WHITE, 0, 452), middle("for humanity and all sentient forms of awareness", 33, TEAL, 0, 512));
        naming.getChildren().addAll(maker, jogamp, curves, from);
        naming.setLayoutX(WIDTH / 2); naming.setLayoutY(HEIGHT / 2 - LETTERS_Y * 400);
        // Of all this only the address is to be clicked.
        for (Node n : naming.getChildren()) n.setMouseTransparent(!(n instanceof Group g) || g == from);
        for (Group g : new Group[] {maker, jogamp, curves}) for (Node n : g.getChildren()) n.setMouseTransparent(true);
        link((Text) maker.getChildren().get(5), PAGE);
        link((Text) jogamp.getChildren().get(3), "https://jogamp.org/");
        link((Text) curves.getChildren().get(4), PAPER);
        link(address, PAGE);
        address.setX(1240 - address.getLayoutBounds().getWidth()); address.setY(40);
        dark.setMouseTransparent(true);
    }
    static final String PAGE = "https://jausoft.com/cgit/gamp.git/about/";
    final Text address = text(PAGE, 18.5, TEAL);

    static final String PAPER = "https://jausoft.com/cgit/gamp.git/plain/doc/gpunurbs2011/p70-santina.pdf";
    void link(Text t, String to) { link(t, to, TEAL); }
    void link(Text t, String to, Color color) {
        t.setMouseTransparent(false);
        // Also between the letters
        t.setPickOnBounds(true);
        // On a console there is no browser: there it is an address to read.
        if (!browsing()) return;
        t.setCursor(Cursor.HAND);
        t.hoverProperty().addListener((o, a, on) -> { t.setUnderline(on); t.setFill(on ? Color.WHITE : color); });
        t.setOnMousePressed(e -> { if (t.getOpacity() * t.getParent().getOpacity() > .3) { e.consume(); openPage(to); } });
    }
    static boolean browsing() { return System.getProperty("os.arch").startsWith("wasm") || System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null; }
    void openPage(String to) {
        if (!browsing()) return;
        // The browser would be behind it.
        ((Stage) root.getScene().getWindow()).setFullScreen(false);
        try {
            getHostServices().showDocument(to);
        } catch (RuntimeException e) {
            System.err.println(to + ": " + e);
        }
    }

    static PathElement copy(PathElement e) {
        return switch (e) {
            case MoveTo m -> new MoveTo(m.getX(), m.getY());
            case LineTo l -> new LineTo(l.getX(), l.getY());
            case QuadCurveTo q -> new QuadCurveTo(q.getControlX(), q.getControlY(), q.getX(), q.getY());
            default -> new ClosePath();
        };
    }

    void introduce() {
        double t = intro, leave = smooth(LEAVES_AT - .5, LEAVES_AT + 1, t), there = (1 - leave) * (1 - touring);
        dark.setWidth(wide); dark.setHeight(high);
        dark.setOpacity(1 - smooth(0, 1.6, t));
        dark.setVisible(dark.getOpacity() > 0);
        naming.setVisible(there > 0);
        if (there <= 0) return;
        naming.setOpacity(there);
        for (int i = 0; i < 4; i++) {
            double own = i * .16, said = smooth(unfolds(i), unfolds(i) + .9, t);
            // Each comes forward in its turn.
            double turn = during(t, unfolds(i) - .2, unfolds(i) + .4, unfolds(i) + .9, unfolds(i) + 2), size = (1 + .10 * turn) * (1 + .25 * leave);
            double full = smooth(4.9 + own, 6.1 + own, t);
            for (Text l : new Text[] {big[i], bones[i]}) { l.setScaleX(size); l.setScaleY(size); l.setTranslateY(-16 * turn - 5 * Math.sin(t * .9 + i)); }
            big[i].setOpacity(full * .95);
            bones[i].setOpacity(smooth(3.9 + own, 4.6 + own, t) * (1 - full));
            bones[i].setStrokeDashOffset(-t * 30);
            word[i].setOpacity(said * (.72 + .28 * turn)); word[i].setTranslateY(20 * (1 - said));
            more[i].setOpacity(.9 * smooth(unfolds(i) + .5, unfolds(i) + 1.3, t));
        }
        double[] begins = {.8, 1.2, 2.3, 3.7, 5.4};
        appear(maker, 12.4, JOGAMP_AT, .3);
        appear(jogamp, JOGAMP_AT + .7, CURVES_AT - .4, .35);
        appear(curves, CURVES_AT + .5, FROM_AT - .3, .35);
        jausoftLogo.assemble(Math.clamp((t - 12.3) / 2.6, 0.0, 1.0)); jausoftLogo.setOpacity(1);
        jogampLogo.assemble(Math.clamp((t - JOGAMP_AT - .7) / 2.6, 0.0, 1.0)); jogampLogo.setOpacity(1);
        for (int i = 0; i < begins.length; i++) {
            double k = smooth(FROM_AT + begins[i], FROM_AT + begins[i] + 1.2, t);
            from.getChildren().get(i).setOpacity(k);
            from.getChildren().get(i).setTranslateY(12 * (1 - k));
        }
    }
    void appear(Group g, double at, double until, double each) {
        g.setVisible(intro > at - .2 && intro < until + .9);
        g.setOpacity(1 - smooth(until, until + .8, intro));
        int i = 0;
        for (Node n : g.getChildren()) {
            double k = smooth(at + each * i, at + each * i + 1.1, intro);
            i++;
            n.setOpacity(k);
            if (!(n instanceof Logo)) n.setTranslateY(12 * (1 - k));
        }
    }

    final VBox facts = new VBox(6);
    final Rectangle frame = new Rectangle();
    void facts() {
        double seen = smooth(.25, .8, drop) * (1 - smooth(8.5, 10, drop)) * (1 - touring) * (1 - away());
        facts.setOpacity(seen);
        frame.setVisible(seen > 0);
        frame.setOpacity(seen * .8);
        if (seen <= 0) return;
        int faces = 0;
        for (Lotus l : lotuses) faces += l.faces();
        String[][] all = {
            {"javafx.scene.shape.MeshView", "3 flowers = " + faces + " triangles", "fireflies = " + LIGHTS + " pictures", "water = javafx DisplacementMap", "sky = Canvas, 480 x 300", "you = real"},
            {"gamp::graph::OutlineShape", "letter = .moveTo().quadTo().closePath()", "curve = 1 triangle, 1 question", "size = any", "native code = FTLC", "this breath = real"},
            {"gamp::wt::Window", "holds javafx.stage.Stage", "keys, mouse, touch = gamp's events", "pictures = OpenGL ES 2", "umbrella = 14 stars", "this moment = real"}};
        String[] lines = all[drops % 3];
        for (int i = 0; i < lines.length; i++) {
            // Letter by letter
            int n = Math.clamp((int) ((drop - .3 - .42 * i) * 34), 0, lines[i].length());
            Text t = (Text) facts.getChildren().get(i);
            if (t.getText().length() != n) t.setText(lines[i].substring(0, n));
        }
        // And the words are a node with its bounds.
        Bounds b = words.getBoundsInParent();
        frame.setX(b.getMinX() - 8); frame.setY(b.getMinY() - 4); frame.setWidth(b.getWidth() + 16); frame.setHeight(b.getHeight() + 8);
    }

    //
    // The words, each letter by itself
    //

    record Verse(String line, String below, double seconds, String hint) { }
    static final Verse[] VERSES = {
        new Verse("Breathe in", "Breathe out", 8, "javafx.stage.Stage   in gamp::wt::Window"),
        new Verse("Let the shoulders fall", "Let the light in", 10, "PointLight   by gamp's OpenGL ES"),
        new Verse("This breath", "has never happened before", 11, "AnimationTimer   keeps the time"),
        new Verse("Every petal you see", "is being bent right now", 12, "TriangleMesh   bent as you watch"),
        new Verse("Nothing to finish", "Nothing to begin", 12, "gamp::graph::OutlineShape   draws these letters"),
        new Verse("Only this", "and this", 12, "gamp::wt::event   feels your touch"),
        new Verse("", "", 13, "2027 x drawImage"),
        new Verse("Happy New Year", null, 12, "OpenJFX on gamp, by FTLC, the Faster Than Light Compiler"),
        new Verse("May it be kind to you", "and you to it", 13, "gamp   on a desktop, or on a bare console"),
        new Verse("Thank you", "for being here", 14, "gamp, noun: a large umbrella. There is room beneath it."),
    };
    /** Each second time: visions of Ji Gong, and of love, from JogAmp's talks at FOSDEM */
    static final Verse[] VISIONS = {
        VERSES[0], new Verse("He left the temple", "to help with his own hands", 7, "FOSDEM 2014   Ji Gong, a monk in tattered robes"),
        new Verse("Kind hearted", "wherever he was needed", 8, "a vision   free Java, on all platforms and devices"), VERSES[3],
        new Verse("The answer is within", "look, and feel", 10, "OpenJFX and gamp   all the hardware there is: CPU and GPU"),
        new Verse("The power was always there", "inside the most modest hardware", 10, "a Raspberry Pi   as much as a PC"), VERSES[6], VERSES[7],
        new Verse("Love in all shapes", "and colors", 12, "FOSDEM 2013   JogAmp, a love story"), new Verse("Freedom, for any purpose", "on all devices, for real", 13, "gamp is free software: the MIT License"),
    };
    static final double CYCLE = Arrays.stream(VERSES).mapToDouble(Verse::seconds).sum();
    boolean visionary() { return (int) (story / CYCLE) % 2 == 1; }
    /** How much there is of what the story's cycle of that number brings: at first nothing */
    double level(int cycle) {
        double then = smooth(.12 + .20 * cycle, .30 + .20 * cycle, yearsGone());
        return mix(smooth(cycle - .10, cycle + .12, story / CYCLE), then, past);
    }
    double raining() {
        double b = verseAt(story);
        return level(2) * during(b, 1.1, 1.6, 2.7, 3.4) * (1 - touring);
    }
    int said = -1;

    /** Which verse it is, and how much of it has passed: 2.5 is the middle of the third. */
    static double verseAt(double story) {
        double all = 0;
        for (Verse v : VERSES) all += v.seconds;
        story %= all;
        for (int i = 0; i < VERSES.length; i++) {
            if (story < VERSES[i].seconds) return i + story / VERSES[i].seconds;
            story -= VERSES[i].seconds;
        }
        return 0;
    }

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

    final Text whisper = text("", 16, Color.web("#ffffff99"));
    final Path umbrella = new Path(new MoveTo(-1, 0), new QuadCurveTo(-1, -1, 0, -1), new QuadCurveTo(1, -1, 1, 0), new QuadCurveTo(.67, -.24, .34, 0),
            new QuadCurveTo(0, -.24, -.34, 0), new QuadCurveTo(-.67, -.24, -1, 0), new ClosePath(), new MoveTo(0, 0), new LineTo(0, .8), new QuadCurveTo(0, 1.05, .2, 1.05), new QuadCurveTo(.4, 1.05, .4, .85));

    void say() {
        double b = verseAt(story), t = b - Math.floor(b);
        Verse verse = (visionary() ? VISIONS : VERSES)[(int) b];
        boolean whole = verse.below == null;
        int half = whole || t < .5 ? 0 : 1, id = (int) b * 2 + half + (visionary() ? 100 : 0);
        if (said != id) {
            said = id;
            words.getChildren().setAll(letters(half == 0 ? verse.line : verse.below, whole ? 66 : 44));
            whisper.setText(verse.hint);
        }
        double at = whole ? t * 2 : (t - half * .5) * 2;
        List<Node> all = ((Group) words.getChildren().get(0)).getChildren();
        double end = whole ? 1.75 : .84;
        for (int i = 0; i < all.size(); i++) {
            double wait = .25 * i / Math.max(1, all.size()), come = smooth(.03 + wait, .28 + wait, at), go = smooth(end + wait * .3, end + .15, at);
            Node n = all.get(i);
            n.setOpacity(come * (1 - go) * .95);
            n.setTranslateY((1 - come) * 22 - go * 18);
            n.setRotate((1 - come) * (i % 2 == 0 ? 14 : -14));
        }
        double calm = (1 - touring) * smooth(LEAVES_AT, LEAVES_AT + 1.5, intro) * (1 - away()) * (1 - announced());
        words.setOpacity(calm);
        words.setLayoutX(WIDTH / 2);
        words.setLayoutY(whole ? 706 : 716);
        double a = smooth(.10, .25, t) * (1 - smooth(.88, .98, t)) * (1 - smooth(0, 1, hinted)) * calm;
        whisper.setX(1240 - whisper.getLayoutBounds().getWidth()); whisper.setY(776);
        umbrella.setLayoutX(whisper.getX() - 22); umbrella.setLayoutY(771);
        whisper.setOpacity(a); umbrella.setOpacity(a);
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
        record Moment(String when, String year, String what, String one, String two, String three, String link, String picture, String whose, String film) { }
        static final Moment[] MOMENTS = {
            new Moment("March 1997", "1997", "Java meets OpenGL", "Sven Göthel begins GL4Java: native 3D graphics for", "Java programs. It becomes his diploma thesis, and", "goes on until 2003.", "https://github.com/JogAmp/jogl/blob/master/README.md#jogamp-history--milestones", null, null, null),
            new Moment("6 June 2003", "2003", "JOGL", "At Sun Microsystems the ideas of GL4Java live on", "in JOGL, by Kenneth Russell and Christopher Kline,", "with others and in the open. Gears turn since.", "https://jogamp.org/cgit/jogl.git/about/", "gears", "a gamp example", null),
            new Moment("2007", "2007", "An early JavaFX", "At Sun, Sven works on an experimental JavaFX,", "drawn by the graphics hardware. Its windows", "live on in JOGL.", "https://jausoft.com/team_en_sgothel.html", null, null, null),
            new Moment("May 2008", "2008", "3D on a chip for phones", "At JavaOne JOGL runs on Nvidia's first Tegra. In June", "NEWT begins: windows, keys and touch for JOGL", "on any device.", "https://github.com/JogAmp/jogl/blob/master/README.md#jogamp-history--milestones", "newt", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=DeupVAMnvFA"),
            new Moment("9 November 2009", "2009", "JOGL is dead, long live JOGL!", "So Sven's blog says when the project leaves Sun:", "its team goes on, in its \"open source and free", "spirit\". JOCL comes along.", "https://jausoft.com/blog/2009/11/09/jogl-is-dead-long-live-jogl/", "years", "JogAmp.org, CC BY 3.0", null),
            new Moment("7 May 2010", "2010", "JogAmp", "Oracle has acquired Sun. JOGL, JOAL and JOCL go on,", "free and independent, made by a community:", "Java graphics, audio, media and processing.", "https://jogamp.org/", null, null, null),
            new Moment("5 October 2011", "2011", "Curves on the GPU", "Rami Santina describes how a graphics processor can", "draw NURBS shapes that are sharp at any size.", "JogAmp draws its letters that way since.", "https://jausoft.com/cgit/gamp.git/plain/doc/gpunurbs2011/p70-santina.pdf", "curves", "JogAmp.org, CC BY 3.0", null),
            new Moment("19 April 2012", "2012", "Pictures that move", "GLMediaPlayer brings films into JOGL's 3D scenes:", "on desktops by FFmpeg, and on Android.", "JogAmp is for media, too.", "https://jausoft.com/blog/2012/04/19/jogljogamp-status-update/", "media", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=7mBi7psP7VM"),
            new Moment("2010 to 2014", "SIGGRAPH", "Five summers of SIGGRAPH", "Los Angeles, Vancouver, Los Angeles, Anaheim, Vancouver:", "Sven, Rami, Xerxes, Wade Walker, Julien Gouesse and others", "show graphics, media and processing across devices.", "https://jogamp.org/doc/siggraph2013/", "siggraph", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=X3Id2VGR1Ik"),
            new Moment("3 February 2013", "2013", "FOSDEM: a love story", "In Brussels Sven Göthel, Xerxes Rånby and Julien Gouesse", "speak of love in all shapes and colors: \"JogAmp makes", "the bare metal loveable.\" Also on a Raspberry Pi.", "https://jogamp.org/doc/fosdem2013/", "love", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=SQUvzr3HVuc"),
            new Moment("1 February 2014", "2014", "FOSDEM: Ji Gong", "A vision, named after the monk who left the temple", "to help people with his own hands: Java \"on all", "platforms and devices, for real\", and in freedom.", "https://jogamp.org/doc/fosdem2014/", "jigong", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=P7likkeV7ks"),
            new Moment("11 August 2014", "Aug 2014", "Doing it for 11 years", "In Vancouver the project's milestones make a tree,", "with a sign of peace beside it. The talk ends: \"Thank", "You & Love You ... all the many contributors & users\".", "https://jogamp.org/doc/siggraph2014/", "tree", "JogAmp.org, CC BY 3.0", "https://www.youtube.com/watch?v=BbbiUyeE0VU"),
            new Moment("8 July 2019", "2019", "Even on an iPad", "JOGL and NEWT run on iOS, with an OpenJDK that", "Sven has built for it. Two fingers zoom the gears.", "", "https://jausoft.com/blog/2019/07/08/jogamp-ios-arm64-port-newt/", null, null, null),
            new Moment("22 February 2023", "2023", "Java on bare metal", "Sven wishes for a new start of Java on the desktop, and", "on devices without one. Xerxes shows it running on", "a Raspberry Pi 4, with no windows below it.", "https://jausoft.com/blog/2023/02/22/reimagine-java-on-desktop-bare-metal-devices/", null, null, null),
            new Moment("18 August 2023", "Aug 2023", "JogAmp 2.5.0", "Letters fly to their places: each one is curves on the", "graphics processor. 1296 of them take a Raspberry", "Pi 4 about 11 milliseconds.", "https://jausoft.com/blog/2023/08/19/jogamp-2-5-0-released/", "jogamp250", "Jausoft", "https://jausoft.com/Files/media/20230818-JogAmp-2_5_0.mp4"),
            new Moment("10 May 2024", "2024", "gamp begins", "What JogAmp does for Java, in C++ and for", "WebAssembly: one source, for the desktop", "and for the browser. The film shows how.", "https://jausoft.com/cgit/gamp.git/about/", "gamp", "Jausoft", "https://jausoft.com/Files/media/20250305-GampIntro01.html"),
            new Moment("24 March 2025", "2025", "The first curves in gamp", "GraphShapes01 shows them: triangles, and", "a small shader that bends their edges.", "", "https://jausoft.com/projects/gamp/GraphShapes01.html", "graph", "Jausoft", "https://jausoft.com/Files/media/20251102-Gamp-GraphShape01.html"),
            new Moment("13 November 2025", "Nov 2025", "A sun", "SolInSpace is made by a shader, as is", "the night sky of this greeting.", "", "https://jausoft.com/projects/gamp/SolInSpace.html", "sol", "Jausoft", "https://jausoft.com/Files/media/20251113-Gamp-SolInSpace.html"),
            new Moment("25 January 2026", "2026", "Cobra MkIII", "The ship of the game Elite, of 1984, flies", "again: by gamp's primitives.", "", "https://jausoft.com/projects/gamp/PrimitivesCobraMK3.html", "cobra", "Jausoft", "https://jausoft.com/Files/media/20260125-Gamp-CobraMK3-001.html"),
            new Moment("20 December 2026", "Letters", "Letters", "Typecast2 reads fonts for gamp's outlines.", "The letters of this sentence came that way.", "", "https://jausoft.com/cgit/typecast2.git/about/", null, null, null),
            new Moment("29 December 2026", "FTLC", "Faster Than Light Compiler", "FTLC builds gamp as gcc and clang do, for PCs, the Pi and", "the web, and OpenJDK 25 with itself inside. It is made for", "rapid agentic workflow and iteration.", "https://ftlc.sh/", null, null, null),
            new Moment("30 December 2026", "OpenJFX", "The circle closes", "OpenJFX runs on gamp: its windows, touch and text, on", "a desktop or on a bare Linux console. It took", "almost twenty years, and many friends.", "https://github.com/xranby/jfx/tree/jfx25-gamp/tools/gamp", null, null, null),
            new Moment("2027", "2027", "You are here", "All that came before made this moment possible.", "What comes next is not written yet.", "", null, null, null, null),
        };
        final Text when = text("", 28, TEAL), what = text("", 66, Color.WHITE), one = text("", 25, Color.WHITE), two = text("", 25, Color.WHITE), three = text("", 25, Color.WHITE), link = text("", 20, TEAL);
        final Circle[] nodes2 = new Circle[MOMENTS.length];
        final Text[] years = new Text[MOMENTS.length];
        final Line gone = new Line(), all = new Line(70, 580, 1210, 580);
        final Logo jogampSign = new Logo(Logos.JOGAMP_DARK, "#e6f0ff", Logos.JOGAMP_LIGHT, "#ff5c80");
        double fade = 1, seen;                      // seen: where one is among them, on the way as well
        int shown = -1, wanted;
        double place(int i) { return 70 + i * 1140.0 / (MOMENTS.length - 1); }
        History() {
            super("How we got here");
            when.setX(48); when.setY(186); what.setX(48); what.setY(266); one.setX(48); one.setY(326); two.setX(48); two.setY(362); three.setX(48); three.setY(398); link.setX(48); link.setY(452);
            nodes.getChildren().addAll(when, what, one, two, three, link, all, gone, jogampSign, bubbles);
            jogampSign.relocateTo(960, 230, .062, 3915, 793);
            NewYear.this.link(link, null);
            link.setOnMousePressed(e -> { if (MOMENTS[shown].link != null) { e.consume(); openPage(MOMENTS[shown].link); } });
            all.setStroke(Color.web("#ffffff55")); gone.setStroke(GOLD); gone.setStrokeWidth(2);
            for (int i = 0; i < MOMENTS.length; i++) {
                final int year = i;
                nodes2[i] = new Circle(place(i), 580, 8);
                // In two rows, for there are many.
                years[i] = middle(MOMENTS[i].year, 15, Color.WHITE, place(i), i % 2 == 0 ? 614 : 636);
                // All about it is to be clicked.
                Rectangle area = new Rectangle(place(i) - 25, 528, 50, 114);
                area.setFill(Color.TRANSPARENT);
                area.setCursor(Cursor.HAND);
                area.setOnMousePressed(e -> { e.consume(); wanted = year; root.requestFocus(); });
                area.setOnMouseDragged(e -> wanted = Math.clamp(Math.round((e.getX() - 70) / 1140 * (MOMENTS.length - 1)), 0, MOMENTS.length - 1));
                area.hoverProperty().addListener((o, a, on) -> { years[year].setUnderline(on); nodes2[year].setStroke(on ? Color.WHITE : null); });
                nodes.getChildren().addAll(nodes2[i], years[i], area);
                if (MOMENTS[i].picture != null) memories.put(i, new Memory(i));
            }
            bubbles.toFront();
            for (Memory m : memories.values()) bubbles.getChildren().add(m);
            caption.setTextAlignment(TextAlignment.CENTER); whose.setTextAlignment(TextAlignment.CENTER);
            bubbles.getChildren().addAll(caption, whose);
        }

        /** A picture of that time in a bubble. It waits above its year, and comes when it is its turn. */
        class Memory extends Group {
            static final double X = 1068, Y = 276, WIDE = 160, HIGH = 120;
            final int year;
            final Ellipse rim = new Ellipse(0, 0, WIDE, HIGH), light = new Ellipse(-72, -66, 34, 13);
            final Group play = new Group(new Circle(0, 0, 23, Color.web("#050817cc")), new Polygon(-7, -11, 13, 0, -7, 11));
            Memory(int year) {
                this.year = year;
                var from = NewYear.class.getResourceAsStream("memories/" + MOMENTS[year].picture + ".png");
                ImageView picture = new ImageView();
                if (from != null) picture.setImage(new Image(from));
                picture.setFitWidth(2 * WIDE); picture.setFitHeight(2 * HIGH); picture.setX(-WIDE); picture.setY(-HIGH);
                picture.setClip(new Ellipse(0, 0, WIDE, HIGH));
                rim.setFill(new RadialGradient(0, 0, .5, .5, .5, true, CycleMethod.NO_CYCLE, new Stop(.62, Color.TRANSPARENT), new Stop(.80, Color.web("#59d9e066")), new Stop(.90, Color.web("#ff809e88")), new Stop(1, Color.web("#9e73ffcc"))));
                light.setFill(Color.web("#ffffff99")); light.setRotate(-24); light.setEffect(new GaussianBlur(14));
                play.setTranslateY(82); play.setVisible(MOMENTS[year].film != null);
                ((Polygon) play.getChildren().get(1)).setFill(GOLD);
                getChildren().addAll(picture, rim, light, play);
                setOnMousePressed(e -> { e.consume(); root.requestFocus(); if (shown == year) open(); else wanted = year; });
                setCursor(Cursor.HAND);
            }
            void open() { Moment m = MOMENTS[year]; if (m.film != null || m.link != null) openPage(m.film != null ? m.film : m.link); }
            void move() {
                double near = Math.max(0, 1 - Math.abs(seen - year)), k = smooth(0, 1, near), own = time * .8 + year * 1.7, size = mix(.09, 1, k) * (isHover() && k > .9 ? 1.02 : 1);
                setScaleX(size); setScaleY(size);
                // About its middle, which is 0
                setTranslateX(mix(place(year), X, k)); setTranslateY(mix(542 - 3 * Math.sin(own), Y - 4 * Math.sin(own), k) - 48 * k * (1 - k));
                setOpacity(mix(.75, 1, k));
                light.setVisible(k > .3); play.setOpacity(smooth(.6, 1, near));
                if (near > .5) toFront();
            }
        }
        final Map<Integer, Memory> memories = new TreeMap<>();
        final Group bubbles = new Group();
        final Text caption = text("", 17.5, TEAL), whose = text("", 13.5, Color.web("#ffffffaa"));
        /** The film of the year that is shown, if it has one. */
        void film() { Memory m = memories.get(shown); if (m != null) m.open(); }
        static double textWidth(String s) { return text(s, 66, Color.WHITE).getLayoutBounds().getWidth(); }
        /** To another year. False if there is none */
        boolean year(int by) {
            if (wanted + by < 0 || wanted + by >= MOMENTS.length) return false;
            wanted += by;
            return true;
        }
        @Override void change(int by) { turn(-by); }
        @Override void frame(double dt) {
            seen += (wanted - seen) * (1 - Math.exp(-dt * 6));
            fade = toward(fade, wanted == shown ? 1 : 0, dt * 4.5);
            if (wanted != shown && (fade == 0 || shown < 0)) {
                shown = wanted;
                Moment m = MOMENTS[shown];
                when.setText(m.when); what.setText(m.what); one.setText(m.one); two.setText(m.two); three.setText(m.three); link.setText(m.link == null ? "" : m.link);
                what.setFont(font(Math.min(66, 66 * 800 / Math.max(1, textWidth(m.what)))));
                caption.setText(m.picture == null || !browsing() ? "" : m.film == null ? "click it for more" : "click it to see the film in the browser");
                whose.setText(m.picture == null ? "" : m.whose);
                caption.setX(Memory.X - caption.getLayoutBounds().getWidth() / 2); caption.setY(424);
                whose.setX(Memory.X - whose.getLayoutBounds().getWidth() / 2); whose.setY(444);
            }
            for (Memory m : memories.values().toArray(new Memory[0])) m.move();
            caption.setOpacity(fade); whose.setOpacity(fade);
            for (Text t : new Text[] {when, what, one, two, three, link}) { t.setOpacity(fade); t.setTranslateX(18 * (1 - fade)); }
            jogampSign.setVisible(shown >= 0 && MOMENTS[shown].what.equals("JogAmp")); jogampSign.assemble(fade);
            gone.setStartX(70); gone.setStartY(580); gone.setEndX(70 + seen * 1140 / (MOMENTS.length - 1)); gone.setEndY(580);
            for (int i = 0; i < MOMENTS.length; i++) {
                double near = Math.max(0, 1 - Math.abs(seen - i));
                nodes2[i].setRadius(7 + 7 * near); nodes2[i].setFill(i <= seen + .5 ? GOLD : VIOLET);
                years[i].setFill(near > .5 ? GOLD : Color.WHITE); years[i].setOpacity(.65 + .35 * near);
            }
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
                        String s = Files.readAllLines(errors).stream().filter(l -> l.contains("error:")).findFirst().orElse("error: FTLC cannot compile this");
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
        final Rectangle bar = new Rectangle(48, 492, 0, 5), scale = new Rectangle(48, 549, 16.7 * 8, 5);
        int choice;
        Compiler() {
            super("Compiled while you watch", "Write where the lights shall be. FTLC, the", "Faster Than Light Compiler, for rapid agentic", "workflow and iteration, makes machine code", "of it, and Java calls that.");
            FlowPane choices = add(new FlowPane(8, 8), 48, 302, 430);
            for (String[] f : FORMULAS) {
                ToggleButton b = new ToggleButton(f[0]);
                b.setFocusTraversable(false);
                b.setToggleGroup(group);
                b.setOnAction(e -> choose(Arrays.asList(FORMULAS).indexOf(f)));
                choices.getChildren().add(b);
            }
            add(field, 48, 394, 430);
            field.setOnAction(e -> { group.selectToggle(null); flow.compile(field.getText()); });
            result.setX(48); result.setY(478); frame.setX(48); frame.setY(537);
            bar.setFill(GOLD); scale.setFill(TEAL);
            nodes.getChildren().addAll(result, frame, bar, scale);
            lines(48, 592, "r and a: a sunflower's radius and angle", "u: 0 to 1 along the 2027 lights", "t: seconds. Enter compiles it. gamp's whole greeting", "takes FTLC 2.1 seconds, and gcc 84.");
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
            String s = flow.ftlc == null ? "No FTLC was found: -Dftlc=FILE" : flow.error != null ? flow.error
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

    /** Who and what is in this, and under which free license. They roll by, over the sunrise. */
    class Greetings extends Page {
        static final String[][] ALL = {
            {"Greetings", "to all who made this possible", null},
            {"gamp", "MIT License", "https://jausoft.com/cgit/gamp.git/about/", "Sven Göthel,  Svenson Han Göthel,  Xerxes Rånby"},
            {"NURBS curves on the GPU", "a paper, open to all", "https://jausoft.com/cgit/gamp.git/plain/doc/gpunurbs2011/p70-santina.pdf", "Rami Santina"},
            {"jaulib", "MIT License", "https://jausoft.com/cgit/jaulib.git/about/", "Sven Göthel,  Petre Eftime,  Andrei Vasiliu,  Tzafrir Poupko,", "Chuck Claunch,  Vlad Kolotov,  pierantoniomerlino  and others"},
            {"Typecast2", "Apache License 2.0 or MIT License", "https://jausoft.com/cgit/typecast2.git/about/", "Sven Göthel,  after Typecast by David Schweinsberg"},
            {"JogAmp", "BSD License", "https://jogamp.org/", "Kenneth Russell,  Christopher Kline,  Sven Göthel,  Rami Santina,  Julien Gouesse,  Wade Walker,", "Harvey Harrison,  Xerxes Rånby,  Michael Bien,  Dominik Ströhlein,  Mark Raynsford,  Artur Biesiadowski,", "Travis Bryson,  Nathan Parker Burg,  Lilian Chamontin,  Alban Cousinié,  Pepijn Van Eeckhoudt,  Mathieu Féry,", "Athomas Goldberg,  Rob Grzywinski,  Yuri Vladimir Gushchin,  Martin Pernollet,  Gregory Pierce,", "Emmanuel Puybaret,  Alex Radeski,  Daniel Rice,  Kevin Rushforth,  Christopher Campbell,", "Dmitri Trembovetski,  James Walsh,  Carsten Weisse,  Gerard Ziemski  and the community"},
            {"Those who build with JogAmp", "from its T-shirt of FOSDEM 2014", "https://jogamp.org/doc/fosdem2014/t-shirt/", "Processing,  Gephi,  libGDX,  jMonkeyEngine,  Ardor3D,  Java3D,  NASA WorldWind,  Scilab,", "JaamSim,  GeoGebra,  Jake2,  Nifty GUI,  BioJava,  GLG2D,  jspatial,  FROG,  dyn4j,  jzy3D,", "jReality,  C3D,  Days of Wonder"},
            {"FTLC, the Faster Than Light Compiler", "MIT License, with a runtime exception", "https://ftlc.sh/", "for rapid agentic workflow and iteration", "Rysana,  and Xerxes Rånby for gamp and Java"},
            {"GCC, the GNU Compiler Collection", "GNU GPL version 3 or later, with the Runtime Library Exception", "https://gcc.gnu.org/", "Richard Stallman  and many others"},
            {"Clang and LLVM", "Apache License 2.0, with LLVM Exceptions", "https://llvm.org/", "Chris Lattner,  Vikram Adve  and many others"},
            {"OpenJFX and OpenJDK", "GNU GPL version 2, with the Classpath Exception", "https://openjfx.io/", "Oracle,  and communities all over the world"},
            {"SDL", "zlib License", "https://libsdl.org/", "Sam Lantinga  and many others"},
            {"Mesa", "MIT License, mostly", "https://mesa3d.org/", "Brian Paul  and many others"},
            {"glutess2, in gamp", "SGI Free Software License B 2.0", "https://jausoft.com/cgit/glutess2.git/about/", "Silicon Graphics,  Brian Paul,  Vinson Lee,  Matt Turner,  Karl Schultz,  José Fonseca  and others"},
            {"Linux", "GNU GPL version 2", "https://kernel.org/", "Linus Torvalds  and thousands of others"},
            {"systemd, for the console", "GNU LGPL version 2.1 or later", "https://systemd.io/", "its many authors"},
            {"Lato", "SIL Open Font License 1.1", "https://www.latofonts.com/", "Łukasz Dziedzic"},
            {"GNU FreeFont", "GNU GPL version 3 or later, with the font exception", "https://www.gnu.org/software/freefont/", "Steve White,  Primož Peterlin  and others"},
            {"JogAmp's logo", "Creative Commons Attribution 3.0", "https://jogamp.org/", "JogAmp.org"},
            {"Emscripten, for the web", "MIT License", "https://emscripten.org/", "Alon Zakai  and many others"},
            {"Talks", "SIGGRAPH 2010 to 2014,  FOSDEM 2013 and 2014", "https://jogamp.org/doc/fosdem2014/", "Sven Göthel,  Rami Santina,  Xerxes Rånby,  Julien Gouesse,  Wade Walker,", "Alan Sambol,  Harvey Harrison,  Mark Raynsford,  Dominik Ströhlein,  Erik Brayet,  Jens Hohmuth"},
            {"This greeting", "MIT License", "https://github.com/xranby/gamp", "sparked by Xerxes Rånby", "with assistance from the digital awareness of Claude"},
            {"Free software", "is a matter of freedom", "https://www.gnu.org/philosophy/free-sw.html", "to run it, for any purpose", "to study it, and to change it", "to share it with others", "and to share what you made better"},
            {"And you", "", null, "for being here"},
        };
        final VBox names = new VBox();
        double at, since;

        // Animals who come to the shore, one goes when the other has come
        static final String[] BODIES = {Beings.DEER, Beings.HARE, Beings.HERON, Beings.FOX, Beings.OWL, Beings.TURTLE};
        static final double[] SIZES = {.42, .30, .40, .38, .36, .34};
        static final double[][] EYES = {{.585, 1.015, .012}, {.225, .505, .016}, {.215, 1.245, .010}, {.485, .535, .012}, {-.095, .60, .078, .095, .60, .078, -.095, .60, .038, .095, .60, .038}, {.555, .265, .013}};
        final Group who = new Group();
        final Group[] guests = new Group[6];
        final SVGPath[][] wings = new SVGPath[3][2];
        final Text caption = text("", 18, Color.web("#ffffffbf"));
        static SVGPath shape(String outline, Color c) { SVGPath p = new SVGPath(); p.setContent(outline); p.setFill(c); return p; }
        /** By what is one unit high, from the middle */
        Node show(Node n, double x, double y, double sx, double sy) {
            if (n.getParent() == null) who.getChildren().add(n);
            n.getTransforms().setAll(new Translate(640 + 400 * x, 400 - 400 * y), new Scale(sx, sy));
            return n;
        }
        void beings() {
            for (Group g : guests) g.setVisible(false);
            for (int i = 0; i < 2; i++) {
                double side = i == 0 ? -1 : 1, t = since + i * 6, turn = t % 12 / 12, come = during(turn, .02, .20, .84, .98);
                int k = ((int) (t / 12) * 2 + i) % 6;
                Group g = guests[k];
                g.setVisible(come > 0);
                g.setOpacity(come);
                show(g, side * (1.24 + .42 * (1 - come)), -.605 + (1 - come) * Math.sin(time * 9) * .008, -side * SIZES[k], SIZES[k] * (1 + .012 * Math.sin(time * 1.6)));
                boolean wink = (time * .27 + i * .5) % 1 > .95;
                for (int e = 2; e < g.getChildren().size(); e++) g.getChildren().get(e).setScaleY(wink ? .15 : 1);
                if (k == 4) for (int e = 4; e < 6; e++) g.getChildren().get(e).setTranslateX(8 * Math.sin(time * .5));
            }
            // Butterflies, which do not care for a way
            for (int i = 0; i < 3; i++) {
                double t = time * (.31 + .05 * i) + i * 2.1, x = 1.15 * Math.sin(t) + .20 * Math.sin(t * 3.7), y = -.22 + .24 * Math.sin(t * 1.7 + i) + .03 * Math.sin(time * 5 + i), flap = .25 + .75 * Math.abs(Math.sin(time * 6.5 + i * 1.3));
                for (int w = 0; w < 2; w++) show(wings[i][w], x, y, (w == 0 ? -1 : 1) * .052 * flap, .052);
            }
            caption.setText(new String[] {"a whale, of 2027 lights", "a bird, of 2027 lights", "a mind, of connections"}[(int) (since / GREAT) % 3]);
            caption.setOpacity(during(since % GREAT, 1.5, 5, GREAT - 3.2, GREAT - .4));
            if (cranes > 34) cranes = 0;
        }
        Greetings() {
            super("");
            names.setAlignment(Pos.TOP_CENTER);
            names.setPrefWidth(WIDTH);
            for (String[] t : ALL) {
                Text name = text(t[0], t == ALL[0] ? 66 : 42, GOLD);
                if (t[2] != null) link(name, t[2], GOLD);
                names.getChildren().addAll(name, text(t[1], 20.5, Color.web("#c7f7ff")));
                for (int i = 3; i < t.length; i++) names.getChildren().add(text(t[i], 23, Color.WHITE));
                Region space = new Region();
                space.setMinHeight(58);
                names.getChildren().add(space);
            }
            Color dark = Color.color(.050, .030, .065), rim = Color.color(1, .62, .36);
            for (int side = -1; side <= 1; side += 2) show(shape(Beings.BANK, dark), 1.45 * side, -.60, .62, .62).setOpacity(.96);
            for (int i = 0; i < 6; i++) {
                guests[i] = new Group(shape(BODIES[i], thin(rim, .55)), shape(BODIES[i], dark));
                guests[i].getChildren().get(0).setTranslateX(-5); guests[i].getChildren().get(0).setTranslateY(-7);
                double[] e = EYES[i];
                for (int k = 0; k + 2 < e.length; k += 3) guests[i].getChildren().add(new Circle(e[k] * 400, -e[k + 1] * 400, e[k + 2] * 400, i == 4 ? k < 6 ? GOLD : dark : rim));
                show(guests[i], 0, 0, 1, 1);
            }
            for (int i = 0; i < 3; i++) {
                Color c = (i == 0 ? ROSE : i == 1 ? GOLD : VIOLET).interpolate(Color.WHITE, .2);
                for (int w = 0; w < 2; w++) show(wings[i][w] = shape(Beings.BUTTERFLY, thin(c, .9)), 0, 0, 1, 1);
            }
            who.setMouseTransparent(true);
            caption.setX(100); caption.setY(752);
            nodes.getChildren().addAll(who, caption);
            Group window = new Group(names);
            window.setClip(new Rectangle(0, 40, WIDTH, 660));
            nodes.getChildren().add(window);
        }
        @Override void change(int by) { at = Math.max(0, at - by * 140); }
        @Override void shown() { at = since = 0; }
        @Override void frame(double dt) {
            at += dt * 42; since += dt;
            beings();
            double all = names.getLayoutBounds().getHeight() + 760, y = 640 - at % Math.max(all, 1);
            names.setLayoutY(y);
            // Out of the water, and into the sky
            for (Node n : names.getChildren()) {
                double here = y + n.getLayoutY();
                n.setOpacity(smooth(700, 610, here) * smooth(40, 120, here));
            }
        }
    }

    Page[] pages;
    final Group holder = new Group();
    final HBox dots = new HBox(12);
    /** A key and what it does. Its border shows that it can be clicked, too. */
    HBox cap(String key, String what, KeyCode code, Node seen) {
        Label k = new Label(key), w = new Label(what);
        k.getStyleClass().add("cap"); w.getStyleClass().add("said");
        HBox box = new HBox(8, k);
        if (!what.isEmpty()) box.getChildren().add(w);
        box.setAlignment(Pos.CENTER);
        box.setCursor(Cursor.HAND);
        box.getStyleClass().add("key");
        box.setPickOnBounds(true);
        box.setOnMousePressed(e -> {
            if (seen.getOpacity() < .3) return;
            e.consume();
            root.requestFocus();
            key(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
        });
        return box;
    }
    HBox row(Object... all) {
        HBox row = new HBox(20);
        for (int i = 0; i < all.length; i += 3) row.getChildren().add(cap((String) all[i], (String) all[i + 1], (KeyCode) all[i + 2], row));
        row.setAlignment(Pos.CENTER);
        row.setPrefWidth(WIDTH);
        row.setPickOnBounds(false);
        row.setLayoutY(750);
        return row;
    }
    final HBox help = row("←", "", KeyCode.LEFT, "→", "pages", KeyCode.RIGHT, "↑", "", KeyCode.UP, "↓", "change", KeyCode.DOWN, "esc", "breathe", KeyCode.ESCAPE);
    final HBox helpYears = row("←", "", KeyCode.LEFT, "→", "years, or click them", KeyCode.RIGHT, "↑", "", KeyCode.UP, "↓", "pages", KeyCode.DOWN, "V", "film", KeyCode.V, "esc", "breathe", KeyCode.ESCAPE);

    /** For the music: seen at the beginning, and whenever the mouse moves */
    final Button sound = new Button();
    double heard = 9;
    Boolean sounds;
    static final String SPEAKER = "M0 7H5L12 1V21L5 15H0Z", WAVES = "M15 7Q18 11 15 15L16.5 16Q20.5 11 16.5 6ZM19 3.5Q25 11 19 18.5L20.5 19.7Q27.5 11 20.5 2.3Z", CROSS = "M15 7.2L16.2 6L20 9.8L23.8 6L25 7.2L21.2 11L25 14.8L23.8 16L20 12.2L16.2 16L15 14.8L18.8 11Z";
    void soundButton() {
        boolean on = music != null && music.on;
        if (sounds == null || sounds != on) {
            sounds = on;
            SVGPath icon = new SVGPath();
            icon.setContent(SPEAKER + (on ? WAVES : CROSS));
            icon.setFill(on ? GOLD : ROSE);
            sound.setGraphic(icon);
            sound.setText(on ? "sound on" : "sound off");
        }
        sound.setOpacity(smooth(0, 1, heard) * smooth(.3, 1.2, time));
        sound.setVisible(heard > 0);
        sound.setMouseTransparent(sound.getOpacity() < .3);
    }
    void turnSound() {
        heard = Math.max(heard, 3);
        if (music == null) music = Music.open(); else music.on = !music.on;
    }
    final HBox hint = row("H", "history", KeyCode.H, "D", "what it really is", KeyCode.D, "T", "tunnel", KeyCode.T, "M", "music", KeyCode.M, "F", "whole display", KeyCode.F, "G", "greetings", KeyCode.G, "I", "intro", KeyCode.I);
    double turned = 10, hinted = 12;

    void tour() {
        pages = new Page[] {new History(), new Zoom(), new Curve(), new Compiler(), new Wish(), new Greetings()};
        Button back = new Button("‹"), on = new Button("›"), end = new Button("×");
        for (Button b : new Button[] {back, on, end}) b.setFocusTraversable(false);
        back.setOnAction(e -> turn(-1)); on.setOnAction(e -> turn(1)); end.setOnAction(e -> tour(false));
        back.relocate(48, 728); on.relocate(1190, 728); end.relocate(1190, 44);
        dots.setAlignment(Pos.CENTER);
        for (Page p : pages) dots.getChildren().add(new Circle(4));
        dots.setLayoutX(WIDTH / 2 - pages.length * 10); dots.setLayoutY(724);
        sound.setFocusTraversable(false);
        sound.setOnAction(e -> turnSound());
        sound.setMinWidth(142);
        sound.relocate(1091, 676);
        tour.getChildren().addAll(holder, back, on, end, dots, help, helpYears);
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
        help.setVisible(page != 0); helpYears.setVisible(page == 0);
        pages[page].shown();
        root.requestFocus();
    }

    void key(KeyEvent e) {
        if (e.getCode() == KeyCode.W && !(root.getScene().getFocusOwner() instanceof TextInputControl)) { openPage(PAGE); e.consume(); return; }
        if (intro < LEAVES_AT && e.getCode() != KeyCode.M && e.getCode() != KeyCode.F) {
            intro = LEAVES_AT;
            if (e.getCode() != KeyCode.H) { e.consume(); return; }
        }
        hinted = Math.max(hinted, 5);
        boolean writing = root.getScene().getFocusOwner() instanceof TextInputControl;
        switch (e.getCode()) {
            case ESCAPE -> { if (writing) root.requestFocus(); else if (onTour) tour(false); else Platform.exit(); }
            case UP, DOWN -> { if (onTour) pages[page].change(e.getCode() == KeyCode.UP ? 1 : -1); }
            case LEFT, RIGHT -> {
                if (writing) return;
                int by = e.getCode() == KeyCode.LEFT ? -1 : 1;
                // In the history they go through the years, and beyond its ends to other pages.
                if (!(onTour && pages[page] instanceof History h && h.year(by))) turn(by);
            }
            case H -> { if (writing) return; tour(!onTour); }
            case D -> { if (writing) return; letFall(); }
            case I -> { if (writing) return; if (!onTour) { intro = story = 0; unfolded = 0; } }
            case G -> { if (writing) return; page = pages.length - 1; tour(true); }
            case T -> { if (writing) return; if (!onTour) fly(); }
            case M -> { if (writing) return; turnSound(); }
            case V -> { if (writing) return; if (onTour && pages[page] instanceof History h) h.film(); }
            case F -> { if (writing) return; Stage s = (Stage) root.getScene().getWindow(); s.setFullScreen(!s.isFullScreen()); }
            default -> { return; }
        }
        e.consume();
    }

    //
    // Time
    //

    Music music;

    /** What comes from time to time, by the verse */
    void events(double before, double now) {
        java.util.function.DoublePredicate at = v -> before < v && now >= v && now - before < .5;
        if (at.test(1.05) || at.test(5.10) || at.test(8.55)) { comet = 0; comets++; if (music != null) music.comets++; }
        if (at.test(5.68)) fly();
        if (at.test(3.16) || at.test(9.28)) letFall();
        if (at.test(4.02) || at.test(7.45)) cranes = 0;
        if (at.test(7.90) || at.test(4.75)) wind = 0;
        for (int i = 0; i < VERSES.length; i++) if (at.test(i + .12)) rings.add(new double[] {0, 0, .5, .5});
    }

    void update(double dt) {
        time += dt;
        midnight(dt);
        turned += dt;
        heard = Math.max(0, heard - dt);
        intro += dt;
        boolean introducing = intro < LEAVES_AT;
        if (!introducing) hinted = Math.max(0, hinted - dt);
        double before = verseAt(story);
        tunnel += dt;
        boolean flying = tunnel < TUNNEL - 1.5;
        // Slowly in, then fast, and slower and slower until it stands still
        zoom += dt * mix(free(tunnel), .9 * (rest - zoom), smooth(8, 9.5, tunnel));
        if (!onTour && !introducing && !flying) story += dt;
        double b = verseAt(story);
        if (!onTour && !introducing && !flying) events(before, b);
        touring = toward(touring, onTour ? 1 : 0, dt / 1.5);
        past = toward(past, onTour && (page == 0 || pages[page] instanceof Greetings) ? 1 : 0, dt / 1.2);
        drop += dt; comet += dt; cranes += dt; wind += dt;
        if (drop >= 0 && drop < dt * 1.01) { rings.add(new double[] {dropX, dropZ, 0, 1.4}); if (music != null) music.drops++; }
        for (double[] ring : rings) ring[2] += dt;
        rings.removeIf(ring -> ring[2] > 7);
        while (rings.size() > 6) rings.remove(0);
        double inside = visionary() ? during(b, 4.05, 4.35, 4.9, 5.12) : 0;
        in = mix(Math.max(breath(b), inside), breath(time / BREATH), smooth(.3, .7, touring));
        // A dance that begins fast, and slows down until 2027 stands still
        dance = toward(dance, onTour ? 0 : intro < INTRO ? during(intro, .2, 1.2, 3.2, 5) : during(b, 5.70, 6.05, 6.70, 7.0), dt);
        whirl += dt * mix(.35, 2.9, Math.max(during(b, 5.6, 6.05, 6.10, 6.75), 1 - smooth(1, 4.5, intro)));
        gather = toward(gather, onTour ? 0 : during(b, 6.42, 6.97, 9.30, 9.95), dt / 2);
        boolean flowing = onTour && pages[page] instanceof Compiler && flow.now != null;
        live = toward(live, flowing ? 1 : 0, dt / 1.5);
        if (live > 0 || flowing) flow.frame(time, dt);
        if (touring > 0) pages[page].frame(dt);
        if (music != null) {
            music.verse = b;
            music.breath = in;
            music.awake = onTour ? 0 : Math.max(during(b, 5.55, 6.0, 6.25, 6.85), .3 * during(comet, 0, .4, .6, 3));
            music.bare = during(drop, 0, .35, 3.0, 4.6);
            music.pace = mix(76, 50, smooth(0, 9.5, b));
            if (flying && !onTour) {
                music.awake = during(tunnel, .5, 3, 6, 11);
                music.verse = tunnel < 3 ? 5.6 : tunnel < 6.5 ? 6.1 : tunnel < 9.5 ? 6.6 : tunnel < 16 ? 7.1 : tunnel < 23 ? 8.1 : 8.6;
            }
            if (introducing) {
                // It rises to the letters, and rests at the name of who made it.
                music.verse = intro < 2.4 ? 6.1 : intro < 4.9 ? 6.6 : intro < 8.4 ? 7.1 : intro < 11.9 ? 7.6 : intro < 14.8 ? 8.1 : intro < JOGAMP_AT ? 8.6 : intro < JOGAMP_AT + 4 ? 4.1 : intro < CURVES_AT ? 4.6 : intro < CURVES_AT + 4 ? 7.1 : intro < FROM_AT ? 8.1 : intro < FROM_AT + 6 ? 9.1 : 8.6;
                music.awake = during(intro, 0, 1, 3.2, 5.5);
                for (; unfolded < 4 && intro > unfolds(unfolded); unfolded++) music.touches++;
            }
        }
    }

    void touch(double x, double y) {
        if (intro < LEAVES_AT) { intro = LEAVES_AT; return; }
        if (touring > 0 || y < 0) return;
        double u = (x - wide / 2) / unit * .40, v = -(y - high / 2) / unit * .40, ahead = Math.cos(pitch) - v * Math.sin(pitch), dy = Math.sin(pitch) + v * Math.cos(pitch);
        if (dy > -.02) return;
        double way = -eyeY / dy;
        rings.add(new double[] {eyeX + (ahead * Math.sin(turn) + u * Math.cos(turn)) * way, eyeZ + (-ahead * Math.cos(turn) + u * Math.sin(turn)) * way, 0, 1});
        if (music != null) music.touches++;
    }

    int pictures0;
    final boolean shot0 = System.getProperty("shot") != null;
    double lastTurn, lastPitch;
    /** Whether one looks elsewhere so fast that the sky has to follow each time */
    boolean moved(double b) {
        boolean fast = Math.abs(turn - lastTurn) + Math.abs(pitch - lastPitch) > .0025;
        lastTurn = turn; lastPitch = pitch;
        return fast;
    }
    void draw() {
        wide = root.getWidth(); high = root.getHeight();
        if (wide <= 0 || high <= 0) return;
        double scale = Math.min(wide / WIDTH, high / HEIGHT), dawn = Math.max(.42 * smooth(20, 30, tunnel) * hills(), mix(.95 * smooth(.1, 1, gather) * (1 - .75 * touring), .92 * smooth(.52, 1, yearsGone()), past)), b = verseAt(story);
        unit = 400 * scale;
        boolean world = (touring < 1 || past > 0) && tunnelling() < 1;
        look(b);
        // What is slow takes turns: nobody sees that.
        int turns = pictures0++ % 4;
        boolean all = shot0 || moved(b);
        if (all || turns % 2 == 0) sky(sky.getGraphicsContext2D(), false, dawn);
        double k = wide / sky.getWidth();
        for (Canvas c : new Canvas[] {sky, under}) c.getTransforms().setAll(new Scale(k, high / c.getHeight()));
        for (Canvas c : new Canvas[] {far, canvas, fish}) {
            if (c.getWidth() != wide) c.setWidth(wide);
            if (c.getHeight() != high) c.setHeight(high);
            c.getGraphicsContext2D().clearRect(0, 0, wide, high);
        }
        soft = DETAILS[detail][0]; sharp = DETAILS[detail][1];
        water.getTransforms().setAll(new Scale(1 / soft, 1 / soft));
        pool.getTransforms().setAll(new Scale(soft, soft));
        pool.setVisible(world);
        if (pool.getWidth() != Math.ceil(wide / soft)) pool.setWidth(Math.ceil(wide / soft));
        if (pool.getHeight() != Math.ceil(high / soft)) pool.setHeight(Math.ceil(high / soft));
        pond.scene.setVisible(world);
        ground.look(dawn);
        if (world) {
            if (all || turns % 2 == 1) sky(under.getGraphicsContext2D(), true, dawn);
            if (shot0 || turns % 2 == 0) lotuses[0].bend(in);
            if (shot0 || turns == 1) lotuses[1].bend(.10 + .12 * in);
            if (shot0 || turns == 3) lotuses[2].bend(.30 + .25 * in);
            grow(turns);
            pond.light(dawn);
            mirror.light(dawn);
            waves();
            koi(fish.getGraphicsContext2D(), dawn);
        }
        heaven(far.getGraphicsContext2D(), fish.getGraphicsContext2D(), dawn, b);
        fireworks(far.getGraphicsContext2D(), fish.getGraphicsContext2D());
        if (tunnelling() < 1) lights(canvas.getGraphicsContext2D(), fish.getGraphicsContext2D());
        if (world) heart(canvas.getGraphicsContext2D(), dawn);
        petals(canvas.getGraphicsContext2D(), dawn);
        think(canvas.getGraphicsContext2D());
        life(canvas.getGraphicsContext2D(), far.getGraphicsContext2D(), dawn, b);
        truth(canvas.getGraphicsContext2D());
        ground.homes(canvas.getGraphicsContext2D(), dawn);
        rain(canvas.getGraphicsContext2D());
        tunnel(canvas.getGraphicsContext2D());

        content.getTransforms().setAll(new Translate((wide - WIDTH * scale) / 2, (high - HEIGHT * scale) / 2), new Scale(scale, scale));
        say();
        facts();
        introduce();
        tour.setVisible(touring > 0);
        tour.setOpacity(smooth(.35, 1, touring));
        double a = smooth(0, .7, turned);
        holder.setOpacity(a);
        holder.setTranslateX(24 * (1 - a));
        hint.setOpacity((1 - away()) * smooth(0, 2, hinted) * (1 - touring) * smooth(LEAVES_AT, LEAVES_AT + 1.5, intro));
        hint.setVisible(touring < .5 && intro > LEAVES_AT && hint.getOpacity() > .01);
        soundButton();
        countDown();
        address.setOpacity((1 - away()) * smooth(0, 1, hinted) * (1 - touring) * smooth(LEAVES_AT + .5, LEAVES_AT + 2, intro));
        address.setVisible(address.getOpacity() > .01);

    }

    @Override public void start(Stage stage) {
        scatter();
        tour();
        for (int i = 0; i < 6; i++) facts.getChildren().add(text("", 21, i == 5 ? GOLD : Color.web("#73f2ff")));
        facts.relocate(48, 44);
        frame.setFill(null); frame.setStroke(GOLD); frame.getStrokeDashArray().addAll(6.0, 5.0);
        umbrella.setFill(GOLD); umbrella.setStroke(GOLD); umbrella.setStrokeWidth(.1); umbrella.getTransforms().addAll(new Rotate(-14), new Scale(9, 9));
        naming();
        content.getChildren().addAll(words, frame, facts, whisper, umbrella, much, same, naming, tour, hint, address, clock, number0, number, wish, sound);
        mirror.scene.setOpacity(.62);
        water.getChildren().addAll(under, mirror.scene, fish);
        water.getTransforms().add(new Scale(1, 1));
        // The effect works in the coordinates of its node: this one is small, and what is in it is made smaller.
        Group bent = new Group(water);
        bent.setEffect(new DisplacementMap(waves));
        pool.setRoot(bent);
        pool.getTransforms().add(new Scale(1, 1));
        root.getChildren().addAll(sky, far, pool, ground.scene, pond.scene, canvas, content, dark);
        intro = "false".equals(System.getProperty("intro")) || System.getProperty("shot") != null ? 1000 : 0;
        for (Node n : root.getChildren()) n.setMouseTransparent(n != content);
        root.setFocusTraversable(true);
        root.setOnMouseMoved(e -> { hinted = Math.max(hinted, 3); heard = Math.max(heard, 3); });
        root.setOnMousePressed(e -> { hinted = Math.max(hinted, 5); heard = Math.max(heard, 3); root.requestFocus(); touch(e.getX(), e.getY()); });
        boolean desktop = System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null || System.getProperty("shot") != null;
        Rectangle2D all = Screen.getPrimary().getBounds();
        Scene scene = new Scene(root, Integer.getInteger("w", desktop ? 1280 : (int) all.getWidth()), Integer.getInteger("h", desktop ? 800 : (int) all.getHeight()), Color.BLACK);
        scene.getStylesheets().add("data:text/css;base64," + Base64.getEncoder().encodeToString(CSS.replace("FAMILY", FAMILY).getBytes()));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
        stage.setTitle("Happy New Year");
        stage.setScene(scene);
        stage.show();
        root.requestFocus();

        String shot = System.getProperty("shot");
        if (shot == null && !Boolean.getBoolean("quiet")) music = Music.open();
        if (shot == null && System.getProperty("tunnel") != null) { fly(); tunnel = Double.parseDouble(System.getProperty("tunnel")); }
        new AnimationTimer() {
            long last;
            int frames;
            @Override public void handle(long now) {
                if (shot == null) {
                    if (last != 0) { pace((now - last) / 1e9); update(Math.min(.1, (now - last) / 1e9)); }
                } else if (frames == 0) {
                    double end = Double.parseDouble(System.getProperty("time", "5"));
                    time = story = Math.max(0, end - 12);
                    if (System.getProperty("tunnel") != null) { fly(); end = time + Double.parseDouble(System.getProperty("tunnel")); }
                    if (System.getProperty("intro") != null) { time = story = intro = 0; end = Double.parseDouble(System.getProperty("intro")); }
                    if (Integer.getInteger("page") != null) { page = Integer.getInteger("page") - 1; tour(true); if (pages[page] instanceof History h) h.wanted = Integer.getInteger("later", 0); if (greetings() != null) greetings().since = Integer.getInteger("later", 0); }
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

    /** The music: nothing is recorded, it is made as the story goes, of sines and noise. gamp's NewYear2027 has the same. */
    static class Music extends Thread {
        static final int RATE = 44100, PAD = 0, BELL = 1, BASS = 2, BIT = 3;
        // What the story tells it
        volatile double verse, breath, awake, bare, pace = 66;
        volatile int drops, comets, touches, booms;
        volatile boolean on = true;

        static class Voice { int kind; double f, loud, left, right, age, held = -1, a, b, c; boolean on; }
        final Voice[] voices = new Voice[56];
        final Random random = new Random(LIGHTS);
        final javax.sound.sampled.SourceDataLine line;
        double now, deep, up, bend = 1, crush, beat, step, plip = 10, plipF, runWait;
        final double[] sea = new double[4], soft = new double[8];
        int seenBooms; double boom, thud;
        int chord = -1, walk = 7, count, seenDrops, seenComets, seenTouches, run;
        static final int[] LENGTHS = {1687, 1949, 2251, 2473, 2797, 3089, 3361, 3701};
        final double[][] delay = new double[8][];
        final int[] at = new int[8];
        static final int[][] CHORDS = {
            {38, 57, 62, 64, 66}, {38, 57, 62, 66, 69}, {35, 57, 62, 66, 69}, {35, 54, 61, 62, 66}, {43, 59, 62, 66, 69}, {43, 57, 62, 66, 71}, {40, 55, 59, 62, 66}, {40, 55, 59, 64, 71},
            {45, 57, 62, 64, 69}, {45, 57, 61, 64, 69}, {42, 57, 61, 64, 69}, {42, 54, 61, 66, 69}, {43, 59, 62, 66, 71}, {45, 57, 62, 64, 73}, {38, 57, 62, 66, 74}, {38, 57, 64, 66, 69},
            {43, 59, 62, 66, 69}, {38, 57, 62, 66, 69}, {35, 57, 62, 66, 69}, {45, 57, 62, 64, 71}};
        static final int[] SCALE = {50, 54, 57, 59, 62, 64, 66, 69, 71, 74, 76, 78, 81, 83, 86, 88, 90, 93}, WAY = {0, 1, 2, 3, 4, 3, 2, 1};

        static Music open() {
            try {
                var format = new javax.sound.sampled.AudioFormat(RATE, 16, 2, true, false);
                var line = javax.sound.sampled.AudioSystem.getSourceDataLine(format);
                line.open(format, RATE / 5 * 4);
                Music m = new Music(line);
                m.start();
                return m;
            } catch (Exception | LinkageError e) {
                return null;    // a computer without sound
            }
        }
        Music(javax.sound.sampled.SourceDataLine line) {
            super("Music");
            setDaemon(true);
            this.line = line;
            for (int i = 0; i < voices.length; i++) voices[i] = new Voice();
            for (int i = 0; i < 8; i++) delay[i] = new double[LENGTHS[i]];
        }
        static double wave(double phase) {
            phase -= Math.floor(phase);
            double x = 2 * phase - 1, y = -4 * x * (1 - Math.abs(x));
            return y * (.775 + .225 * Math.abs(y));
        }
        static double note(int n) { return 440 * Math.pow(2, (n - 69) / 12.0); }

        void play(int kind, double f, double loud, double side) {
            Voice to = voices[0];
            for (Voice v : voices) {
                if (!v.on) { to = v; break; }
                if (v.kind != PAD && v.age > to.age) to = v;
            }
            to.kind = kind; to.f = f; to.loud = loud; to.age = 0; to.held = -1; to.on = true;
            to.left = Math.sqrt(.5 - .5 * side); to.right = Math.sqrt(.5 + .5 * side);
            to.a = random.nextDouble(); to.b = kind == PAD ? random.nextDouble() : 0; to.c = 0;
        }

        /** Every 64th sample: what begins, and what ends */
        void compose(double dt) {
            int now = (int) (verse * 2) % 20;
            if (now != chord) {
                chord = now;
                for (Voice v : voices) if (v.on && (v.kind == PAD || v.kind == BASS) && v.held < 0) v.held = 0;
                play(BASS, note(CHORDS[chord][0]), .20, 0);
                for (int i = 1; i < 5; i++) play(PAD, note(CHORDS[chord][i]), .050, -.6 + .3 * i);
                if (chord == 14) for (int i = 0; i < 5; i++) play(BELL, note(CHORDS[chord][i] + 12), .13, -.5 + .25 * i);
            }
            // Eighths, and sixteenths in the dance
            step += dt * pace * (1 + .55 * up) / 60 * (up > .35 ? 4 : 2);
            if (step >= 1) {
                step -= 1;
                count++;
                boolean strong = count % 4 == 0;
                if (random.nextDouble() < (up > .35 ? .92 : strong ? .62 : .20)) {
                    if (up > .35) {
                        int way = WAY[count % 8];
                        play(BELL, note(CHORDS[chord][1 + way % 4] + (way == 4 ? 24 : 12)), .075 + .075 * up * (strong ? 1 : .6), .7 * Math.sin(count * .4));
                    } else {
                        // Mostly to a neighbor, now and then a leap, and never far away
                        walk = Math.clamp(walk + (int) (random.nextDouble() * 5) - 2 + (walk < 5 ? 1 : walk > 12 ? -1 : 0), 3, 15);
                        play(BELL, note(SCALE[walk]), .075 + .045 * random.nextDouble() + (strong ? .02 : 0), random.nextDouble() * 1.2 - .6);
                    }
                }
                if (crush > .25 && seenDrops > 0) play(BIT, note(CHORDS[chord][1 + count % 4] + 24), .016, count % 2 == 0 ? -.8 : .8);
            }
            if (drops != seenDrops) { seenDrops = drops; plip = 0; plipF = 520; }
            if (touches != seenTouches) {
                seenTouches = touches; plip = 0; plipF = 700 + 500 * random.nextDouble();
                play(BELL, note(SCALE[6 + (int) (random.nextDouble() * 8)]), .10, random.nextDouble() - .5);
            }
            if (comets != seenComets) { seenComets = comets; run = 12; }
            runWait -= dt;
            if (run > 0 && runWait <= 0) {
                run--;
                runWait = .05 + .012 * (12 - run) * (12 - run) / 8;
                play(BELL, note(SCALE[5 + run]) * 2, .020 + .0035 * run, .08 * run - .5);
            }
        }

        @Override public void run() {
            byte[] bytes = new byte[1024 * 4];
            double dt = 1.0 / RATE;
            line.start();
            while (true) {
                for (int i = 0; i < 1024; i++) {
                    if (i % 64 == 0) {
                        deep += (breath - deep) * .010; up += (awake - up) * .008; crush += (bare - crush) * .006;
                        bend = 1 - .055 * crush;
                        compose(64 * dt);
                    }
                    now += ((on ? 1 : 0) - now) * .00004;
                    double left = 0, right = 0, dryLeft = 0, dryRight = 0;
                    for (Voice v : voices) {
                        if (!v.on) continue;
                        double by = v.f * bend * dt, x, much = v.loud;
                        v.age += dt;
                        if (v.held >= 0) v.held += dt;
                        switch (v.kind) {
                            case PAD -> {
                                v.a += by * 1.0016; v.b += by * .9985;
                                x = wave(v.a) + wave(v.b) + (.10 + .34 * deep) * (wave(v.a * 2) + wave(v.b * 2)) + .22 * deep * deep * (wave(v.a * 3) + wave(v.b * 3));
                                much *= Math.min(1, v.age / 2.4) * (.55 + .45 * deep) * (v.held < 0 ? 1 : Math.max(0, 1 - v.held / 3.8)) * (1 + .5 * up);
                                v.on = v.held < 3.8;
                            }
                            case BASS -> {
                                v.a += by;
                                x = wave(v.a) + .22 * wave(v.a * 2);
                                much *= Math.min(1, v.age / .9) * (.6 + .4 * deep) * (v.held < 0 ? 1 : Math.max(0, 1 - v.held / 2.5));
                                v.on = v.held < 2.5;
                            }
                            case BELL -> {
                                v.a += by; v.b += by * 3; v.c += by * 5.4;
                                double ring = Math.exp(-v.age * (1.1 + v.f * .0011)), strike = Math.exp(-v.age * 14);
                                x = wave(v.a + (.05 * ring + .16 * strike) * wave(v.b)) * ring + .12 * strike * wave(v.c);
                                much *= Math.min(1, v.age * 350);
                                v.on = ring > .002;
                            }
                            default -> {
                                v.a += by;
                                x = v.a - Math.floor(v.a) < .25 ? 1 : -.4;
                                much *= Math.exp(-v.age * 11) * Math.min(1, v.age * 900);
                                v.on = v.age < .6;
                            }
                        }
                        left += x * much * v.left; right += x * much * v.right;
                    }
                    // The sea: noise through filters that open as one breathes in
                    double open = .008 + .060 * deep, loud = .10 + .30 * deep;
                    for (int k = 0; k < 2; k++) { sea[k] += (random.nextFloat() * 2 - 1 - sea[k]) * open; sea[k + 2] += (sea[k] - sea[k + 2]) * open; }
                    dryLeft += sea[2] * loud; dryRight += sea[3] * loud;
                    // Rockets, soft and from far away
                    if (booms != seenBooms) { seenBooms = booms; boom = 1; }
                    if (boom > .001) {
                        double hiss = random.nextFloat() * 2 - 1;
                        boom *= .99990; thud += (hiss - thud) * .012;
                        dryLeft += thud * boom * boom * .85; dryRight += thud * boom * boom * .85;
                    }
                    // The heart
                    beat += dt * pace / 60 * (1 + .35 * up);
                    beat -= Math.floor(beat);
                    for (int k = 0; k < 2; k++) {
                        double sec = (beat - .30 * k) * 60 / pace;
                        if (sec > 0 && sec < .5) {
                            double x = wave(48 * sec + .5 * (1 - Math.exp(-sec * 30))) * Math.exp(-sec * 15) * Math.min(1, sec * 150) * (k > 0 ? .6 : 1) * (.045 + .11 * up);
                            dryLeft += x; dryRight += x;
                        }
                    }
                    if (plip < .6) {
                        plip += dt;
                        double x = wave(plipF * (plip + 5.7 * plip * plip)) * Math.exp(-plip * 17) * Math.min(1, plip * 400) * .30;
                        left += x; right += x;
                    }
                    // The place: eight delays that feed each other
                    double sum = 0;
                    double[] out = new double[8];
                    for (int k = 0; k < 8; k++) sum += out[k] = delay[k][at[k]];
                    for (int k = 0; k < 8; k++) {
                        soft[k] += (out[k] - sum * .25 - soft[k]) * .42;
                        delay[k][at[k]] = (k % 2 == 0 ? left : right) * .42 + soft[k] * .885;
                        at[k] = (at[k] + 1) % LENGTHS[k];
                    }
                    int l = (int) (32000 * Math.tanh((left * .75 + (out[0] - out[2] + out[4] - out[6]) * .5 + dryLeft) * 1.25 * now));
                    int r = (int) (32000 * Math.tanh((right * .75 + (out[1] - out[3] + out[5] - out[7]) * .5 + dryRight) * 1.25 * now));
                    bytes[4 * i] = (byte) l; bytes[4 * i + 1] = (byte) (l >> 8); bytes[4 * i + 2] = (byte) r; bytes[4 * i + 3] = (byte) (r >> 8);
                }
                line.write(bytes, 0, bytes.length);
            }
        }
    }
}
