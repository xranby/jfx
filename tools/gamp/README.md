# OpenJFX on gamp

OpenJFX 25 with its window, GL ES context, mouse, keys and fingers from
[gamp](https://github.com/xranby/gamp), which has them from SDL2, and with text drawn by gamp's
resolution independent NURBS curves. Fonts are read by [Typecast2](https://jausoft.com/cgit/typecast2.git/about/), which is in gamp. The native libraries are compiled by ftlc, for x86-64 and arm64, on
an x86-64 computer.

## Build

    FTLC=... FTLC_ARM64=... JAVA_HOME=(a JDK 21 to 24, for Gradle) JDK_HOME=(JDK 25) tools/gamp/build.sh

makes `build/gamp/javafx-gamp.jar`, with the libraries of both in it. gamp is expected in `~/gamp`, or `$GAMP`,
built by its `release-ftlc` and `release-ftlc-arm64` presets.

After a change to native code: `build.sh natives jar`, some seconds. After one to a few Java files:
`java.sh FILE.java... && build.sh jar`, some seconds too. `build.sh java` is what does all of Java, with Gradle.

On the Raspberry Pi itself it is the same, but for the compiler: building the first ftlc there with g++ takes more
memory than it has. `build.sh ftlc-arm64` on the PC makes `build/gamp/ftlc-arm64`, for the Pi to have as
`~/gamp/ftlc/build/bin/ftlc`. Then `natives.sh arm64` there, with these packages for its headers:

    libsdl2-dev libgles-dev libgl-dev libegl-dev libx11-dev libfreetype-dev libpango1.0-dev libfontconfig-dev

and the JNI headers of `build.sh java`, which is better run on the PC: copy `modules/javafx.graphics/build/gensrc`.
gamp is built there by its `release-ftlc` preset. The libraries are, byte for byte, those that the PC makes.

## Use

    java --enable-native-access=ALL-UNNAMED -cp javafx-gamp.jar:app.jar app.Main

The class with `main` must not extend `Application` itself, for Java then wants OpenJFX as a module: see
`test/Main.java`.

On a desktop it is a window that belongs to the application's first stage: it has the stage's size and title, and
the stage follows when it is resized, maximized or made full screen. With `gamp.geometry` it is a screen of that
size instead, as an embedded computer has. Without a desktop (no `DISPLAY` or `WAYLAND_DISPLAY`) it is the whole display, by KMS and
GBM: a stage that is to cover it needs `setFullScreen(true)` or its size. All windows of the application are inside, as this is OpenJFX's Monocle.

A Raspberry Pi with 64-bit Debian 13 needs these packages beside Java 25:

    libsdl2-2.0-0 libgles2 libegl1 libgbm1 libgl1-mesa-dri fontconfig

and for Arabic, Hebrew, Devanagari and the like, and for `.otf` fonts: `libfreetype6 libpangoft2-1.0-0`.

| property                | what for                                                                      |
|-------------------------|-------------------------------------------------------------------------------|
| `glass.platform`        | `gamp` is the default on Linux; `gtk` is OpenJFX's own, if it was built too    |
| `gamp.geometry`         | a screen of that size, such as `800x480`, and not the first stage's window     |
| `gamp.fullscreen`       | `true` covers the display on a desktop                                        |
| `gamp.pointer`          | `false` hides the mouse pointer, for a touchscreen; so does `GAMP_POINTER=hidden` in the environment |
| `gamp.title`            | of the window                                                                 |
| `gamp.dpi`, `gamp.scale`| 96 and 1: what OpenJFX is told of the display                                  |
| `gamp.font`             | `freetype` for fonts by FreeType and text by Pango, and not by Typecast2       |
| `gamp.text`             | `false` for text by bitmaps                                                   |
| `gamp.text.samples`     | `2` for less work for the GPU while much text moves, and edges less smooth    |
| `gamp.text.verbose`     | tells how each glyph is drawn                                                 |
| `prism.lcdtext`         | is `false` here                                                               |
| `prism.maxvram`         | is `128m` on arm64                                                            |

## Fonts

Typecast2 reads the outlines of TrueType fonts. The layout of text, with the font's kerning and ligatures, is in Java beside it: see
`TypecastFactory`. Pango and FreeType are not loaded for that. fontconfig still says which fonts there are, and has FreeType in itself.

They are asked, if they are installed, for what Typecast2 does not have yet: fonts with PostScript outlines (`.otf`), and text whose letters
change with their neighbours or go from right to left, such as Arabic, Hebrew and Devanagari. Without them such text is set letter by letter.

`test/Widths.java` tells how wide text is in all fonts, to be compared with `-Dgamp.font=freetype`.

## Input without a desktop

Keyboard, mouse, touchpad and touchscreen work for whoever has logged in on the console, by systemd's logind, and for
root and the group `input`. Control-Alt-Backspace ends the application, as Control-C does not reach the terminal then.

## Test

    java -cp build/gamp/javafx-gamp.jar:build/gamp/test Main Hello      # or Input, Zoom, Glyphs

`NewYear` is a greeting for 2027, with a tour that `H` starts: text and curves to play with, and a formula to type in that ftlc
compiles and Java calls. ftlc is found by `-Dftlc=FILE`, the environment variable `FTLC`, or on the `PATH`.

`SDL_VIDEODRIVER=offscreen` does without a window, and `-Dshot=FILE` has Hello write a picture and end.

## Without a JVM

`tools/gamp/aot/build.sh` compiles OpenJFX and an application ahead of time, with nothing but ftlc and FTLC AOT for
OpenJDK, which is its plugin `java`:

    JAVA_BASE=.../openjdk/src/java.base/share/classes tools/gamp/aot/build.sh NewYear     # or Hello, or a FILE.java
    build/gamp/aot/NewYear

The program is some 24 MB and has the libraries in `lib` beside it. Java's `-D` options go in `JAVA_OPTIONS`. What OpenJFX
finds by its name as it runs is in `tools/gamp/aot/library.java`; an application's own such classes go there too.

The same as a web page, with gamp for the window, WebGL 2 for the graphics, and neither a JVM nor a server that computes:

    JAVA_BASE=.../openjdk/src/java.base/share/classes tools/gamp/aot/web.sh NewYear       # or Hello, or a FILE.java
    python3 -m http.server -d build/gamp/web                                              # http://localhost:8000/NewYear.html

That is one WebAssembly module of 28 MB, 6 MB as a server sends it compressed, with the fonts beside it. It needs a browser with
JavaScript Promise Integration, such as Chrome or Edge from 137. What takes the place of the sound card is
in `tools/gamp/aot/web`. Java's `-D` options go after the address: `NewYear.html?intro=false&fps=true`. All threads share one processor, so
expect about half the pictures a second of the native program. Text is set from left to right, letter by letter; there are no files
but the fonts, no processes, no video, and no live compiling by ftlc in the demo.
