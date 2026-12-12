# Campy Karoo

**Campagnolo's Smart Buttons, working on a Hammerhead Karoo.** Change pages, zoom the map, lock
the touch screen in the rain or save battery from the levers, with gloves on, without letting go
of the bars.

The Karoo hears every press of the two small extra buttons on a Campagnolo 13-speed wireless
groupset, but its own button setup never accepts one. This add-on makes them work.

> Made by a rider for their own bike. Not made, endorsed or supported by Campagnolo, Hammerhead,
> SRAM, Wahoo or Zwift; their names are only used to say what this works with.

![The add-on's screen: what each press does](docs/smart-buttons.png)

## What each press does

| Press | Does | What happens |
|---|---|---|
| **Left click** | Previous page | Back to the previous page of the ride screen |
| **Right click** | Next page | On to the next page |
| **Left double click** | Zoom out | Shows more of the map |
| **Right double click** | Zoom in | Brings the map closer |
| **Left long press** | Battery Save on/off | The screen goes dark until the same press again |
| **Right long press** | Rain Lock on/off | The touch screen ignores rain and gloves until the same press again |

That is the setup it comes with. **Every press can be changed** on the add-on's own screen (the
Karoo's app list, "Campy Karoo"): tap it until it says what you want. Besides the six above there
are Control Center, lap, and nothing at all.

Good to know:

- A press on a dark screen only wakes it, so you see the page before anything changes. Battery
  Save and Rain Lock still work in the dark.
- There is a delay of one to two seconds. Nearly all of it is the groupset waiting to see whether
  a click becomes a double click.

## What you need

- A Campagnolo 13-speed wireless groupset **with Smart Buttons**. Made and tried with a Super
  Record 13.
- A **Karoo 3** or a **Karoo 2**.
- A computer with [adb](https://developer.android.com/tools/adb), **once**, for two permissions.
  There is no way around it: the Karoo has no screen for giving them.

## Set it up

1. **In MyCampy**, set the Smart Buttons' mode to **ANT Shifting Profile**.
2. **On the Karoo**, pair the groupset: Sensors, "+". It shows as "Drivetrain".
3. **Install Campy Karoo**, either way:
   - With the Karoo companion app, sideload this link:
     `https://github.com/mopheadpersona/campy-karoo/releases/latest/download/manifest.json`
   - Or with adb: download `campy-karoo.apk` from the
     [latest release](https://github.com/mopheadpersona/campy-karoo/releases/latest), then

         adb install -r campy-karoo.apk

4. **Give it the two permissions**, once, with developer mode and USB debugging on:

       adb shell pm grant local.karoo.campy android.permission.READ_LOGS
       adb shell pm grant local.karoo.campy android.permission.WRITE_SECURE_SETTINGS

5. Open **Campy Karoo** from the Karoo's app list. Under the presses it should say "Reading
   presses: listening", and after a press, "Last press: …".

**What the permissions are for.** READ_LOGS is how it sees the presses: the Karoo writes each one
to its log and hands them out nowhere else. The add-on only looks for those lines, and nothing
leaves the Karoo. WRITE_SECURE_SETTINGS switches Rain Lock and Battery Save and, on a Karoo 2, a
hidden switch that makes it listen to the buttons at all.

**If nothing happens**: is the groupset awake (turn the cranks), is it paired, is MyCampy on "ANT
Shifting Profile", and does the add-on's screen say "listening"?

On a Karoo 3 the add-on can't read whether Rain Lock or Battery Save is already on. It goes by
what it last set itself, so if you switched one by hand, the first press may change nothing.

If you also use [karoo-neon-map](https://github.com/mopheadpersona/karoo-neon-map) and gave it
READ_LOGS, Campy Karoo leaves the buttons to it, so that no press happens twice. To move them here,
take READ_LOGS away from it and restart the Karoo:

    adb shell pm revoke local.karoo.gtavimap android.permission.READ_LOGS

## Extra: virtual gears on a trainer

**Experimental, and off until you switch it on.** In an Indoor profile the shift levers change
virtual gears on a smart trainer while the derailleur holds still, without Zwift. If you are only
here for the Smart Buttons, leave it off: then the add-on never uses Bluetooth at all.

![The levers' setup and the two pages of an Indoor profile](docs/levers-and-gears.png)

Real screenshots; the numbers on the pages are the page editor's made-up ones.

| Lever button | Does | Good for |
|---|---|---|
| **Right paddle** | 1 gear harder | Steady riding, small steps |
| **Right thumb** | 2 gears harder | Getting into a sprint |
| **Left paddle** | 1 gear easier | Steady riding, small steps |
| **Left thumb** | 2 gears easier | Getting out of a sprint |

Each can be changed too. There are 12 gears, 20 % apart (or 12, 15 or 25 %: smaller steps make
more gears). While the levers change virtual gears, the groupset only sends clicks of the Smart
Buttons, no double clicks or long presses.

**What it needs**: groupset firmware 3.1.16 or newer, and a trainer that speaks Bluetooth FTMS.
Tried with a Wahoo KICKR CORE with a Zwift Cog, on a Karoo 3.

**Set it up**:

1. On the add-on's screen, switch "Virtual gears" on and allow Bluetooth. Tap **Groupset** until it
   says "first one found". It remembers the derailleur it connects to, so another bike's is never
   used.
2. Don't let the Karoo steer the trainer as well: leave the trainer out of its sensors, or set it
   to read-only.
3. Profiles, "+", **Indoor**. Switch **Auto Pause** off in it: it goes by speed, and there is none
   on a trainer. Add a page with "Virtual gear, big" from the "Campy Karoo" group.
4. Choose that profile. The trainer and the levers connect by themselves. Any other profile lets
   go of both.

**Is my derailleur safe?** It holds still while the add-on has the levers and shifts again when the
add-on lets go, which it does as soon as you leave the Indoor profile. It only ever connects while
the trainer is connected too, so never on the road. If the trainer drops out for more than 15
seconds, the levers shift the real derailleur until it is back: **leave them alone until then**,
or the chain climbs off the single cog.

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

- **Smart Buttons**: ridden on a Karoo 2 since November 2026, as part of another add-on. On a
  Karoo 3 all six presses work at the desk; no ride there yet.
- **Virtual gears**: tried for a few minutes at a time. No full workout ridden yet.

Other Campagnolo groupsets and other trainers: unknown. If you try one, please open an issue and
say how it went.

## How it works

- **Smart Buttons** (`Buttons.kt`): the groupset sends each press through the ANT+ shifting
  profile, the Karoo's sensor service logs it as `ButtonPressReceived(…)`, and the add-on does what
  you chose. After a pause the groupset repeats old presses in a burst; only the newest counts.
- **Levers** (`ZwiftKeys.kt`, `Links.kt`): the rear derailleur (Bluetooth name `R_DER_…`) speaks the
  protocol of Zwift's own controllers. After a "RideOn" greeting it stops shifting and reports each
  press; when the connection ends it shifts again.
- **Trainer** (`Ftms.kt`, `Gears.kt`): FTMS simulation in free blocks, target power in ERG blocks.
  While it turns, a line a second goes into a csv file on the Karoo (`RideLog.kt`, the newest 20
  files). Nothing is sent anywhere.

## Build

Java 17 or newer and the Android SDK (platform 34, build tools 34.0.0):

    sh extension/build.sh                      # extension/app/build/outputs/apk/debug/app-debug.apk
    sh extension/build.sh testDebugUnitTest

`mac/ble.sh` is a small Bluetooth looker for the Mac that was used to find out what the groupset
sends.

## Licence

MIT, see `LICENSE`. `extension/karoo-ext-lib/` is Hammerhead's
[karoo-ext](https://github.com/hammerheadnav/karoo-ext), Apache 2.0, see the licence there.
