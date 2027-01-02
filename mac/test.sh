#!/bin/bash
# Checks on a Mac: the offline tests, then the real helper programs, cutting, stems, the queue and the phone link. Downloads about 600 MB into build/mac/home, not into your own folders.
set -euo pipefail
cd "$(dirname "$0")/.."
JDK=${JAVA_HOME:-$(/usr/libexec/java_home -v 21+)}
rm -rf build/t build/mac/work; mkdir -p build/t build/mac/shots build/mac/work
"$JDK/bin/javac" -encoding UTF-8 --release 21 -d build/t src/mixcarver/*.java tests/mixcarver/*.java
# the Java inside the finished app, if there is one, so that a missing part of it shows up here
JAVA=build/mac/Mixcarver.app/Contents/runtime/Contents/Home/bin/java
[ -x "$JAVA" ] || JAVA="$JDK/bin/java"
HOME_=$PWD/build/mac/home; W=$PWD/build/mac/work; SHOTS=$PWD/build/mac/shots
bad=0
# each test gets its own settings and queue, so that none sees what another chose, and is ended if it hangs
t() { local name=$1; shift; echo "== $name"; perl -e 'alarm shift; exec @ARGV or exit 127' 900 "$JAVA" -Dstdout.encoding=UTF-8 -Dmixcarver.home="$HOME_" -Dmixcarver.settings="mixcarver-test-$name" -Dmixcarver.queue="$W/queue-$name" -cp build/t:res "$@" || { echo "FAILED: $name"; return 1; }; }
t SelfTest mixcarver.SelfTest || bad=1
t MacTest mixcarver.MacTest "$SHOTS" || bad=1
"$HOME_/tools/ffmpeg" -loglevel error -y -f lavfi -i anoisesrc=d=1391:c=pink:a=0.2 "$W/noise.mp3"
# these mostly wait, so they run next to the others
t QueueTest -Dmixcarver.minute=200 mixcarver.QueueTest "$W/queue" > "$W/queue.txt" 2>&1 & q=$!
t PhonesTest -Dwire.local=true mixcarver.PhonesTest > "$W/phones.txt" 2>&1 & p=$!
t TracklistTest mixcarver.TracklistTest || bad=1
# these two need a web server as a stand-in, which the Java inside the app leaves out
JAVA="$JDK/bin/java" t PluginTest -Dmixcarver.minute=20 -Dmixcarver.plugin.pause=1 mixcarver.PluginTest "$W/plugins" || bad=1
JAVA="$JDK/bin/java" t PluginWindow -Dmixcarver.minute=20 -Dmixcarver.plugin.pause=1 mixcarver.PluginWindow "$W/plugins/sound" "$SHOTS/plugins" || bad=1
t HandoverTest mixcarver.HandoverTest "$W/handover" || bad=1
# needs answers from SoundCloud and YouTube, which may turn GitHub away, so it is only reported
t FullTest -Dmixcarver.session="$W/full" mixcarver.FullTest "$SHOTS" dark || echo "FullTest did not pass"
t SiftTest -Dmixcarver.session="$W/s1" mixcarver.SiftTest "$SHOTS" || bad=1
t CommentsTest -Dmixcarver.session="$W/s2" mixcarver.CommentsTest "$W/noise.mp3" "$SHOTS" || bad=1
t CreditTest mixcarver.CreditTest "$W/credit" || bad=1
t FileTest mixcarver.FileTest "$W/file" || bad=1
t FadeTest mixcarver.FadeTest "$W/fade" || bad=1
t PackTest mixcarver.PackTest "$W/pack" || bad=1
t ArtistTest -Dmixcarver.session="$W/s3" mixcarver.ArtistTest "$W/noise.mp3" "$SHOTS" || bad=1
t MeasureTest mixcarver.MeasureTest "$W/measure" || bad=1
t LibraryTest -Dmixcarver.library="$W/library/lib" mixcarver.LibraryTest "$HOME_/song" "$W/library" || bad=1
t LoopTest mixcarver.LoopTest "$W/loop" || bad=1
for part in CUT END; do t "Tour$part" -Dmixcarver.tour=true -Dmixcarver.session="$W/tour$part" mixcarver.TourTest "$SHOTS/tour$part" dark wide $part || bad=1; done
t TipsTest -Dmixcarver.session="$W/tips" mixcarver.TipsTest "$SHOTS/tips" dark || bad=1
wait $q || bad=1; cat "$W/queue.txt"
wait $p || bad=1; cat "$W/phones.txt"
exit $bad
