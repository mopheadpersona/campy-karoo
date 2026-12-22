#!/bin/sh
# This Mac as a trainer and a groupset for the add-on (FakeBike.m), so the gears can be tried
# without the bike. macOS asks for Bluetooth once for "Fake Bike".
#   sh mac/fakebike.sh start "<trainer's name> <derailleur's name>"
#   sh mac/fakebike.sh say trainer "pedal 90"      commands, see FakeBike.m
#   sh mac/fakebike.sh log                         what happened so far
#   sh mac/fakebike.sh say quit
cd "$(dirname "$0")" || exit 1
HOMEDIR="$HOME/Library/Caches/campy-karoo"
APP="$HOMEDIR/FakeBike.app"
CMD="$HOMEDIR/fakebike-commands.txt"
LOG="$HOMEDIR/fakebike-log.txt"
what="$1"
shift
case "$what" in
start)
    if [ ! -x "$APP/Contents/MacOS/FakeBike" ] || [ FakeBike.m -nt "$APP/Contents/MacOS/FakeBike" ]; then
        mkdir -p "$APP/Contents/MacOS"
        sed -e 's/local.karoo.bleprobe/local.karoo.fakebike/; s/BLE Probe/Fake Bike/; s/BLEProbe/FakeBike/' \
            -e "s/Looks at the bike.*test\./Plays a trainer and a groupset, to try Campy Karoo without the bike./" Info.plist > "$APP/Contents/Info.plist"
        clang -O2 -fobjc-arc -Wall -framework Foundation -framework CoreBluetooth FakeBike.m -o "$APP/Contents/MacOS/FakeBike" || exit 1
        xattr -cr "$APP"
        codesign --force --sign - "$APP" || exit 1
    fi
    : > "$CMD"
    : > "$LOG"
    open -n "$APP" --args "log=$LOG" "commands=$CMD" "name=$1"
    ;;
say) for c in "$@"; do echo "$c" >> "$CMD"; done ;;
log) cat "$LOG" ;;
*) sed -n 2,9p "$0" ;;
esac
