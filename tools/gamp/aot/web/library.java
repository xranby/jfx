//// reflect com.sun.javafx.font.OutlineFactory getFactory
//// patch com/sun/javafx/font/PrismFontFactory
private static String getNativeFactoryName() { return "com.sun.javafx.font.OutlineFactory"; }
//// javax/sound/sampled/SourceDataLine
package javax.sound.sampled;
public class SourceDataLine implements AutoCloseable {
    private static native boolean open0(int rate, int bytes);
    private static native int room0();
    private static native void pause0(boolean on);
    private static native void flush0();
    private static native void write0(byte[] b, int off, int n);
    private int size;
    public void open(AudioFormat f, int bytes) throws LineUnavailableException { if (!open0(f.rate, bytes)) throw new LineUnavailableException("no sound"); size = bytes; }
    public int getBufferSize() { return size; }
    public int available() { return room0(); }
    public void start() { pause0(false); }
    public void stop() { pause0(true); }
    public void flush() { flush0(); }
    public void drain() { while (room0() < size) nap(); }
    private static void nap() { try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    public int write(byte[] b, int off, int n) {
        for (int k = 0; k < n; ) {
            int m = Math.min(n - k, room0() & ~3);
            if (m <= 0) { if (Thread.currentThread().isInterrupted()) return k; nap(); continue; }
            write0(b, off + k, m);
            k += m;
        }
        return n;
    }
    public void close() { pause0(true); }
}
//// patch com/sun/javafx/application/HostServicesDelegate
public static HostServicesDelegate getInstance(final Application app) {
    return new HostServicesDelegate() {
        @Override public String getCodeBase() { return ""; }
        @Override public String getDocumentBase() { return ""; }
        @Override public void showDocument(String uri) { open0(uri); }
    };
}
private static native void open0(String uri);
