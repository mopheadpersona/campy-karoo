#!/usr/bin/env python3
"""The groupset's batteries, out of the Karoo's own log.

The derailleur and the shifters send their voltage over ANT now and then (common page 82), and the
Karoo writes each raw message to its log. Save one with the Ride screen open and the groupset awake:

    adb logcat -b all -v epoch -d > karoo.log
    python3 mac/groupset_battery.py karoo.log

A line per change: time, battery (23 = rear derailleur, 33 and 43 = the shifters), volts, state.
"""
import datetime
import re
import sys

STATES = {1: "new", 2: "good", 3: "OK", 4: "low", 5: "critical"}
LINE = re.compile(r"(\d{10}\.\d{3}).*antradio.*Rx ((?:\[[0-9A-F]{2}\])+)")
SHIFTING = 0x22                                              # ANT+ device type 34


def main(path):
    last = {}
    for line in open(path, errors="replace"):
        m = LINE.search(line)
        if not m:
            continue
        b = [int(x, 16) for x in re.findall(r"\[([0-9A-F]{2})\]", m.group(2))]
        if 0xA4 in b[:1]:                                    # the Karoo 2 puts the sync byte in front
            b = b[1:]
        if len(b) < 15 or b[1] != 0x4E or b[3] != 0x52 or b[14] != SHIFTING:
            continue
        page = b[3:11]
        now = ((page[7] & 15) + page[6] / 256, STATES.get(page[7] >> 4 & 7, "?"))
        if last.get(page[2]) != now:
            last[page[2]] = now
            at = datetime.datetime.fromtimestamp(float(m.group(1)))
            print(f"{at:%d.%m. %H:%M:%S}  battery {page[2]:02X}  {now[0]:.3f} V  {now[1]}")
    if not last:
        print("No battery message of a groupset in this log.")


if __name__ == "__main__":
    main(sys.argv[1]) if len(sys.argv) == 2 else print(__doc__)
