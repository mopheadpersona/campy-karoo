package local.karoo.campy

import android.app.ActivityManager
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import io.hammerhead.karooext.models.KarooEffect
import io.hammerhead.karooext.models.MarkLap
import io.hammerhead.karooext.models.PauseRide
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.ResumeRide
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.ShowMapPage
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.TurnScreenOff
import io.hammerhead.karooext.models.TurnScreenOn
import io.hammerhead.karooext.models.ZoomPage
import timber.log.Timber
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/** What a Smart Button press (or a button set up in the Karoo itself) can do. */
enum class Action(val id: String, val group: String, val label: String, val about: String) {
    PAGE_BACK("page_back", "Ride screen", "Previous page", "Back one page."),
    PAGE_NEXT("page_next", "Ride screen", "Next page", "On to the next page."),
    LAP("lap", "Ride screen", "Lap", "Marks a lap."),
    PAUSE("pause", "Ride screen", "Pause", "Pauses the ride. Again: goes on."),
    BELL("bell", "Ride screen", "Bell", "The Karoo rings, to warn others."),
    DRAWER("drawer", "Ride screen", "Drawer", "Opens and shuts climbs, laps, workout."),
    CONTROL_CENTER("control_center", "Ride screen", "Control Center", "The Karoo's panel from the top."),
    ZOOM_IN("zoom_in", "Map", "Zoom in", "Brings the map closer."),
    ZOOM_OUT("zoom_out", "Map", "Zoom out", "Shows more of the map."),
    SHOW_MAP("show_map", "Map", "Show map", "Straight to the map page."),
    PIN("pin", "Map", "Drop pin", "Marks this spot on the map."),
    RAIN_LOCK("rain_lock", "Screen", "Rain Lock", "Touch off for rain and gloves. Again: on."),
    BATTERY_SAVE("battery_save", "Screen", "Battery Save", "Screen dark to save power. Again: back."),
    SCREEN_OFF("screen_off", "Screen", "Screen off", "Dark until any press."),
    KEY_SELECT("key_select", "The Karoo's own keys", "Lower right", "Select. In a ride: pause, and on again."),
    KEY_BACK("key_back", "The Karoo's own keys", "Lower left", "Back. In a ride: a lap. In a pause: end it?"),
    GEAR_UP("gear_up", "Trainer", "Harder gear", "One virtual gear. Nothing outdoors."),
    GEAR_DOWN("gear_down", "Trainer", "Easier gear", "One virtual gear. Nothing outdoors."),
    NONE("none", "Off", "Nothing", "This press does nothing.");

    /** Needs WRITE_SECURE_SETTINGS, which only a computer can give. */
    val needsSettings get() = this == RAIN_LOCK || this == BATTERY_SAVE

    /** Still done on a dark screen; any other press then only wakes it. */
    val worksInTheDark get() = this == RAIN_LOCK || this == BATTERY_SAVE || this == GEAR_UP || this == GEAR_DOWN || this == BELL

    /** What to ask of the Karoo, if it does this one by itself and there is something to do in this state of the ride. */
    fun effect(ride: RideState): KarooEffect? = when (this) {
        PAGE_BACK -> PerformHardwareAction.TopLeftPress
        PAGE_NEXT -> PerformHardwareAction.TopRightPress
        KEY_BACK -> PerformHardwareAction.BottomLeftPress
        KEY_SELECT -> PerformHardwareAction.BottomRightPress
        CONTROL_CENTER -> PerformHardwareAction.ControlCenterComboPress
        DRAWER -> PerformHardwareAction.DrawerActionComboPress
        LAP -> MarkLap
        // Auto Pause ends by itself; pressed then, it becomes a real pause.
        PAUSE -> when (ride) { RideState.Recording -> PauseRide; is RideState.Paused -> if (ride.auto) PauseRide else ResumeRide; RideState.Idle -> null }
        BELL -> RING
        ZOOM_IN -> ZoomPage(true)
        ZOOM_OUT -> ZoomPage(false)
        SHOW_MAP -> ShowMapPage(false)
        SCREEN_OFF -> TurnScreenOff
        PIN, RAIN_LOCK, BATTERY_SAVE, GEAR_UP, GEAR_DOWN, NONE -> null
    }

