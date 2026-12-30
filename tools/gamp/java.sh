#!/bin/sh
# java.sh FILE.java...: compiles these files of javafx.base, graphics, controls or fxml into what Gradle
# built, in seconds. For trying things out: Gradle does it all again.
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd); cd "$root"
modules=modules/javafx.base/build/classes/java/main:modules/javafx.graphics/build/classes/java/main:modules/javafx.controls/build/classes/java/main:modules/javafx.fxml/build/classes/java/main
for m in base graphics controls fxml; do
    files=; for f in "$@"; do case $f in modules/javafx.$m/*|"$root"/modules/javafx.$m/*) files="$files $f" ;; esac; done
    [ -z "$files" ] && continue
    # shellcheck disable=SC2086
    "${JDK_HOME:+$JDK_HOME/bin/}javac" -nowarn -d modules/javafx.$m/build/classes/java/main/javafx.$m \
        -h modules/javafx.$m/build/gensrc/headers/javafx.$m \
        --module-path "$modules" --patch-module javafx.$m=modules/javafx.$m/src/main/java $files 2>&1 | grep -v '^Note\|^warning\|^[0-9]* warning' || true
done
