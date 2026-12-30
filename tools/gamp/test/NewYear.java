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
 * really is. M is for the music, F for the whole display.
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
    static final double SOFT = Double.parseDouble(System.getProperty("soft", "3"));
    final SubScene pool = new SubScene(new Group(), 100, 100);
    final Group water = new Group(), words = new Group(), tour = new Group();
    final Image[] fireflies = {sprite(Color.web("#b8ff61")), sprite(Color.web("#ffc757")), sprite(Color.web("#ffd98f")), sprite(Color.web("#c9dcff"))};

    double time, story, touring, gather, live, in, dance, whirl, beside;
    double drop = 1000, comet = 1000, cranes = 1000, wind = 1000, dropX, dropZ;
    int comets, drops = 1, unfolded;
    double intro;
    static final double LEAVES_AT = 25.5, INTRO = 29;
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
        eyeX = close * Math.sin(about); eyeZ = close * Math.cos(about);
        turn = -about;
        pitch = mix(Math.atan2(.86 + .10 * gather - eyeY, close) + .47 * smooth(1.4, 4.6, intro) * (1 - smooth(LEAVES_AT - .5, INTRO + 1.5, intro)), .62, up);
        for (Pond p : new Pond[] {pond, mirror}) p.look();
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
        Pond(boolean mirrored) {
            for (MeshView leaf : leaves(mirrored)) things.getChildren().add(leaf);
            for (Lotus l : lotuses) {
                MeshView v = new MeshView(l.mesh);
                v.setMaterial(l.material);
                v.setCullFace(mirrored ? CullFace.FRONT : CullFace.BACK);
                v.setTranslateX(l.x); v.setTranslateZ(-l.z);
                v.setScaleX(1);
                things.getChildren().add(v);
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
            double fine = this == pond ? 2 : 1 / SOFT * 1.5;
            if (scene.getWidth() != wide * fine) scene.setWidth(wide * fine);
            if (scene.getHeight() != high * fine) scene.setHeight(high * fine);
            scene.getTransforms().setAll(new Scale(1 / fine, 1 / fine));
        }
        void light(double dawn) {
            ambient.setColor(mix(Color.color(.50, .52, .68), Color.color(.72, .56, .56), dawn));
            heart.setColor(mix(Color.color(.55, .30, .16), Color.color(1, .66, .38), in));
            above.setColor(mix(Color.color(.44, .50, .68), Color.color(.42, .30, .32), dawn));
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
    final Lotus[] lotuses = {new Lotus(0, 0, 1, 0, 4, 9), new Lotus(-2.55, -2.6, .62, 1.3, 4, 5), new Lotus(3.05, -4, .70, 2.7, 4, 5)};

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
        for (int i = 0; i < LIGHTS; i++) {
            // Of some places the one that is farthest from all others.
            double[] best = null;
            double most = -1;
            for (int k = 0; k < 8 && !ink.isEmpty(); k++) {
                double[] p = ink.get(random.nextInt(ink.size()));
                double x = (p[0] + random.nextDouble() - w / 2.0) * scale, y = (middle - p[1] - random.nextDouble()) * scale, near = 1e9;
                for (double[] g : goals) near = Math.min(near, (g[0] - x) * (g[0] - x) + (g[1] - y) * (g[1] - y));
                if (near > most) { most = near; best = new double[] {x, y}; }
            }
            goals.add(best != null ? best : new double[2]);
        }
        return goals;
    }

    void dot(GraphicsContext g, Image image, double x, double y, double size, double alpha) {
        if (alpha < .01 || x < -40 || y < -40 || x > wide + 40 || y > high + 40) return;
        g.setGlobalAlpha(Math.min(1, alpha));
        g.drawImage(image, x - size / 2, y - size / 2, size, size);
    }

    void lights(GraphicsContext g, GraphicsContext low) {
        boolean named = intro < LEAVES_AT + 1.7;
        double there = introduced();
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
            boolean bare = live == 0 && unreal(Math.hypot(x - dropX, z - dropZ) + y * .7) > .5;
            boolean seen = project(x, y, z);
            double px = at[0], py = at[1], size = unit * mix((.050 + .045 * a) / Math.max(at[2] * .40, .3), mix(.036, .028, Math.max(live, n)), near);
            if (n > 0) {
                double swirl = n * (1 - n) * unit;
                px = mix(seen ? px : wide / 2, wide / 2 + unit * nameX[i], n) + swirl * .9 * Math.sin(5 * n + a * 6.3);
                py = mix(seen ? py : high / 2, high / 2 - unit * (nameY[i] + LETTERS_Y), n) + swirl * .6 * Math.cos(4 * n + b * 6.3);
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
        if (cranes < 26 && touring < .9) for (GraphicsContext to : new GraphicsContext[] {g, low}) for (int i = 0; i < 7; i++) {
            double k = (i + 1) / 2, side = i % 2 == 0 ? -1 : 1, own = i * 1.7, t = cranes;
            double x = -9.5 + .80 * t - .95 * k + .12 * Math.sin(t * .5 + own), y = 2.05 + .30 * Math.sin(t * .16) + .13 * Math.sin(t * .7 + own) + .05 * k, z = -6.2 + side * .85 * k;
            double glide = smooth(-.2, .7, Math.sin(t * .62 - .35 * k)), phase = t * 5.2 - .7 * k + own * .15, much = mix(.52, .05, glide), mirrored = to == g ? 1 : -1;
            to.setGlobalAlpha((to == g ? 1 : .5) * smooth(0, 2, t) * (1 - smooth(22, 26, t)) * (1 - touring));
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

    final Group naming = new Group(), maker = new Group(), from = new Group();
    final Text[] big = new Text[4], bones = new Text[4], word = new Text[4], more = new Text[4];
    final Rectangle dark = new Rectangle();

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
        Path sign = new Path(umbrella.getElements().stream().map(NewYear::copy).toList());
        sign.setFill(GOLD); sign.setStroke(GOLD); sign.setStrokeWidth(.08);
        sign.getTransforms().addAll(new Translate(0, 298), new Rotate(-14), new Scale(20, 20));
        Text jausoft = middle("J a u s o f t", 64, GOLD, 0, 408);
        maker.getChildren().addAll(sign, middle("created by", 22, Color.web("#ffffffcc"), 0, 346), jausoft, middle("Göthel Software", 23, Color.WHITE, 0, 452),
                middle("https://jausoft.com/cgit/gamp.git/about/", 21, TEAL, 0, 492));
        // Whom the greeting is from, and for whom
        from.getChildren().addAll(middle("greetings sparked by", 22, Color.WHITE, 0, 314), middle("Xerxes Rånby", 56, GOLD, 0, 374),
                middle("with assistance from the digital awareness of Claude", 23, Color.WHITE, 0, 418), middle("for humanity and all sentient forms of awareness", 33, TEAL, 0, 482));
        naming.getChildren().addAll(maker, from);
        naming.setLayoutX(WIDTH / 2); naming.setLayoutY(HEIGHT / 2 - LETTERS_Y * 400);
        naming.setMouseTransparent(true);
        dark.setMouseTransparent(true);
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
        maker.setOpacity(1 - smooth(17.6, 18.5, t));
        double[] begins = {18.4, 18.8, 19.9, 21.3};
        for (int i = 0; i < 4; i++) {
            double k = smooth(begins[i], begins[i] + 1.2, t);
            from.getChildren().get(i).setOpacity(k);
            from.getChildren().get(i).setTranslateY(12 * (1 - k));
        }
        for (int i = 0; i < maker.getChildren().size(); i++) {
            double k = smooth(12.6 + .3 * i, 13.8 + .3 * i, t);
            maker.getChildren().get(i).setOpacity(k);
            maker.getChildren().get(i).setTranslateY(12 * (1 - k));
        }
    }

    final VBox facts = new VBox(6);
    final Rectangle frame = new Rectangle();
    void facts() {
        double seen = smooth(.25, .8, drop) * (1 - smooth(4.6, 6.2, drop)) * (1 - touring);
        facts.setOpacity(seen);
        frame.setVisible(seen > 0);
        frame.setOpacity(seen * .8);
        if (seen <= 0) return;
        int faces = 0;
        for (Lotus l : lotuses) faces += l.faces();
        String[][] all = {
            {"javafx.scene.shape.MeshView", "3 flowers = " + faces + " triangles", "fireflies = " + LIGHTS + " pictures", "water = javafx DisplacementMap", "sky = Canvas, 480 x 300", "you = real"},
            {"gamp::graph::OutlineShape", "letter = .moveTo().quadTo().closePath()", "curve = 1 triangle, 1 question", "size = any", "native code = ftlc", "this breath = real"},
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
        new Verse("Breathe in", "Breathe out", 6, "javafx.stage.Stage   in gamp::wt::Window"),
        new Verse("Let the shoulders fall", "Let the light in", 7, "PointLight   by gamp's OpenGL ES"),
        new Verse("This breath", "has never happened before", 8, "AnimationTimer   keeps the time"),
        new Verse("Every petal you see", "is being bent right now", 10, "TriangleMesh   bent as you watch"),
        new Verse("Nothing to finish", "Nothing to begin", 10, "gamp::graph::OutlineShape   draws these letters"),
        new Verse("Only this", "and this", 10, "gamp::wt::event   feels your touch"),
        new Verse("", "", 13, "2027 x drawImage"),
        new Verse("Happy New Year", null, 12, "JavaFX on gamp, by ftlc"),
        new Verse("May it be kind to you", "and you to it", 12, "gamp   on a desktop, or on a bare console"),
        new Verse("Thank you", "for being here", 13, "gamp, noun: a large umbrella. There is room beneath it."),
    };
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
        Verse verse = VERSES[(int) b];
        boolean whole = verse.below == null;
        int half = whole || t < .5 ? 0 : 1, id = (int) b * 2 + half;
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
        double calm = (1 - touring) * smooth(LEAVES_AT, LEAVES_AT + 1.5, intro);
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
        static final String[][] MOMENTS = {
            m("1998", "Java meets OpenGL", "Sven Göthel writes GL4Java, his diploma thesis:", "native 3D graphics for Java programs."),
            m("2007", "An early JavaFX", "At Sun Microsystems he works on an experimental JavaFX, drawn by the", "graphics hardware. Its windows live on in JOGL, and then in JogAmp."),
            m("December 2008", "JavaFX 1.0", "Rich pictures for Java, at first", "with a script language of its own."),
            m("2011", "Open, and with curves", "JavaFX 2 is all Java, and becomes open source. Rami Santina describes", "NURBS curves on the GPU: JogAmp draws its letters that way since."),
            m("February 2023", "Java on bare metal", "Sven wishes for a new start of Java on the desktop, and on devices without", "one. Xerxes Rånby shows it on a Raspberry Pi 4, with no windows below it."),
            m("10 May 2024", "gamp begins", "What JogAmp does for Java, in C++", "and for WebAssembly."),
            m("29 December 2026", "ftlc compiles Java", "The Faster Than Light Compiler builds OpenJDK 25,", "and is the JIT compiler inside it."),
            m("30 December 2026", "The circle closes", "JavaFX runs on gamp: its windows, keys, touch and the curves of this text.", "It took almost twenty years, and many friends."),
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
    final Text hint = text("H   the story behind it        D   what it really is        M   music        F   whole display        I   intro", 18, Color.web("#ffffffcc"));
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
        if (intro < LEAVES_AT && e.getCode() != KeyCode.M && e.getCode() != KeyCode.F) {
            intro = LEAVES_AT;
            if (e.getCode() != KeyCode.H) { e.consume(); return; }
        }
        hinted = Math.max(hinted, 5);
        boolean writing = root.getScene().getFocusOwner() instanceof TextInputControl;
        switch (e.getCode()) {
            case ESCAPE -> { if (writing) root.requestFocus(); else if (onTour) tour(false); else Platform.exit(); }
            case UP, DOWN -> { if (onTour) pages[page].change(e.getCode() == KeyCode.UP ? 1 : -1); }
            case LEFT, RIGHT -> { if (writing) return; turn(e.getCode() == KeyCode.LEFT ? -1 : 1); }
            case H -> { if (writing) return; tour(!onTour); }
            case D -> { if (writing) return; letFall(); }
            case I -> { if (writing) return; if (!onTour) { intro = story = 0; unfolded = 0; } }
            case M -> { if (writing) return; if (music != null) music.on = !music.on; }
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
        if (at.test(3.16) || at.test(9.28)) letFall();
        if (at.test(4.02) || at.test(7.45)) cranes = 0;
        if (at.test(7.90) || at.test(4.75)) wind = 0;
        for (int i = 0; i < VERSES.length; i++) if (at.test(i + .12)) rings.add(new double[] {0, 0, .5, .5});
    }

    void update(double dt) {
        time += dt;
        turned += dt;
        intro += dt;
        boolean introducing = intro < LEAVES_AT;
        if (!introducing) hinted = Math.max(0, hinted - dt);
        double before = verseAt(story);
        if (!onTour && !introducing) story += dt;
        double b = verseAt(story);
        if (!onTour && !introducing) events(before, b);
        touring = toward(touring, onTour ? 1 : 0, dt / 1.5);
        drop += dt; comet += dt; cranes += dt; wind += dt;
        if (drop >= 0 && drop < dt * 1.01) { rings.add(new double[] {dropX, dropZ, 0, 1.4}); if (music != null) music.drops++; }
        for (double[] ring : rings) ring[2] += dt;
        rings.removeIf(ring -> ring[2] > 7);
        while (rings.size() > 6) rings.remove(0);
        in = mix(breath(b), breath(time / BREATH), smooth(.3, .7, touring));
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
            if (introducing) {
                // It rises to the letters, and rests at the name of who made it.
                music.verse = intro < 2.4 ? 6.1 : intro < 4.9 ? 6.6 : intro < 8.4 ? 7.1 : intro < 11.9 ? 7.6 : intro < 14.8 ? 8.1 : intro < 18 ? 8.6 : intro < 21.5 ? 9.1 : 8.6;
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
        double scale = Math.min(wide / WIDTH, high / HEIGHT), dawn = .95 * smooth(.1, 1, gather) * (1 - .75 * touring), b = verseAt(story);
        unit = 400 * scale;
        boolean world = touring < 1;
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
        pool.setVisible(world);
        if (pool.getWidth() != Math.ceil(wide / SOFT)) pool.setWidth(Math.ceil(wide / SOFT));
        if (pool.getHeight() != Math.ceil(high / SOFT)) pool.setHeight(Math.ceil(high / SOFT));
        pond.scene.setVisible(world);
        if (world) {
            if (all || turns % 2 == 1) sky(under.getGraphicsContext2D(), true, dawn);
            if (shot0 || turns % 2 == 0) lotuses[0].bend(in);
            if (shot0 || turns == 1) lotuses[1].bend(.10 + .12 * in);
            if (shot0 || turns == 3) lotuses[2].bend(.30 + .25 * in);
            pond.light(dawn);
            mirror.light(dawn);
            waves();
            koi(fish.getGraphicsContext2D(), dawn);
        }
        heaven(far.getGraphicsContext2D(), fish.getGraphicsContext2D(), dawn, b);
        lights(canvas.getGraphicsContext2D(), fish.getGraphicsContext2D());
        petals(canvas.getGraphicsContext2D(), dawn);
        truth(canvas.getGraphicsContext2D());

        content.getTransforms().setAll(new Translate((wide - WIDTH * scale) / 2, (high - HEIGHT * scale) / 2), new Scale(scale, scale));
        say();
        facts();
        introduce();
        tour.setVisible(touring > 0);
        tour.setOpacity(smooth(.35, 1, touring));
        double a = smooth(0, .7, turned);
        holder.setOpacity(a);
        holder.setTranslateX(24 * (1 - a));
        hint.setOpacity(smooth(0, 2, hinted) * (1 - touring) * smooth(LEAVES_AT, LEAVES_AT + 1.5, intro));
        hint.setVisible(touring < .5 && intro > LEAVES_AT);
    }

    @Override public void start(Stage stage) {
        scatter();
        tour();
        for (int i = 0; i < 6; i++) facts.getChildren().add(text("", 21, i == 5 ? GOLD : Color.web("#73f2ff")));
        facts.relocate(48, 44);
        frame.setFill(null); frame.setStroke(GOLD); frame.getStrokeDashArray().addAll(6.0, 5.0);
        umbrella.setFill(GOLD); umbrella.setStroke(GOLD); umbrella.setStrokeWidth(.1); umbrella.getTransforms().addAll(new Rotate(-14), new Scale(9, 9));
        naming();
        content.getChildren().addAll(words, frame, facts, whisper, umbrella, naming, tour, hint);
        mirror.scene.setOpacity(.62);
        water.getChildren().addAll(under, mirror.scene, fish);
        water.getTransforms().add(new Scale(1 / SOFT, 1 / SOFT));
        // The effect works in the coordinates of its node: this one is small, and what is in it is made smaller.
        Group bent = new Group(water);
        bent.setEffect(new DisplacementMap(waves));
        pool.setRoot(bent);
        pool.getTransforms().add(new Scale(SOFT, SOFT));
        root.getChildren().addAll(sky, far, pool, pond.scene, canvas, content, dark);
        intro = "false".equals(System.getProperty("intro")) || System.getProperty("shot") != null ? 1000 : 0;
        for (Node n : root.getChildren()) n.setMouseTransparent(n != content);
        root.setFocusTraversable(true);
        root.setOnMousePressed(e -> { hinted = Math.max(hinted, 5); root.requestFocus(); touch(e.getX(), e.getY()); });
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
        if (shot == null && !Boolean.getBoolean("quiet")) music = Music.open();
        new AnimationTimer() {
            long last;
            int frames;
            @Override public void handle(long now) {
                if (shot == null) {
                    if (last != 0) update(Math.min(.1, (now - last) / 1e9));
                } else if (frames == 0) {
                    double end = Double.parseDouble(System.getProperty("time", "5"));
                    time = story = Math.max(0, end - 12);
                    if (System.getProperty("intro") != null) { time = story = intro = 0; end = Double.parseDouble(System.getProperty("intro")); }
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

    /** The music: nothing is recorded, it is made as the story goes, of sines and noise. gamp's NewYear2027 has the same. */
    static class Music extends Thread {
        static final int RATE = 44100, PAD = 0, BELL = 1, BASS = 2, BIT = 3;
        // What the story tells it
        volatile double verse, breath, awake, bare, pace = 66;
        volatile int drops, comets, touches;
        volatile boolean on = true;

        static class Voice { int kind; double f, loud, left, right, age, held = -1, a, b, c; boolean on; }
        final Voice[] voices = new Voice[56];
        final Random random = new Random(LIGHTS);
        final javax.sound.sampled.SourceDataLine line;
        double now, deep, up, bend = 1, crush, beat, step, plip = 10, plipF, runWait;
        final double[] sea = new double[4], soft = new double[8];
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
