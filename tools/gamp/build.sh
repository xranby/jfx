#!/bin/sh
# build.sh [java] [natives] [jar]: JavaFX on gamp's window, for x86-64 and arm64 Linux, as one jar
# that an application has in its class path. Without arguments: all three.
#
#   java      the classes and shaders, by Gradle (a minute or two)
#   natives   the native libraries, by ftlc (a few seconds): see natives.sh, also for the variables
#   ftlc-arm64   build/gamp/ftlc-arm64, ftlc for building on the Raspberry Pi: not by default
#   jar       build/gamp/javafx-gamp.jar, with the libraries in Linux/amd64 and Linux/aarch64
#
#   java -cp javafx-gamp.jar:app.jar app.Main
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../.." && pwd)
cd "$root"
steps=${*:-java natives jar}
for step in $steps; do
    case $step in
    java)
        "$root/tools/ftlc/toolchain.sh" "$root/build/gamp/toolchain" >/dev/null
        sh ./gradlew --no-daemon -PCOMPILE_WEBKIT=false -PCOMPILE_MEDIA=false -PtoolchainDir="$root/build/gamp/toolchain" \
            :base:classes :graphics:shadersClasses :controls:classes :fxml:classes ;;
    natives)
        # An arm64 computer makes its own only.
        [ "$(uname -m)" = aarch64 ] || "$here/natives.sh" x64
        "$here/natives.sh" arm64 ;;
    jar)
        set --
        for m in base graphics controls fxml; do
            dir=modules/javafx.$m/build/classes/java/main/javafx.$m
            set -- "$@" -C "$dir" com -C "$dir" javafx
        done
        "${JDK_HOME:+$JDK_HOME/bin/}jar" cf build/gamp/javafx-gamp.jar "$@" -C build/gamp Linux
        "${JDK_HOME:+$JDK_HOME/bin/}javac" -cp build/gamp/javafx-gamp.jar -d build/gamp/test tools/gamp/test/*.java
        cp -r tools/gamp/test/memories build/gamp/test/
        ls -l build/gamp/javafx-gamp.jar | awk '{ print $5, $NF }' ;;
    ftlc-arm64)
        # The compiler as an arm64 program, by the cross compiler: a Raspberry Pi has too little memory to
        # build the first one with g++.
        gamp=${GAMP:-$HOME/gamp}; cross=$gamp/ftlc/build/cross/arm64
        ( cd "$gamp/ftlc" && "${FTLC_ARM64:-$cross/ftlc}" -std=c++23 -O3 -w -fsigned-char -DFTL_ARCH_A64 -DFTL_OS_LINUX -Isrc -I"$cross/gen" \
            src/unity.cpp -static -o "$root/build/gamp/ftlc-arm64" )
        ls -l build/gamp/ftlc-arm64 | awk '{ print $5, $NF }' ;;
    *) echo "build.sh: java, natives, jar or ftlc-arm64, not $step"; exit 1 ;;
    esac
done
