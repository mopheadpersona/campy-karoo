# Campy Karoo

[![Downloads](https://img.shields.io/github/downloads/mopheadpersona/campy-karoo/campy-karoo.apk?label=downloads&displayAssetName=false&color=2a7de1)](https://github.com/mopheadpersona/campy-karoo/releases)

**Campagnolo's Smart Buttons, working on a Hammerhead Karoo.** Like
[Ki2](https://github.com/valterc/ki2), but for Campagnolo: change pages, zoom the map, lock the
touch screen in the rain or save battery from the levers, with gloves on, without letting go of
the bars.

The Karoo hears every press of the two small extra buttons on a Campagnolo 13-speed wireless
groupset, but its own button setup never accepts one. This add-on makes them work.

> Made by a rider for their own bike. Not made, endorsed or supported by Campagnolo, Hammerhead,
> SRAM, Wahoo or Zwift; their names are only used to say what this works with.

![The add-on's screen: what each press does, and the list to choose from](docs/smart-buttons.png)

## What each press does

| | Left button | Right button |
|---|---|---|
| **Click** | Previous page | Next page |
| **Double click** | Zoom out | Zoom in |
| **Hold** | Battery Save on, again: off | Rain Lock on, again: off |

That is the setup it comes with. **Every press can be changed**: open "Campy Karoo" from the Karoo's
app list, tap a field and pick from the list. There are also lap, pause, a bell to warn others, a pin
on the map, the drawer with climbs and laps, Control Center, straight to the map, screen off, the
Karoo's own two lower keys, and nothing at all.

Press a button on the bike while that screen is open and it lights up on the drawing, so you see
which press is which. It does nothing else then.

Good to know:

- A press on a dark screen only wakes it, so you see the page before anything changes. Battery
  Save and Rain Lock still work in the dark.
- There is a delay of one to two seconds. Nearly all of it is the groupset waiting to see whether
  a click becomes a double click.

## Your gear and your batteries

![The page Bike, and the field "Real gear" on a ride page](docs/bike.png)

The page **Bike** shows the gear the chain is in and how full each battery of the groupset is. Only
what your groupset reports is there: with one chainring no front derailleur, and no battery for a
lever that only brakes. A battery that runs low turns orange.

Tap the gear there once and choose your cassette and your chainrings: then it says 48×21 instead of
6/13. The same gear is there for your ride pages, as the field **Real gear**: with the derailleur
where there is room, else with the cassette alone.

## What you need

- A Campagnolo 13-speed wireless groupset **with Smart Buttons**: a **Super Record 13** (its gravel
  version X speaks the same protocol), which this was made and tried with, or a **Record 13**, which
  has the same buttons but hasn't been tried yet.
- A **Karoo 3** or a **Karoo 2**.
- A computer with Chrome or Edge, **once**, for two permissions: the Karoo has no screen for giving
  them. There is nothing to install on the computer, no adb either.

If changing pages is all you want, try [KRemote](https://github.com/lockevod/Karoo-KRemote) first: it
needs no computer. For it the groupset is a simple remote, so a long press is just another click.

## Set it up

1. **In MyCampy**, set the Smart Buttons' mode to **ANT Shifting Profile**.
2. **On the Karoo**, pair the groupset: Sensors, "+". It shows as "Drivetrain".
3. **On the Karoo, once**, switch on USB debugging: open Settings, About, and tap "Build number" seven
   times. Go back, open Developer options and switch on "USB debugging"
   ([Hammerhead's page about it](https://support.hammerhead.io/hc/en-us/articles/30696553134363-Karoo-Enabling-Developer-Options)).
   Then **on a computer**, open **[the install page](https://mopheadpersona.github.io/campy-karoo/)** in
   Chrome or Edge, plug the Karoo in and press the button. It installs Campy Karoo and gives it the two
   permissions, and both stay through updates. If the list it shows is empty, USB debugging is off, or
   the cable only charges. The page is new, so far tried with a Karoo 3 on a Mac;
   [Windows and Linux](#windows-and-linux) may need something more. If it doesn't work for you,
   [by hand](#by-hand) does.
4. Open **Campy Karoo**. A green tick on the drawn Karoo means that the buttons are heard. With an
   exclamation mark, the **Set-up** page says what is missing.

### Updates

The computer is only needed that once. On a Karoo 3 a new version takes one tap: Apps, Extensions,
Campy Karoo, **Update**. It comes over Wi-Fi, and the permissions stay. (A Karoo 2 should do the same,
not tried. Version 0.8 can't do it yet: install the new one once more.)

Since 1.1 the add-on also **tells you** when there is a new version, and what is new in it, in the
Control Center. For that it asks GitHub once a day, never during a ride. Nothing about you or your
Karoo is sent, and it can be switched off on the Set-up page.

### Windows and Linux

So far the install page has only been tried on a Mac. If it says that the browser can't get hold of the
Karoo, first close Android Studio and adb (`adb kill-server`) and try again: only one program can talk to
it. If it still says so:

- **Windows** needs its WinUSB driver for the Karoo. Since Android 11 the device asks Windows for it by
  itself, so a Karoo 3 (Android 12) should need nothing. A Karoo 2 (Android 8) doesn't ask: give it a
  driver by hand, for example the [Google USB Driver](https://developer.android.com/studio/run/win-usb),
  as [Google describes it](https://developer.android.com/studio/run/oem-usb).
- **Linux** keeps the Karoo to itself until a udev rule lets you in. On Ubuntu:

      sudo apt-get install android-sdk-platform-tools-common
      sudo usermod -aG plugdev $LOGNAME

  Then log out and in, and plug the Karoo in again
  ([Google's page about it](https://developer.android.com/studio/run/device)).

Please [say how it went](https://github.com/mopheadpersona/campy-karoo/issues).

### By hand

Install it, one way or the other:

- **Karoo 3, from your phone**: with the Karoo on Wi-Fi and the Hammerhead Companion app on the phone,
  press and hold
  [this link](https://github.com/mopheadpersona/campy-karoo/releases/latest/download/campy-karoo.apk),
  share it to Hammerhead Companion, then choose "Install" on the Karoo.
- **Any Karoo, from a computer** with [adb](https://developer.android.com/tools/adb): download
  `campy-karoo.apk` from the
  [latest release](https://github.com/mopheadpersona/campy-karoo/releases/latest), then

      adb install -r campy-karoo.apk

Then give it the two permissions, once, with adb and with developer mode and USB debugging on:

    adb shell pm grant local.karoo.campy android.permission.READ_LOGS
    adb shell pm grant local.karoo.campy android.permission.WRITE_SECURE_SETTINGS

**What the permissions are for.** READ_LOGS is how it sees the presses: the Karoo writes each one
to its log and hands them out nowhere else. The add-on only looks for those lines and the ones about
the groupset's batteries, and none of it leaves the Karoo. WRITE_SECURE_SETTINGS switches Rain Lock and Battery Save and, on a Karoo 2, a
hidden switch that makes it listen to the buttons at all. Without this one the pages, the map and
the rest still work on a Karoo 3.

**If nothing happens**: is the groupset awake (move the bike a little; the buttons don't wake it), is
it paired, and is MyCampy on "ANT Shifting Profile"? After a long stop the groupset is asleep, and a
Karoo 3 looks for it for about two minutes only: open the Ride screen again, or switch the screen off
and on, and it looks once more.

If you also use [karoo-neon-map](https://github.com/mopheadpersona/karoo-neon-map) and gave it
READ_LOGS, Campy Karoo leaves the buttons to it, so that no press happens twice. To move them here,
take READ_LOGS away from it and restart the Karoo:

    adb shell pm revoke local.karoo.gtavimap android.permission.READ_LOGS

## Extra: virtual gears on a trainer

**Experimental, and off until you switch it on.** In an Indoor profile the shift levers change
virtual gears on a smart trainer while the derailleur holds still, without Zwift. If you are only
here for the Smart Buttons, leave it off: then the add-on never uses Bluetooth at all.

![The Gears page, and the gear on a page of an Indoor profile](docs/levers-and-gears.png)

| Lever button | Does | Good for |
|---|---|---|
| **Right paddle** | 1 gear harder | Steady riding, small steps |
| **Right thumb** | 2 gears harder | Getting into a sprint |
| **Left paddle** | 1 gear easier | Steady riding, small steps |
| **Left thumb** | 2 gears easier | Getting out of a sprint |

Each can be changed too. There are 12 gears, 12 % apart, from 0.6 to about 2 times the real one
(10, 15 or 20 % make more or fewer). While the levers change virtual gears, the groupset only sends
clicks of the Smart Buttons, no double clicks or long presses.

**What it needs**: groupset firmware 3.1.16 or newer, and a trainer that speaks Bluetooth FTMS.
Tried with a Wahoo KICKR CORE with a Zwift Cog, on a Karoo 3.

**Set it up**:

1. On the add-on's **Gears** page switch "Virtual gears" on and allow Bluetooth. Tap **Groupset**
   and choose "The first one found". It remembers the one it connects to, so another bike's is never
   used.
2. Don't let the Karoo steer the trainer as well: leave the trainer out of its sensors, or set it
   to read-only.
3. Profiles, "+", **Indoor**. Switch **Auto Pause** off in it: it goes by speed, and there is none
   on a trainer. Add a page with "Virtual gear, big" from the "Campy Karoo" group.
4. Choose that profile. The trainer and the levers connect by themselves. Any other profile lets
   go of both.

**Is my derailleur safe?** It holds still while the add-on has the levers. The add-on lets go as
soon as you leave the Indoor profile, and **one minute later** the derailleur shifts for real again;
it waits that long by itself, and the Gears page counts it down. The add-on only ever connects to it
while the trainer is connected too, so never on the road. If the trainer drops out for longer than
that, the levers shift the real derailleur until it is back: **leave them alone until then**, or the
chain climbs off the single cog.

**And its battery?** Held that way the derailleur can't sleep. So the add-on lets go when nobody has
pedalled for 10 minutes (30 during a ride) and takes the levers back when you move the bike or
pedal; the gear field says "PEDAL FIRST" meanwhile. It also lets go before the Karoo switches off.
Once let go, with the bike standing still, the derailleur fell asleep by itself after three to five
minutes. The Set-up page shows how full its battery is.

**Workouts** are Zwift workout files (`.zwo`). ERG blocks hold the watts for you; `FreeRide` blocks
are free holes where you shift and sprint as on the road. Two come with the add-on. Put your own in
`/sdcard/Android/data/local.karoo.campy/files/workouts/`.

**Data fields**: Virtual gear (big, or a plain number), ERG target, Block time left, Workout time
left, Virtual speed.

Another chainring or cog than 48 and 14 teeth, a certain trainer, or only one of your Indoor
profiles:

    adb shell am start -n local.karoo.campy/.MainActivity --es chainring 50 --es cog 14
    adb shell am start -n local.karoo.campy/.MainActivity --es trainerName "KICKR"
    adb shell am start -n local.karoo.campy/.MainActivity --es profileHas "Indoor"

## Status

- **1.1 is new**: tried on a Karoo 3 with the bike on the stand, but not ridden yet, and not tried on
  a Karoo 2.
- **Smart Buttons**: ridden on a Karoo 2 since November 2026, as part of another add-on, and in use on
  a Karoo 3 since December.
- **Virtual gears**: one full workout ridden with 0.8, nothing dropped. The finer gears since then have
  only been tried on the stand.

Other Campagnolo groupsets and other trainers: unknown. If you try one, please open an issue and
say how it went.

## How it works

- **Smart Buttons** (`Buttons.kt`): the groupset sends each press through the ANT+ shifting
  profile. The Karoo logs that radio message, and a few milliseconds later its own
  `ButtonPressReceived(…)`. The add-on goes by the first: after a pause the Karoo's report is missing
  or comes with up to four older presses in front of the new one.
- **Gear and batteries** (`Bike.kt`): the gear is the one the Karoo's own sensor knows, asked for only
  while it shows. The batteries come from the groupset's radio messages, read along with the presses.
- **New versions** (`Updates.kt`): reads the small file on GitHub that the Karoo's Update button reads too.
- **Rain Lock and Battery Save** (`Hold.kt`): a Karoo 3 lets an add-on write these settings but not
  read them, so it works out from the answers what they are.
- **Levers** (`ZwiftKeys.kt`, `Links.kt`): the rear derailleur (Bluetooth name `R_DER_…`) speaks the
  protocol of Zwift's own controllers. After a "RideOn" greeting it stops shifting and reports each
  press; when the connection ends it shifts again.
- **Trainer** (`Ftms.kt`, `Gears.kt`): FTMS simulation in free blocks, target power in ERG blocks.
  While it turns, a line a second goes into a csv file on the Karoo (`RideLog.kt`, the newest 20
  files). Nothing is sent anywhere.
- **Drawings** (`Art.kt`, `Shapes.kt`): own line drawings, made by `art/draw.py`.

## Build

Java 17 or newer and the Android SDK (platform 34, build tools 34.0.0):

    sh extension/build.sh                      # extension/app/build/outputs/apk/debug/app-debug.apk
    sh extension/build.sh testDebugUnitTest

`docs/` is the install page. Its `adb.js` is a very small adb for the browser (WebUSB), tried against a
pretend Karoo, and `explain.js` puts the browser's errors into plain words. The tests:
`node --test test/*.test.mjs`.

`mac/ble.sh` is a small Bluetooth looker for the Mac that was used to find out what the groupset
sends. `mac/fakebike.sh` makes the Mac pretend to be a trainer and a groupset, to try the virtual
gears without the bike.

## Licence

MIT, see `LICENSE`. `extension/karoo-ext-lib/` is Hammerhead's
[karoo-ext](https://github.com/hammerheadnav/karoo-ext), Apache 2.0, see the licence there.
