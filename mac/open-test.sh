#!/bin/bash
# On a Mac: double-clicking a plugin starts the finished app, or goes to the one that is open. Shows what is on the screen.
set -euo pipefail
cd "$(dirname "$0")/.."
APP=$PWD/build/mac/Mixcarver.app; SHOTS=$PWD/build/mac/shots; mkdir -p "$SHOTS"
/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "$APP"
running() { pgrep -f Mixcarver.app/Contents/MacOS/Mixcarver | sort -n | tr '\n' ' ' || true; }
fail() { echo "FAIL  $1"; echo "before: $was"; echo "now: $(running)"; ps -axo pid,ppid,lstart,command | grep "[M]ixcarver" || true; ls ~/Library/Logs/DiagnosticReports 2>/dev/null || true; screencapture -x "$SHOTS/open-failed.png" || true; exit 1; }
# one that is still closing would be sent the file
for i in $(seq 20); do [ -z "$(running)" ] && break; sleep 1; done
was=$(running); [ -z "$was" ] || fail "the app from the last step is still there"
open tests/plugins/lantern.mixplug; sleep 15
now=$(running); [ -n "$now" ] || fail "a plugin doesn't start the app"
echo "ok    a plugin starts the app: $now"
screencapture -x "$SHOTS/open-1.png" || true
was=$now; open tests/plugins/harbour.mixplug; sleep 6
[ "$(running)" = "$was" ] || fail "the second one doesn't go to the open app"
echo "ok    the second one goes to the open app"
screencapture -x "$SHOTS/open-2.png" || true
pkill -f Mixcarver.app/Contents/MacOS/Mixcarver
