#!/bin/bash
# Checks on a Mac: the offline tests, then the real helper programs, cutting, and stems. Downloads about 600 MB into build/mac/home, not into your own folders.
set -euo pipefail
cd "$(dirname "$0")/.."
JDK=${JAVA_HOME:-$(/usr/libexec/java_home -v 21+)}
rm -rf build/t; mkdir -p build/t build/mac/shots
"$JDK/bin/javac" -encoding UTF-8 --release 21 -d build/t src/mixcarver/*.java tests/mixcarver/*.java
# the Java inside the finished app, if there is one, so that a missing part of it shows up here
JAVA=build/mac/Mixcarver.app/Contents/runtime/Contents/Home/bin/java
[ -x "$JAVA" ] || JAVA="$JDK/bin/java"
bad=0
"$JAVA" -cp build/t mixcarver.SelfTest || bad=1
"$JAVA" -Dmixcarver.home="$PWD/build/mac/home" -Dmixcarver.settings=mixcarver-test -cp build/t mixcarver.MacTest build/mac/shots || bad=1
exit $bad
