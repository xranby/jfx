#!/bin/sh
# web.sh [NewYear|Hello|FILE.java] [-o DIR]: OpenJFX and an application as a web page: all Java, and gamp for window, input
# and graphics, compiled ahead of time to one WebAssembly module, by ftlc alone. DIR can be given to any web server:
#   python3 -m http.server -d build/gamp/web
#
#   GAMP             gamp's source folder       (default: ~/gamp), with its web examples built: preset release-ftlc
#   FTLC_WASM        ftlc for WebAssembly with its java plugin (default: made by $GAMP/scripts/bootstrap-ftlc-wasm.sh --java)
#   JAVA_BASE        OpenJDK's source: .../src/java.base/share/classes
#   JNI_INCLUDE      where jni.h is             (default: that of the JDK in JDK_HOME or JAVA_HOME, or of javac)
#   SANS, SANS_BOLD  TrueType fonts for the page (default: Noto Sans of this computer, else gamp's FreeSans)
#   FTLC_OPTIONS     (default: -O2)
#
# Needs "build.sh java" to have run, as build.sh beside this does. The page wants a browser with JavaScript Promise
# Integration, which is how Java's threads take turns in it: Chrome and Edge from 137.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); m=$root/modules
app=NewYear; out=$root/build/gamp/web
while [ $# -gt 0 ]; do case $1 in -o) out=$2; shift ;; *) app=$1 ;; esac; shift; done
case $app in *.java) main=$app; name=$(basename "$app" .java) ;; *) main=$here/${app}App.java; name=$app ;; esac
gamp=${GAMP:-$HOME/gamp}; java=$gamp/ftlc/plugins/java
if [ -z "${FTLC_WASM:-}" ]; then "$gamp/scripts/bootstrap-ftlc-wasm.sh" --java; FTLC_WASM=$gamp/ftlc/build/cross/wasm32/ftlc-java; fi
jdk=${JDK_HOME:-${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}}; jni=${JNI_INCLUDE:-$jdk/include}
version=$(ls -t "$gamp"/build/*/src/Version.cpp 2>/dev/null | head -1)
for need in "$main" "$jni/jni.h" "${version:-$gamp/build/release-ftlc/src/Version.cpp}" "${JAVA_BASE:?names the folder with the source of java.base}" \
            "$m/javafx.graphics/build/gensrc/jsl-prism"; do
    [ -e "$need" ] || { echo "web.sh: there is no $need"; exit 1; }
done

# The Java side: what is in web takes the place of the sound card.
FTLC_JAVA_PATH=$here/web:$root/tools/gamp/test
for x in base graphics controls; do FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$m/javafx.$x/src/main/java:$m/javafx.$x/src/main/resources; done
for x in base/build/gensrc/java graphics/build/gensrc/jsl-decora graphics/build/gensrc/jsl-prism graphics/build/gensrc/antlr \
         graphics/build/classes/java/main/javafx.graphics controls/build/classes/java/main/javafx.controls; do FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$m/javafx.$x; done
native=$m/javafx.graphics/src/main/native
natives="$native-glass/monocle/gamp/GampNative.cpp $native-glass/monocle/gamp/CurveText.cpp $native-glass/monocle/gamp/Typecast.cpp $here/web/gamp_web.cpp $native-prism-es2/GLContext.c
    $native-prism-es2/GLFactory.c $native-prism-es2/GLPixelFormat.c $native-prism-es2/monocle/MonocleGLFactory.c"
export FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$JAVA_BASE FTLC_JAVA_LIBRARY=$here/web/library.java:$here/library.java
FTLC_JAVA_NATIVE=$(echo $natives | tr ' ' ':'); export FTLC_JAVA_NATIVE

# gamp and what it stands on, as its web examples have them. The system's headers of SDL2 and OpenGL ES, but not its C library's.
sources="$gamp/web/ftlc_web.cpp $version"
for x in base_codec basic_types byte_stream cpuid debug environment file_util io_util string_cfmt os_support utf_common utf_utf8_dfa_decode unix/user_info; do sources="$sources $gamp/jaulib/src/$x.cpp"; done
for x in cff/charstring cff/stdstrings cff/t2interpreter ot/table/cff ot/table/cmap ot/table/glyf ot/table/glyfcompdesc ot/table/post; do sources="$sources $gamp/typecast2/src/typecast2/$x.cpp"; done
for x in gamp gamp_av_base gamp_console gamp_graph gamp_sdl2 gamp_wt gamp_gl gamp_sdl2_gl; do sources="$sources $gamp/src/$x.cpp"; done
system=$root/build/gamp/web-include; mkdir -p "$system" "$out/fonts" "$out/licenses"
for x in EGL GL GLES2 GLES3 KHR SDL2 X11; do ln -sfn /usr/include/$x "$system/$x"; done
sdl=$(for x in /usr/include/*-linux-gnu; do [ ! -d "$x/SDL2" ] || echo "-idirafter $x"; done)

# shellcheck disable=SC2086
"$FTLC_WASM" ${FTLC_OPTIONS:--O2} -w -Wl,--export=__stack_pointer -DNDEBUG -D_GNU_SOURCE -D__EMSCRIPTEN__ -DFTLC_JAVA -DIS_EGLFB -DLINUX \
    "-fmacro-prefix-map=$gamp/=/" "-fmacro-prefix-map=$root/=/" -include "$gamp/web/include/ftlc_web.h" -include "$java/ftlc_jni.h" \
    -I"$jni" -I"$jni/linux" -I"$m/javafx.graphics/build/gensrc/headers/javafx.graphics" -I"$native-prism-es2" -I"$native-prism-es2/monocle" \
    -I"$gamp/web/include" -I"$system" -I"$gamp/jaulib/include" -I"$gamp/typecast2/include" -I"$gamp/include" -I"$gamp/ports/glutess2/include" \
    -I"$(dirname "$version")" $sdl $natives $sources "$main" -o "$out/$name.wasm"

# OpenJFX's compiled style sheets have the name of the folder they were made in: that is nobody's business. It stays as long.
LC_ALL=C sed -i "s#$root/#$(printf '%s' "$root/" | sed 's/./\//g')#g" "$out/$name.wasm"

# The fonts, with their licenses
noto=/usr/share/fonts/truetype/noto free=$gamp/resources/fonts/freefont lato=/usr/share/fonts/truetype/lato/Lato-Light.ttf
if [ -z "${SANS:-}" ]; then
    if [ -e $noto/NotoSans-Regular.ttf ] && [ -e $noto/NotoSans-Bold.ttf ]; then
        SANS=$noto/NotoSans-Regular.ttf SANS_BOLD=$noto/NotoSans-Bold.ttf
        cp /usr/share/doc/fonts-noto-core/copyright "$out/licenses/noto.txt" 2>/dev/null || echo "web.sh: add the license of Noto Sans to $out/licenses"
    else
        SANS=$free/FreeSans.ttf SANS_BOLD=$free/FreeSansBold.ttf; cp "$free/COPYING" "$out/licenses/freefont.txt"
    fi
fi
cp "$SANS" "$out/fonts/sans.ttf"; cp "${SANS_BOLD:-$SANS}" "$out/fonts/sans-bold.ttf"
if [ -e $lato ]; then
    cp $lato "$out/fonts/lato-light.ttf"; cp /usr/share/doc/fonts-lato/copyright "$out/licenses/lato.txt" 2>/dev/null || echo "web.sh: add the license of Lato to $out/licenses"
fi
# As OpenJFX has them for embedded devices
for family in sans serif monospace; do for style in regular bold italic bolditalic; do
    case $style in bold*) file=sans-bold.ttf face="Sans Bold" ;; *) file=sans.ttf face="Sans Regular" ;; esac
    printf '%s.%s.0.font=%s\n%s.%s.0.file=%s\n' $family $style "$face" $family $style $file
done; done > "$out/fonts/logicalfonts.properties"
{ echo maxFont=3; n=0
  for x in "Sans|Sans Regular|sans.ttf" "Sans|Sans Bold|sans-bold.ttf" "Lato Light|Lato Light|lato-light.ttf"; do
      echo "family.$n=${x%%|*}"; y=${x#*|}; echo "font.$n=${y%%|*}"; echo "file.$n=${y#*|}"; n=$((n + 1))
  done; } > "$out/fonts/allfonts.properties"
cp "$root/LICENSE" "$out/licenses/openjfx.txt"; cp "$gamp/COPYING" "$out/licenses/gamp.txt"; cp "$gamp/jaulib/COPYING" "$out/licenses/jaulib.txt"; cp "$gamp/typecast2/COPYING" "$out/licenses/typecast2.txt"; cp "$gamp/ftlc/LICENSE" "$out/licenses/ftlc.txt"

{ echo '<!doctype html><meta charset="utf-8"><title>Licenses</title><ul>'
  for x in "$out"/licenses/*.txt; do x=${x##*/}; echo "<li><a href=\"$x\">${x%.txt}</a>"; done
  commit() { git -C "$1" rev-parse HEAD 2>/dev/null || echo "$2"; }
  # The last commit of OpenJDK's own: what the ftlc branch has after it is not in java.base.
  jdk=$(git -C "$JAVA_BASE" log --grep='^[0-9]\{7\}:' -1 --format=%H 2>/dev/null || true)
  echo "</ul><p>The source of what is in these pages:"
  echo "<a href=\"https://github.com/xranby/jfx/tree/$(commit "$root" jfx25-gamp)\">OpenJFX and the applications, with tools/gamp/aot/web.sh that makes the pages</a>,"
  echo "<a href=\"https://github.com/openjdk/jdk25u/tree/${jdk:-master}/src/java.base/share/classes\">OpenJDK's java.base</a>, under the same license as OpenJFX (GPL 2 with the Classpath Exception),"
  echo "<a href=\"https://github.com/xranby/gamp/tree/$(commit "$gamp" ftlc-build)\">gamp</a> and"
  echo "<a href=\"https://github.com/xranby/ftlc/tree/$(commit "$gamp/ftlc" ftlc-gamp-build)\">ftlc with its java plugin</a>."
} > "$out/licenses/index.html"

{ echo "globalThis.FTLC_FILES = {"; for x in "$out"/fonts/*; do x=${x##*/}; echo "  \"fonts/$x\": \"fonts/$x\","; done; echo "};"
  cat "$java/ftlc_java.js" "$gamp/web/ftlc_web.js"; } > "$out/$name.js"
title=$([ "$name" = NewYear ] && echo "Happy New Year" || echo "$name")
sed "s/@NAME@/$name/g; s/@TITLE@/$title/g" "$here/web/page.html" > "$out/$name.html"
ls -l "$out/$name.wasm" | awk '{ print $5, $NF }'
