#!/bin/sh
# natives.sh x64|arm64 [LIBRARY...]: JavaFX's native libraries for gamp's platform, each compiled and
# linked by one ftlc command, into build/gamp/Linux/amd64 or build/gamp/Linux/aarch64.
#
# Gradle makes the JNI headers and the effects' C first: see tools/gamp/build.sh.
#
#   GAMP          gamp's source folder, with its ftlc, and its builds in dist
#   FTLC          the compiler for x64    (default: the one of $GAMP/ftlc)
#   FTLC_ARM64    the cross compiler      (default: the one of $GAMP/ftlc)
#   FTLC_SYSROOT  where the development packages are, if not in /
#   JDK_HOME      a JDK, for jni.h
set -u
GAMP=${GAMP:-$HOME/gamp}
root=$(cd "$(dirname "$0")/../.." && pwd)
target=${1:?x64 or arm64}; shift
sys=${FTLC_SYSROOT:-}
host=${HOST_ARCH:-$(uname -m)}
cross=$GAMP/ftlc/build/cross/arm64
case $target in
    x64)   ftlc=${FTLC:-$GAMP/ftlc/build/bin/ftlc}; arch=amd64; dist=$GAMP/dist/release-ftlc-linux-amd64-gcc
           libs="-L$sys/usr/lib/x86_64-linux-gnu -L$sys/usr/lib64" ;;
    arm64) ftlc=${FTLC_ARM64:-$cross/ftlc}; arch=aarch64; dist=$GAMP/dist/release-ftlc-linux-arm64-gcc
           libs="-L$root/build/gamp/stubs-arm64 -L$cross/lib" ;;
    *)     echo "natives.sh: x64 or arm64, not $target"; exit 1 ;;
esac
# On the Raspberry Pi itself: its own compiler and libraries.
if [ $target = arm64 ] && [ $host = aarch64 ]; then
    ftlc=${FTLC:-$GAMP/ftlc/build/bin/ftlc}
    libs="-L$sys/usr/lib/aarch64-linux-gnu"
fi
out=$root/build/gamp/Linux/$arch
mkdir -p "$out" "$root/build/gamp/log"

deps="freetype pangoft2-1.0 pango-1.0 fontconfig gobject-2.0 glib-2.0"
if [ $target = arm64 ] && [ $host != aarch64 ]; then
    # Only the names in a library matter for linking with it. Those of this machine have the same ones.
    stubs=$root/build/gamp/stubs-arm64
    mkdir -p "$stubs"
    for name in $deps; do
        [ -e "$stubs/lib$name.so" ] && continue
        for from in "$sys/usr/lib/x86_64-linux-gnu/lib$name.so" /usr/lib/x86_64-linux-gnu/lib$name.so*; do
            [ -e "$from" ] && break
        done
        [ -e "$from" ] || { echo "natives.sh: there is no lib$name.so"; exit 1; }
        cp -L "$from" "$stubs/lib$name.so" && chmod u+w "$stubs/lib$name.so"
        # e_machine, at offset 18 of the ELF header: EM_AARCH64, 183
        printf '\267\000' | dd of="$stubs/lib$name.so" bs=1 seek=18 conv=notrunc 2>/dev/null
    done
fi

g=$root/modules/javafx.graphics; n=$g/src/main; b=$g/build
jdk=${JDK_HOME:-${JAVA_HOME:?or JDK_HOME, for jni.h}}
common="-O2 -w -shared -fvisibility=hidden -DLINUX -DLINUX_ARCH_$arch -D_GNU_SOURCE -I$root/tools/ftlc/include -I$b/gensrc/headers/javafx.graphics
        -I$jdk/include -I$jdk/include/linux -idirafter $sys/usr/include -idirafter /usr/include -idirafter $sys/usr/include/$host-linux-gnu -idirafter /usr/include/$host-linux-gnu"
if command -v pkg-config >/dev/null; then fonts=$(pkg-config --cflags freetype2 pangoft2); else fonts=; fi

library() {
    case $1 in
        glass_monocle_gamp) echo "-std=c++23 -fexceptions $(find $n/native-glass/monocle/gamp -name '*.cpp')
            -I$GAMP/include -I$GAMP/jaulib/include -I$GAMP/typecast2/include -idirafter $sys/usr/include/SDL2 -idirafter /usr/include/SDL2 $dist/lib/libgamp_gl.a $dist/lib/libglutess2.a -lSDL2 -lGLESv2" ;;
        prism_es2_monocle)  echo "-DIS_EGLFB $(echo $n/native-prism-es2/*.c $n/native-prism-es2/monocle/*.c)
            -I$n/native-prism-es2 -I$n/native-prism-es2/monocle -lGLESv2" ;;
        prism_common)       echo "$(echo $n/native-prism/*.c)" ;;
        prism_sw)           echo "$(echo $n/native-prism-sw/*.c) -DINLINE=inline -I$n/native-prism-sw -I$n/native-prism -lm" ;;
        javafx_iio)         echo "$(find $n/native-iio -name '*.c') -I$n/native-iio -I$n/native-iio/libjpeg -lm" ;;
        javafx_font)        echo "-DJFXFONT_PLUS $(find $n/native-font -name '*.c' ! -name 'freetype.c' ! -name 'pango.c') $(find $n/native-font -name '*.cpp') -I$n/native-font" ;;
        javafx_font_freetype) echo "-DJFXFONT_PLUS -D_ENABLE_PANGO $n/native-font/freetype.c $fonts -lfreetype" ;;
        javafx_font_pango)  echo "-DJFXFONT_PLUS -D_ENABLE_PANGO $n/native-font/pango.c $fonts -lpangoft2-1.0 -lpango-1.0 -lfontconfig -lgobject-2.0 -lglib-2.0 -lfreetype" ;;
        decora_sse)         echo "$(find $n/native-decora $b/gensrc/jsl-decora -name '*.cc' -o -name '*.c' -path '*decora*') -I$n/native-decora" ;;
    esac
}

all="glass_monocle_gamp prism_es2_monocle prism_common prism_sw javafx_iio javafx_font javafx_font_freetype javafx_font_pango"
# The effects without a GPU, in SSE.
[ $target = x64 ] && all="$all decora_sse"
failed=0; running=
for lib in ${*:-$all}; do
    log=$root/build/gamp/log/$arch-$lib.log
    # shellcheck disable=SC2046,SC2086
    ( $ftlc $common $(library $lib) $libs -Wl,-soname,lib$lib.so -o "$out/lib$lib.so.new" >"$log" 2>&1 &&
      mv "$out/lib$lib.so.new" "$out/lib$lib.so" ) &
    running="$running $!:$lib"
    set -- $running
    [ $# -lt 3 ] && continue
    wait "${1%%:*}" || { failed=1; echo "FAILED: ${1#*:}, see build/gamp/log/$arch-${1#*:}.log"; }
    shift; running="$*"
done
for one in $running; do
    wait "${one%%:*}" || { failed=1; echo "FAILED: ${one#*:}, see build/gamp/log/$arch-${one#*:}.log"; }
done
ls -l "$out" | awk 'NF > 5 { print $5, $NF }'
exit $failed
