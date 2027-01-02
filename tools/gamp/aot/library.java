//// reflect NewYear
//// reflect Hello
//// reflect com.sun.javafx.tk.quantum.QuantumToolkit
//// reflect com.sun.glass.ui.monocle.MonoclePlatformFactory
//// reflect com.sun.glass.ui.monocle.GampPlatformFactory
//// reflect com.sun.prism.es2.ES2Pipeline getInstance
//// reflect com.sun.prism.es2.MonocleGLFactory
//// reflect com.sun.prism.GraphicsPipeline getPipeline getFontFactory
//// reflect com.sun.prism.shader.* loadShader
//// reflect com.sun.javafx.font.TypecastFactory getFactory
//// reflect com.sun.javafx.font.freetype.FTFactory getFactory
//// reflect com.sun.scenario.effect.impl.prism.PrRenderer createRenderer
//// reflect com.sun.scenario.effect.impl.prism.Pr* <init>
//// reflect com.sun.scenario.effect.impl.prism.ps.PPSRenderer createRenderer
//// reflect com.sun.scenario.effect.impl.prism.ps.PPS* <init>
//// reflect com.sun.scenario.effect.impl.es2.ES2ShaderSource
//// reflect com.sun.scenario.effect.impl.prism.sw.PSWRenderer createRenderer createJSWInstance
//// reflect com.sun.scenario.effect.impl.sw.java.JSWRendererDelegate
//// reflect com.sun.scenario.effect.impl.sw.java.JSW* <init>
//// reflect com.sun.javafx.font.freetype.FT_Matrix
//// reflect com.sun.javafx.font.freetype.FT_Bitmap
//// reflect com.sun.javafx.font.freetype.FT_Glyph_Metrics
//// reflect com.sun.javafx.font.freetype.FT_GlyphSlotRec
//// reflect com.sun.javafx.font.freetype.PangoGlyphString
//// reflect com.sun.javafx.font.FontConfigManager.FontConfigFont
//// reflect com.sun.javafx.font.FontConfigManager.FcCompFont
//// reflect com.sun.javafx.geom.Path2D <init>
//// reflect java.util.HashMap put get containsKey
//// reflect java.util.ArrayList <init> add
//// reflect java.lang.String toLowerCase
//// reflect java.io.InputStream read skip
//// reflect java.io.IOException <init>
//// reflect java.lang.OutOfMemoryError <init>
//// reflect com.sun.javafx.iio.jpeg.JPEGImageLoader setInputAttributes setOutputAttributes updateImageProgress emitWarning
//// resource com/sun/javafx/scene/control/skin/modena
//// resource com/sun/prism/es2/glsl
//// resource com/sun/scenario/effect/impl/es2/glsl
//// resource memories
//// blocking com.sun.glass.ui.monocle.GampNative open waitEvents swapBuffers
//// patch com/sun/glass/utils/NativeLibLoader
public static synchronized void loadLibrary(String name) {
    if (!loaded.add(name)) return;
    String dir = System.getProperty("java.library.path");
    System.load((dir != null ? dir + "/" : System.getenv("LD_LIBRARY_PATH") != null ? "" : System.programDirectory() + "/lib/") + System.mapLibraryName(name));
}
public static synchronized void loadLibrary(String name, List<String> dependencies) { loadLibrary(name); }
//// patch com/sun/javafx/util/ModuleHelper
public static Object getModule(Class<?> c) { return null; }
public static void addReads(Object a, Object b) {}
public static void addExports(Object a, String p, Object b) {}
//// patch javafx/application/Application
    public static void launch(String... args) {  // (the class that calls this is the one that was started: programs by ftlc have no list of callers)
        String main = System.getProperty("sun.java.command", "").split(" ")[0];
        try { launch(Class.forName(main).asSubclass(Application.class), args); } catch (ClassNotFoundException e) { throw new RuntimeException("Error: unable to determine Application class"); }
    }
//// patch com/sun/javafx/application/PlatformImpl
private static void initFXCanvas() {}
//// reflect com.sun.javafx.scene.control.skin.Utils getResource
//// resource com/sun/javafx/tk/quantum/QuantumMessagesBundle.properties
//// resource com/sun/javafx/scene/control/skin/resources/controls.properties
//// resource com/sun/javafx/scene/control/skin/resources/controls-nt.properties
//// resource com/sun/glass/ui/monocle
//// reflect java.nio.ByteBuffer order
//// reflect java.nio.ByteOrder nativeOrder