    companion object {
        fun of(id: String?): Action? = entries.firstOrNull { it.id == id }

        /** A bicycle bell for the Karoo's beeper: two quick trills. */
        val RING = PlayBeepPattern(List(2) { List(3) { listOf(tone(2700, 45), tone(3200, 45)) }.flatten() + tone(null, 110) }.flatten().dropLast(1))
        private fun tone(hz: Int?, ms: Int) = PlayBeepPattern.Tone(hz, ms)
    }
}

/** The three kinds of press a Smart Button knows. */
enum class Press(val type: String, val label: String, val words: String) {
    CLICK("SINGLE", "click", "One click"),
    DOUBLE("DOUBLE", "double", "Two quick clicks"),
    HOLD("LONG", "hold", "Press and hold"),
}

/**
 * The two Smart Buttons and their three presses. MyCampy's mode "ANT Shifting Profile" sends the
 * left button on ANT channel 3 and the right on 4. The defaults are the setup ridden since
 * 28.11.2026.
 */
object Slots {
    data class Slot(val left: Boolean, val press: Press, val default: Action) {
        /** The groupset's name for this button: ANT channel 3 or 4. */
        val button get() = if (left) "ANT_3" else "ANT_4"
        val key get() = "btn_${button}_${press.type}"
        val side get() = if (left) "Left" else "Right"
        val label get() = "$side ${press.label}"
    }

    val all = listOf(
        Slot(true, Press.CLICK, Action.PAGE_BACK),
        Slot(false, Press.CLICK, Action.PAGE_NEXT),
        Slot(true, Press.DOUBLE, Action.ZOOM_OUT),
        Slot(false, Press.DOUBLE, Action.ZOOM_IN),
        Slot(true, Press.HOLD, Action.BATTERY_SAVE),
        Slot(false, Press.HOLD, Action.RAIN_LOCK),
    )

    fun find(button: String, type: String): Slot? = all.firstOrNull { it.button == button && it.press.type == type }
    fun find(left: Boolean, press: Press): Slot = all.first { it.left == left && it.press == press }
}

/** Whether the presses can be heard, and if not, why. */
enum class Hearing(val short: String, val about: String) {
    STARTING("Starting", "Choose any ride profile once: that starts the add-on."),
    OFF("Switched off", "The Smart Buttons are switched off here."),
    NOT_ALLOWED("Not allowed yet", "The Karoo has to allow it once, from a computer."),
    RESTART("Restart the Karoo", "It is allowed now, and starts to work after one restart of the Karoo."),
    OTHER_ADDON("Another add-on has them", "The GTA VI map add-on (karoo-neon-map) reads the buttons. With both, every press would happen twice."),
    FAILING("Can't hear them", "The Karoo's log can't be read. Restart the Karoo; if that doesn't help, please report it."),
    LISTENING("Listening", "Each press is heard and does what is chosen here.");

    val ok get() = this == LISTENING
}

/**
 * The groupset as the Karoo's own sensor sees it. AWAY: paired, but the Karoo isn't listening. It
 * looks for its sensors when the Ride screen opens or the screen wakes, for two minutes, and
 * nothing an add-on asks for makes it look (Karoo 3, 22.12.2026).
 */
enum class Groupset {
    UNKNOWN, SEARCHING, HERE, AWAY, MISSING;

    companion object {
        /** From the gear's stream, and whether the Karoo has a groupset among its sensors (null: it didn't say). */
        fun of(gear: StreamState, paired: Boolean?): Groupset = when (gear) {
            is StreamState.Streaming -> HERE
            StreamState.Searching -> SEARCHING
            StreamState.NotAvailable -> if (paired == false) MISSING else AWAY
            StreamState.Idle -> UNKNOWN
        }
    }
}

/** The five levels of a battery, in the Karoo's order (0 = new) and the groupset's own (1 = new). */
enum class Battery(val short: String) {
    NEW("full"), GOOD("good"), OK("OK"), LOW("low"), CRITICAL("empty");

