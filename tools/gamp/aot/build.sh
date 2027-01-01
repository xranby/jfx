#!/bin/sh
# build.sh [NewYear|Hello|FILE.java] [-o OUT]: OpenJFX and an application compiled ahead of time by ftlc's java plugin into one
# program, which needs no JVM. The native libraries, also by ftlc, go in lib beside it.
#
#   FTLC_PLUGINS     ftlc with its plugins      (default: $GAMP/ftlc/build/bin/ftlc-plugins, by plugins/build.sh there)
#   FTLC             for another computer: that compiler with its plugins; then TARGET=aarch64
#   JAVA_BASE        OpenJDK's source: .../src/java.base/share/classes
#   GAMP             gamp's source folder       (default: ~/gamp)
#   FTLC_OPTIONS     (default: -O2)
#
# Needs "build.sh java natives" to have run: the generated sources, the style sheets and the libraries are from there.
# What OpenJFX finds by name as it runs is listed in library.java. Java's -D options go in the variable JAVA_OPTIONS.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); m=$root/modules
app=NewYear; out=
while [ $# -gt 0 ]; do case $1 in -o) out=$2; shift ;; *) app=$1 ;; esac; shift; done
case $app in *.java) main=$app; name=$(basename "$app" .java) ;; *) main=$here/${app}App.java; name=$app ;; esac
out=${out:-$root/build/gamp/aot/$name}
ftlc=${FTLC:-${FTLC_PLUGINS:-${GAMP:-$HOME/gamp}/ftlc/build/bin/ftlc-plugins}}
libs=$root/build/gamp/Linux/${TARGET:-$(uname -m | sed 's/x86_64/amd64/')}
for need in "$main" "$ftlc" "$libs" "${JAVA_BASE:?names the folder with the source of java.base}" "$m/javafx.graphics/build/gensrc/jsl-prism"; do
    [ -e "$need" ] || { echo "build.sh: there is no $need"; exit 1; }
done
FTLC_JAVA_PATH=$root/tools/gamp/test
for x in base graphics controls; do FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$m/javafx.$x/src/main/java:$m/javafx.$x/src/main/resources; done
for x in base/build/gensrc/java graphics/build/gensrc/jsl-decora graphics/build/gensrc/jsl-prism graphics/build/gensrc/antlr \
         graphics/build/classes/java/main/javafx.graphics controls/build/classes/java/main/javafx.controls; do FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$m/javafx.$x; done
export FTLC_JAVA_PATH=$FTLC_JAVA_PATH:$JAVA_BASE FTLC_JAVA_LIBRARY=$here/library.java
mkdir -p "$(dirname "$out")/lib"
# shellcheck disable=SC2086
"$ftlc" ${FTLC_OPTIONS:--O2} -w "$main" ${LIBS:-} -lSDL2 -o "$out"
cp "$libs"/*.so "$(dirname "$out")/lib/"
ls -l "$out" | awk '{ print $5, $NF }'
