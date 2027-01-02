#!/bin/bash
# On a Mac: double-clicking a plugin starts the finished app, or goes to the one that is open. Shows what is on the screen.
set -euo pipefail
cd "$(dirname "$0")/.."
APP=$PWD/build/mac/Mixcarver.app; SHOTS=$PWD/build/mac/shots; mkdir -p "$SHOTS"
/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "$APP"
running() { pgrep -f Mixcarver.app/Contents/MacOS/Mixcarver | wc -l | tr -d ' '; }
open tests/plugins/lantern.mixplug; sleep 12
[ "$(running)" = 1 ] || { echo "FAIL  a plugin doesn't start the app"; exit 1; }
echo "ok    a plugin starts the app"
screencapture -x "$SHOTS/open-1.png" || true
open tests/plugins/harbour.mixplug; sleep 4
[ "$(running)" = 1 ] || { echo "FAIL  there are two of them"; exit 1; }
echo "ok    the second one goes to the open app"
screencapture -x "$SHOTS/open-2.png" || true
pkill -f Mixcarver.app/Contents/MacOS/Mixcarver