    val low get() = this == LOW || this == CRITICAL

    /** Out of five. */
    val bars get() = entries.size - ordinal

    companion object {
        fun of(value: Double?): Battery? = value?.toInt()?.let { entries.getOrNull(it) }
    }
}

/**
 * Campagnolo Smart Buttons on the Karoo, by reading the Karoo's own log.
 *
 * With "ANT Shifting Profile" the groupset sends each press through the ANT+ shifting profile.
 * The Karoo's sensor service reads it and logs it:
 *
 *     Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_3, shiftingPressType=SINGLE, functionSetName=null))
 *
 * but its own button setup ("Configure Functions" on the Karoo 2, "Configure Controls" on the
 * Karoo 3) never takes a Campagnolo press, so nothing happens. This reads those lines as they come
 * and does what the rider chose. It needs READ_LOGS, granted once over adb; Rain Lock, Battery
 * Save and the Karoo 2's button switch also need WRITE_SECURE_SETTINGS.
 */
class SmartButtons(
    private val context: Context,
    private val handler: Handler,
    private val prefs: Prefs,
    private val dispatch: (KarooEffect) -> Boolean,
    private val shift: (Int) -> Unit,
    private val dropPin: () -> Unit,
    private val onCharge: (ButtonWatcher.PartCharge) -> Unit,
) {
    /** Whether a ride is on, for [Action.PAUSE]. */
    var ride: RideState = RideState.Idle

    private val watcher = ButtonWatcher({ m -> handler.post { onMessage(m) } }, { press -> handler.post { onReport(press) } }, { c -> handler.post { onCharge(c) } })
    private val once = OnePress()
    private var watching = false
    private var keepingSwitch = false

    private fun allowed(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Starts or stops reading by the switch on the screen and what has been granted. */
    fun evaluate() {
        val logs = allowed(Manifest.permission.READ_LOGS)
        val other = otherReader()
        val want = prefs.smartButtons && logs && !other
        if (want && !watching) { watcher.start(); watching = true }
        if (!want && watching) { watcher.stop(); watching = false }
        Live.mayReadLog = logs
        Live.maySwitch = allowed(Manifest.permission.WRITE_SECURE_SETTINGS)
        Live.hearing = when {
            !prefs.smartButtons -> Hearing.OFF
            other -> Hearing.OTHER_ADDON
            !logs || SWITCH_NEEDED && !Live.maySwitch && Settings.Secure.getInt(context.contentResolver, FUN_BUTTONS, 0) != 1 -> Hearing.NOT_ALLOWED
            !LogAccess.inEffect() -> Hearing.RESTART
            watcher.failing -> Hearing.FAILING
            else -> Hearing.LISTENING
        }
        if (want && SWITCH_NEEDED && !keepingSwitch) {
            context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(FUN_BUTTONS), false, switchObserver)
            keepingSwitch = true
        }
        if (keepingSwitch && Live.maySwitch) keepSwitchOn("it was off")
        if (!want && keepingSwitch) {
            context.contentResolver.unregisterContentObserver(switchObserver)
            keepingSwitch = false
        }
    }

    fun stop() {
        if (watching) watcher.stop()
        watching = false
        if (keepingSwitch) context.contentResolver.unregisterContentObserver(switchObserver)
        keepingSwitch = false
        for (t in toggles.values) context.contentResolver.unregisterContentObserver(t.observer)
        toggles.clear()
    }

    /**
     * Another add-on reading the same lines (the GTA VI map add-on, also published as
     * karoo-neon-map, did this before): if both act, every press happens twice.
     */
    private fun otherReader(): Boolean =
        try { context.packageManager.checkPermission(Manifest.permission.READ_LOGS, OTHER_READER) == PackageManager.PERMISSION_GRANTED } catch (e: Exception) { false }

    /** The groupset's own message about a press, and the Karoo's reports of it: [OnePress] makes one press of them. */
    private fun onMessage(m: ButtonWatcher.Message) {
        once.message(m, SystemClock.elapsedRealtime())?.let(::onPress)
    }

    private fun onReport(press: ButtonWatcher.Heard) {
        if (!once.report(press, SystemClock.elapsedRealtime())) return
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, OnePress.BURST_MS)
    }

    private val settle = Runnable { once.settled()?.let(::onPress) }

    private fun onPress(heard: ButtonWatcher.Heard) {
        val slot = Slots.find(heard.button, heard.type)
        if (slot != null) pressed(slot) else Timber.i("%s: smart button %s %s: unknown", TAG, heard.button, heard.type)
    }

    /** A Smart Button was pressed, heard in the Karoo's log or, indoors, over Bluetooth. */
    fun pressed(slot: Slots.Slot) {
        val action = prefs.action(slot)
        Live.press(slot, action)
        Timber.i("%s: smart button %s: %s%s", TAG, slot.label, action, if (Live.screenOpen) " (shown on our screen, not done)" else "")
        // On our own screen a press is tried out: it lights up there and does nothing else.
        if (action == Action.NONE || Live.screenOpen) return
        // Like the Karoo's own buttons, a press on a dark screen (Battery Save turns it off) only
        // wakes it, so the rider sees the page before anything changes. Rain Lock, Battery Save
        // and the gears still work in the dark.
        val awake = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        if (!awake && !action.worksInTheDark) {
            dispatch(TurnScreenOn)
            Timber.i("%s: screen was off: woken, %s not done", TAG, action)
            return
        }
        perform(action)
    }

    /** One action, from a Smart Button or from a button set up in the Karoo (bonus action). */
    fun perform(a: Action) {
        when (a) {
            Action.NONE -> {}
            Action.RAIN_LOCK -> toggle(RAIN_LOCK, a.label)
            Action.BATTERY_SAVE -> toggle(BATTERY_SAVE, a.label)
            Action.PIN -> dropPin()
            Action.GEAR_UP -> shift(1)
            Action.GEAR_DOWN -> shift(-1)
            else -> a.effect(ride)?.let(dispatch) ?: Live.say("${a.label}: nothing to do, ride ${Live.ride}")
        }
    }

    /**
     * Rain Lock and Battery Save are each one global setting, 0 off and 1 on; the Karoo watches
     * them and does the rest. The Karoo 2 lets an add-on read them; the Karoo 3 (Android 12)
     * does not. There the system itself tells about Rain Lock, and for Battery Save
     * [BlindSwitch] keeps track.
     */
    private class Toggle(val switch: BlindSwitch, val observer: ContentObserver)
    private val toggles = HashMap<String, Toggle>()

    private fun toggle(name: String, what: String) {
        if (!allowed(Manifest.permission.WRITE_SECURE_SETTINGS)) { Live.say("$what is not allowed yet: see Set-up"); return }
        val now = isOn(name)
        val on = if (now == null) blind(name).toggle() else !now.also { write(name, !it) }
        Live.say("$what ${if (on) "on" else "off"} by button")
    }

    private fun isOn(name: String): Boolean? = try {
        Settings.Global.getInt(context.contentResolver, name, 0) == 1
    } catch (e: SecurityException) {
        if (name == RAIN_LOCK) touchLocked() else null
    }

    /**
     * Whether the touch screen is locked, as the Karoo 3's system keeps it for itself: "1" with
     * Rain Lock on, on the Ride screen (elsewhere always "0", and there it locks nothing).
     */
    private fun touchLocked(): Boolean? = try {
        val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        when (get.invoke(null, TOUCH_LOCKED)) { "1" -> true; "0" -> false; else -> null }
    } catch (e: Exception) { null }

    /** Returns whether that changed anything: Android answers with the place it wrote to, or nothing. */
    private fun write(name: String, on: Boolean): Boolean {
        val row = ContentValues()
        row.put(Settings.Global.NAME, name)
        row.put(Settings.Global.VALUE, if (on) "1" else "0")
        return context.contentResolver.insert(Settings.Global.CONTENT_URI, row) != null
    }

    /** From the start of the service, so a change made by hand before the first press is seen too. */
    fun watchToggles() {
        for (name in listOf(RAIN_LOCK, BATTERY_SAVE)) if (isOn(name) == null) blind(name)
    }

    /** The Ride screen shows a page. */
    fun pageShown() {
        val me = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        val heldBack = me.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        for (t in toggles.values) t.switch.pageShown(heldBack)
        if (toggles.isNotEmpty()) Timber.i("%s: page shown, our importance %d", TAG, me.importance)
    }

    private fun blind(name: String): BlindSwitch = toggles.getOrPut(name) {
        val s = BlindSwitch({ on -> write(name, on) }, SystemClock::elapsedRealtime)
        val seen = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                s.changed()
                Timber.i("%s: %s written, should be %s", TAG, name, if (s.on) "on" else "off")
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(name), false, seen)
        Toggle(s, seen)
    }.switch

    /**
     * The Karoo 2 only hears the buttons with `feature.fun_buttons` = 1, and Hammerhead's online
     * check-in writes it back to 0 (only the Karoo 3 is meant to have it). So it is put back at
     * start and whenever it changes. The Karoo 3 hears them with it at 0 and is left alone.
     */
    private val switchObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = keepSwitchOn("it changed")
    }

    private fun keepSwitchOn(why: String) {
        val value = Settings.Secure.getInt(context.contentResolver, FUN_BUTTONS, 0)
        if (value == 1) return
        Live.say(try {
            Settings.Secure.putInt(context.contentResolver, FUN_BUTTONS, 1)
            "Karoo 2: button switch put back on ($why, was $value)"
        } catch (e: SecurityException) {
            "Karoo 2: its button switch is off and may not be put back yet: see Set-up"
        })
    }

    companion object {
        private const val RAIN_LOCK = "disable_in_ride_touch"      // Settings.Global
        private const val BATTERY_SAVE = "endurance_mode"           // Settings.Global
        private const val TOUCH_LOCKED = "persist.sys.in_ride_touch"
        private const val FUN_BUTTONS = "feature.fun_buttons"       // Settings.Secure
        private const val OTHER_READER = "local.karoo.gtavimap"     // karoo-neon-map
        private val SWITCH_NEEDED = !Build.MODEL.equals("k24", ignoreCase = true)   // k24 = Karoo 3
    }
}

