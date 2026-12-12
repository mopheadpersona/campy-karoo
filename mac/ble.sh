#!/bin/sh
# Builds BLE Probe (when the source is newer) and runs it as its own small app, so macOS asks for
# Bluetooth once for "BLE Probe" and not for whatever started this script.
#   sh mac/ble.sh scan 15
#   sh mac/ble.sh probe "<name>" 60 [rideon]
# The output is printed at the end and kept in mac/logs/.
cd "$(dirname "$0")" || exit 1
# Built outside this folder: iCloud tags files in synced folders, and codesign refuses tagged bundles.
APP="$HOME/Library/Caches/campy-karoo/BLEProbe.app"
if [ ! -x "$APP/Contents/MacOS/BLEProbe" ] || [ BLEProbe.m -nt "$APP/Contents/MacOS/BLEProbe" ]; then
    mkdir -p "$APP/Contents/MacOS"
    cp Info.plist "$APP/Contents/Info.plist"
    clang -O2 -fobjc-arc -Wall -framework Foundation -framework CoreBluetooth BLEProbe.m \
        -o "$APP/Contents/MacOS/BLEProbe" || exit 1
    xattr -cr "$APP"
    codesign --force --sign - "$APP" || exit 1
fi
mkdir -p logs
LOG="logs/$(date +%Y%m%d-%H%M%S)-$1.txt"
: > "$LOG"
echo "log: mac/$LOG"
open -W -n "$APP" --args "log=$PWD/$LOG" "$@"
cat "$LOG"
