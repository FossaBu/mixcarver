#!/bin/bash
# Builds Mixcarver.app and release/Mixcarver-<version>-mac.dmg. Runs on a Mac with an Apple chip and needs JDK 21 or newer (JAVA_HOME).
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION=$(sed -n 's/^#define AppVersion "\(.*\)".*/\1/p' installer/Mixcarver.iss | tr -d '\r')
JDK=${JAVA_HOME:-$(/usr/libexec/java_home -v 21+)}
[ "$(uname -m)" = arm64 ] || { echo "This needs a Mac with an Apple chip."; exit 1; }

OUT=build/mac
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/jar" "$OUT/Mixcarver.iconset" "$OUT/dmg" release
"$JDK/bin/javac" -encoding UTF-8 --release 21 -d "$OUT/classes" src/mixcarver/*.java
"$JDK/bin/jar" cfe "$OUT/jar/Mixcarver.jar" mixcarver.App -C "$OUT/classes" . -C res .
"$JDK/bin/java" -Djava.awt.headless=true -cp "$OUT/classes" mixcarver.MakeIcon "$OUT/Mixcarver.iconset" mac
iconutil -c icns -o "$OUT/Mixcarver.icns" "$OUT/Mixcarver.iconset"

"$JDK/bin/jpackage" --type app-image --name Mixcarver --app-version "$VERSION" --vendor FossaBu \
  --input "$OUT/jar" --main-jar Mixcarver.jar --main-class mixcarver.App --icon "$OUT/Mixcarver.icns" \
  --mac-package-identifier io.github.fossabu.mixcarver --add-modules java.desktop,java.net.http,java.prefs,jdk.management,jdk.crypto.ec \
  --jlink-options "--strip-debug --no-header-files --no-man-pages --compress=zip-6" --dest "$OUT"
APP="$OUT/Mixcarver.app"
cp LICENSE THIRD_PARTY_NOTICES.md "$APP/Contents/Resources/"
PLIST="$APP/Contents/Info.plist"
put() { /usr/libexec/PlistBuddy -c "Delete :$1" "$PLIST" 2>/dev/null || true; /usr/libexec/PlistBuddy -c "Add :$1 $2 $3" "$PLIST"; }
put LSMinimumSystemVersion string 14.0
put LSApplicationCategoryType string public.app-category.music
put NSAppSleepDisabled bool true
# plugins open with a double-click, and audio files can be dropped on the icon
B=/usr/libexec/PlistBuddy
"$B" -c "Delete :CFBundleDocumentTypes" "$PLIST" 2>/dev/null || true
put UTExportedTypeDeclarations array ""
put UTExportedTypeDeclarations:0 dict ""
put UTExportedTypeDeclarations:0:UTTypeIdentifier string io.github.fossabu.mixcarver.plugin
put UTExportedTypeDeclarations:0:UTTypeDescription string "Mixcarver plugin"
put UTExportedTypeDeclarations:0:UTTypeConformsTo array ""
put UTExportedTypeDeclarations:0:UTTypeConformsTo:0 string public.data
put UTExportedTypeDeclarations:0:UTTypeTagSpecification dict ""
put UTExportedTypeDeclarations:0:UTTypeTagSpecification:public.filename-extension array ""
put UTExportedTypeDeclarations:0:UTTypeTagSpecification:public.filename-extension:0 string mixplug
put CFBundleDocumentTypes array ""
put CFBundleDocumentTypes:0 dict ""
put CFBundleDocumentTypes:0:CFBundleTypeName string "Mixcarver plugin"
put CFBundleDocumentTypes:0:CFBundleTypeRole string Viewer
put CFBundleDocumentTypes:0:LSHandlerRank string Owner
put CFBundleDocumentTypes:0:LSItemContentTypes array ""
put CFBundleDocumentTypes:0:LSItemContentTypes:0 string io.github.fossabu.mixcarver.plugin
put CFBundleDocumentTypes:1 dict ""
put CFBundleDocumentTypes:1:CFBundleTypeName string "Audio"
put CFBundleDocumentTypes:1:CFBundleTypeRole string Viewer
put CFBundleDocumentTypes:1:LSHandlerRank string Alternate
put CFBundleDocumentTypes:1:LSItemContentTypes array ""
put CFBundleDocumentTypes:1:LSItemContentTypes:0 string public.audio
for f in Desktop Documents Downloads RemovableVolumes; do put "NS${f}FolderUsageDescription" string "Mixcarver reads the music you add from here and saves to the folder you choose."; done
/usr/libexec/PlistBuddy -c "Delete :NSRemovableVolumesFolderUsageDescription" "$PLIST"
put NSLocalNetworkUsageDescription string "Mixcarver looks for the phones you paired on your local network, to split songs for them."
put NSRemovableVolumesUsageDescription string "Mixcarver reads the music you add from here and saves to the folder you choose."

# "-" is a signature without a name, which an Apple chip insists on. With a paid Apple developer account: SIGN="Developer ID Application: ..."
codesign --force --deep --sign "${SIGN:--}" "$APP"
codesign --verify --deep --strict "$APP" || { echo "The signature is not valid."; exit 1; }

cp -R "$APP" "$OUT/dmg/"; ln -s /Applications "$OUT/dmg/Applications"
DMG="release/Mixcarver-$VERSION-mac.dmg"
rm -f "$DMG"
# now and then the system is still busy with the new files, which passes
for i in 1 2 3 4 5; do
  hdiutil create -volname Mixcarver -srcfolder "$OUT/dmg" -ov -format UDZO "$DMG" && break
  [ $i = 5 ] && { echo "The .dmg could not be made."; exit 1; }
  echo "Trying again in 10 seconds"; sleep 10
done
echo "Built: $DMG"