/**
 * A press is in the Karoo's log twice: first the groupset's radio message, a few ms later the
 * Karoo's own report. The message decides, because after a pause the reports are not what was
 * pressed (Karoo 3, 22.12.2026):
 *  - if the Karoo has no older count of presses, it only takes the count and reports nothing;
 *  - if it has one, it reports all presses it thinks it missed, five at most, in the order they
 *    were made: old ones and empty places first, the new one last. Until 0.9 the first of them was
 *    taken for the new one, so a hold for Rain Lock did nothing, or a click did what an older press
 *    was for (seen on the Karoo 2 as well).
 * The reports count when no message comes with them, should a Karoo not log its radio: then the
 * last one, once no other has followed for a moment.
 */
class OnePress {
    private var count: Int? = null
    private var messageAt: Long? = null
    private var waiting: ButtonWatcher.Heard? = null

    /** A message about a press. The press to do now, or null when it is the same message again. */
    fun message(m: ButtonWatcher.Message, nowMs: Long): ButtonWatcher.Heard? {
        // The groupset counts to 15 and starts at 0 after a sleep, so after a while the same count
        // is a new press all the same.
        val again = m.count == count && messageAt?.let { nowMs - it < SAME_MS } == true
        count = m.count
        messageAt = nowMs
        waiting = null
        return m.press.takeUnless { again }
    }

    /** The Karoo reports a press. True when no message came with it: ask [settled] after [BURST_MS]. */
    fun report(press: ButtonWatcher.Heard, nowMs: Long): Boolean {
        if (messageAt?.let { nowMs - it < REPORT_MS } == true) return false
        waiting = press
        return true
    }

    /** The last press reported without a message, to do now. */
    fun settled(): ButtonWatcher.Heard? = waiting.also { waiting = null }

    companion object {
        const val SAME_MS = 120_000L
        const val REPORT_MS = 1_000L
        /** The reports of a burst come within a few ms; two real presses are 400 ms apart or more. */
        const val BURST_MS = 80L
    }
}

/**
 * Whether READ_LOGS already works for this process. It comes with a Unix group ("log", 1007) that
 * a process only gets when it starts: granted later, the log looks empty until a restart.
 */
object LogAccess {
    private const val LOG_GROUP = "1007"

    fun inEffect(): Boolean = try { hasLogGroup(File("/proc/self/status").readText()) } catch (e: Exception) { true }

    fun hasLogGroup(status: String): Boolean =
        status.lineSequence().firstOrNull { it.startsWith("Groups:") }?.substringAfter(":")?.trim()?.split(Regex("\\s+"))?.contains(LOG_GROUP) ?: false
}

/**
 * Reads the Karoo's log for Smart Button presses ("ButtonPressReceived"), on its own thread.
 * Seen on the Karoo 2 (1.613) and the Karoo 3 (1.674). On the way it hears how full the
 * groupset's batteries are: it says so for each part about three times a minute.
 */
class ButtonWatcher(private val onMessage: (Message) -> Unit, private val onPress: (Heard) -> Unit, private val onCharge: (PartCharge) -> Unit = {}) {

    data class Heard(val sensor: String, val button: String, val type: String, val atMs: Long)

    /** The groupset's radio message about its newest press, with its count of presses. */
    data class Message(val count: Int, val press: Heard)

    /** The groupset's radio message about the battery of one of its parts. */
    data class PartCharge(val sensor: String, val part: Part, val charge: Charge)

    @Volatile private var running = false
    @Volatile private var process: Process? = null
    private var thread: Thread? = null
    @Volatile private var shortLives = 0
    @Volatile private var startedAt = 0L

    /** Reading the log broke off at once, twice or more in a row, and doesn't go now either. */
    val failing get() = shortLives >= 2 && (process == null || SystemClock.elapsedRealtime() - startedAt < SHORT_MS)

    fun start() {
        if (running) return
        running = true
        shortLives = 0
        thread = Thread({ loop() }, "Campy-buttons").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        process?.destroy()
        thread?.interrupt()
        thread = null
    }

    private fun loop() {
        while (running) {
            startedAt = SystemClock.elapsedRealtime()
            val old = OldLines(System.currentTimeMillis(), startedAt)
            try {
                // -T 1: start at the end of the log; what was already there is skipped below.
                val p = ProcessBuilder("logcat", "-b", "main", "-v", "epoch", "-T", "1", "-e", FILTER)
                    .redirectErrorStream(true)
                    .start()
                process = p
                Timber.i("%s: listening for Smart Button presses", TAG)
                BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        val now = SystemClock.elapsedRealtime()
                        val message = parseMessage(line)
                        if (message != null && !old.contains(message.press.atMs, now)) onMessage(message)
                        if (message == null) parseCharge(line)?.let(onCharge)
                        val heard = parse(line) ?: continue
                        if (!old.contains(heard.atMs, now)) onPress(heard)
                    }
                }
            } catch (e: Exception) {
                if (running) Timber.w(e, "%s: reading the log for buttons failed", TAG)
            } finally {
                process?.destroy()
                process = null
            }
            // A reader that ran for a while and broke off is started again at once, so hardly a
            // press is missed; one that never gets going is tried every few seconds.
            val short = SystemClock.elapsedRealtime() - startedAt < SHORT_MS
            shortLives = if (short) shortLives + 1 else 0
            if (running) {
                try { Thread.sleep(if (short) RESTART_MS else 300L) } catch (e: InterruptedException) { return }
            }
        }
    }

    /**
     * Tells the lines that were in the log before reading began from new presses. Only by the
     * clock at first: the Karoo sets its clock after starting, once 34 s back (22.12.2026), and
     * until 0.9 every press was then taken for an old one until the clock had caught up.
     */
    class OldLines(private val startWallMs: Long, private val startUpMs: Long) {
        fun contains(lineAtMs: Long, nowUpMs: Long) = nowUpMs - startUpMs < SETTLE_MS && lineAtMs < startWallMs
    }

    companion object {
        /**
         * What logcat lets through: the Karoo's report of a press, and pages 2 (presses) and 52
         * (batteries) of the ANT+ shifting profile (device type 0x22) as the Karoo's radio logs
         * them; the Karoo 2 puts [A4] in front.
         * One pattern that begins with a plain R, because logcat tries it at every letter of every
         * line: as two patterns side by side the reader took three times the processor time of
         * 0.9, like this about one and a half times (Karoo 3, 22.12.2026).
         */
        const val FILTER = """R(?:eceived\(.*AntButtonPress|x (?:\[A4\])?\[11\]\[4E\]\[..\]\[[05]2\].{28}\[C0\]\[..\]\[..\]\[22\])"""
        private const val RESTART_MS = 5_000L
        private const val SHORT_MS = 10_000L
        /** The lines already in the log come at once when reading begins. */
        const val SETTLE_MS = 2_000L
        private val LINE = Regex(
            """^\s*(\d+)\.(\d{3})\s.*ButtonPressReceived\(([^,]+), AntButtonPress\(button=(ANT_\d+), shiftingPressType=(SINGLE|DOUBLE|LONG)"""
        )

        private val MESSAGE_LINE = Regex(
            """^\s*(\d+)\.(\d{3})\s.*Rx (?:\[A4\])?\[11\]\[4E\]\[..\]\[02\]\[(..)\]\[(.)(.)\](?:\[..\]){5}\[C0\]\[(..)\]\[(..)\]\[22\]\[(..)\]"""
        )
        private val KINDS = mapOf("0" to "SINGLE", "1" to "DOUBLE", "2" to "LONG")
        private val CHARGE_LINE = Regex(
            """^\s*(\d+)\.(\d{3})\s.*Rx (?:\[A4\])?\[11\]\[4E\]\[..\]\[52\]\[..\]\[(.).\](?:\[..\]){4}\[(.).\]\[C0\]\[(..)\]\[(..)\]\[22\]\[(..)\]"""
        )

        /**
         * The radio message about a press, or null for any other line: page 2, the count of
         * presses, the last five presses with the newest first, 0. A press is one byte, the kind
         * and the channel of the button: 0x03 a click on the left one, 0x24 a hold on the right.
         */
        fun parseMessage(line: String): Message? {
            val (sec, ms, count, kind, channel, low, high, trans) = (MESSAGE_LINE.find(line) ?: return null).destructured
            val type = KINDS[kind] ?: return null
            val sensor = "${(high + low).toInt(16)}-34-${trans.toInt(16)}"
            return Message(count.toInt(16), Heard(sensor, "ANT_${channel.toInt(16)}", type, sec.toLong() * 1000 + ms.toLong()))
        }

        /**
         * The radio message about a battery, or null for any other line: page 52, which part of how
         * many (0x23: the second kind, the rear derailleur, of three), hours in use, volts, and the
         * level in three bits: 1 new to 5 critical, 7 not known (the levers after a pause).
         */
        fun parseCharge(line: String): PartCharge? {
            if ("][52][" !in line) return null
            val (sec, ms, part, level, low, high, trans) = (CHARGE_LINE.find(line) ?: return null).destructured
            val battery = Battery.entries.getOrNull((level.toInt(16) and 7) - 1) ?: return null
            return PartCharge("${(high + low).toInt(16)}-34-${trans.toInt(16)}", Part.of(part.toInt(16)) ?: return null, Charge(battery, sec.toLong() * 1000 + ms.toLong()))
        }

        /** One log line in `logcat -v epoch` form, or null when it is not a button press. */
        fun parse(line: String): Heard? {
            val m = LINE.find(line) ?: return null
            val (sec, ms, sensor, button, type) = m.destructured
            return Heard(sensor.trim(), button, type, sec.toLong() * 1000 + ms.toLong())
        }
    }
}
