package local.karoo.campy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import android.provider.Settings
import io.hammerhead.karooext.models.KarooEffect
import io.hammerhead.karooext.models.MarkLap
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.TurnScreenOn
import io.hammerhead.karooext.models.ZoomPage
import timber.log.Timber
import java.io.BufferedReader
import java.io.InputStreamReader

/** What a Smart Button press (or a button set up in the Karoo itself) can do. */
enum class Action(val id: String, val label: String, val about: String) {
    NONE("none", "nothing", "This press does nothing."),
    PAGE_BACK("page_back", "previous page", "Back to the previous page of the ride screen."),
    PAGE_NEXT("page_next", "next page", "On to the next page of the ride screen."),
    ZOOM_IN("zoom_in", "zoom in", "Brings the map closer."),
    ZOOM_OUT("zoom_out", "zoom out", "Shows more of the map."),
    CONTROL_CENTER("control_center", "Control Center", "Opens the Karoo's panel that comes down from the top of the screen."),
    RAIN_LOCK("rain_lock", "Rain Lock on/off", "The touch screen ignores rain and gloves until the same press again."),
    BATTERY_SAVE("battery_save", "Battery Save on/off", "The screen goes dark to save battery until the same press again."),
    LAP("lap", "lap", "Marks a lap."),
    GEAR_UP("gear_up", "virtual gear harder (indoor)", "One gear harder on the trainer; nothing outdoors."),
    GEAR_DOWN("gear_down", "virtual gear easier (indoor)", "One gear easier on the trainer; nothing outdoors.");

    companion object {
        fun of(id: String?): Action? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The two Smart Buttons and their three presses. MyCampy's mode "ANT Shifting Profile" sends the
 * left button on ANT channel 3 and the right on 4. The defaults are the setup ridden since
 * 28.11.2026.
 */
object Slots {
    data class Slot(val button: String, val type: String, val label: String, val default: Action) {
        val key get() = "btn_${button}_$type"
    }

    val all = listOf(
        Slot("ANT_3", "SINGLE", "Left click", Action.PAGE_BACK),
        Slot("ANT_4", "SINGLE", "Right click", Action.PAGE_NEXT),
        Slot("ANT_3", "DOUBLE", "Left double", Action.ZOOM_OUT),
        Slot("ANT_4", "DOUBLE", "Right double", Action.ZOOM_IN),
        Slot("ANT_3", "LONG", "Left long", Action.BATTERY_SAVE),
        Slot("ANT_4", "LONG", "Right long", Action.RAIN_LOCK),
    )

    fun find(button: String, type: String): Slot? = all.firstOrNull { it.button == button && it.type == type }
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
) {
    private val watcher = ButtonWatcher { press -> handler.post { onPress(press) } }
    private var watching = false
    private var keepingSwitch = false

    /** Starts or stops reading by the switch on the screen and what has been granted. */
    fun evaluate() {
        val logs = context.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
        val other = otherReader()
        val want = prefs.smartButtons && logs && other == null
        Live.buttons = when {
            !prefs.smartButtons -> "switched off"
            !logs -> "off: not allowed to see the presses yet"
            other != null -> "off: $other already reads the buttons (both would act on each press)"
            else -> "listening"
        }
        val settings = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        Live.buttonsNeed = if (other != null) "" else listOfNotNull(
            "READ_LOGS".takeIf { !logs }, "WRITE_SECURE_SETTINGS".takeIf { !settings },
        ).joinToString("\n") { "adb shell pm grant ${context.packageName} android.permission.$it" }
        if (want && !watching) { watcher.start(); watching = true }
        if (!want && watching) { watcher.stop(); watching = false }
        if (want && SWITCH_NEEDED && !keepingSwitch) {
            context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(FUN_BUTTONS), false, switchObserver)
            keepingSwitch = true
            keepSwitchOn("start")
        }
        if (!want && keepingSwitch) {
            context.contentResolver.unregisterContentObserver(switchObserver)
            keepingSwitch = false
        }
        if (!SWITCH_NEEDED) Live.buttonSwitch = "Karoo 3: hears the buttons without the switch"
    }

    fun stop() {
        if (watching) watcher.stop()
        watching = false
        if (keepingSwitch) context.contentResolver.unregisterContentObserver(switchObserver)
        keepingSwitch = false
    }

    /**
     * Another add-on reading the same lines (the GTA VI map add-on, also published as
     * karoo-neon-map, did this before): if both act, every press happens twice.
     */
    private fun otherReader(): String? = OTHER_READERS.entries.firstOrNull { (pkg, _) ->
        try { context.packageManager.checkPermission(Manifest.permission.READ_LOGS, pkg) == PackageManager.PERMISSION_GRANTED } catch (e: Exception) { false }
    }?.value

    private fun onPress(press: ButtonWatcher.Press) {
        val slot = Slots.find(press.button, press.type)
        val action = slot?.let { prefs.action(it) } ?: Action.NONE
        Live.lastButton = "${slot?.label ?: "${press.button} ${press.type.lowercase()}"}: ${action.label}"
        Timber.i("%s: smart button %s %s: %s", TAG, press.button, press.type, action)
        if (action == Action.NONE) return
        // Like the Karoo's own buttons, a press on a dark screen (Battery Save turns it off) only
        // wakes it, so the rider sees the page before anything changes. Rain Lock, Battery Save
        // and the gears still work in the dark.
        val awake = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        if (!awake && action !in setOf(Action.RAIN_LOCK, Action.BATTERY_SAVE, Action.GEAR_UP, Action.GEAR_DOWN)) {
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
            Action.PAGE_BACK -> dispatch(PerformHardwareAction.TopLeftPress)
            Action.PAGE_NEXT -> dispatch(PerformHardwareAction.TopRightPress)
            Action.ZOOM_IN -> dispatch(ZoomPage(true))
            Action.ZOOM_OUT -> dispatch(ZoomPage(false))
            Action.CONTROL_CENTER -> dispatch(PerformHardwareAction.ControlCenterComboPress)
            Action.RAIN_LOCK -> toggle(RAIN_LOCK, "Rain Lock")
            Action.BATTERY_SAVE -> toggle(BATTERY_SAVE, "Battery Save")
            Action.LAP -> dispatch(MarkLap)
            Action.GEAR_UP -> shift(1)
            Action.GEAR_DOWN -> shift(-1)
        }
    }

    /**
     * Rain Lock and Battery Save are each one global setting, 0 off and 1 on; the Karoo watches
     * them and does the rest. Android 12 (the Karoo 3) won't let an ordinary app read them, so then
     * it goes by the value written last (off at first).
     */
    private val lastWritten = mutableMapOf<String, Int>()

    private fun toggle(name: String, what: String) {
        val resolver = context.contentResolver
        val on = try {
            Settings.Global.getInt(resolver, name, 0) == 1
        } catch (e: SecurityException) {
            lastWritten[name] == 1
        }
        try {
            val next = if (on) 0 else 1
            Settings.Global.putInt(resolver, name, next)
            lastWritten[name] = next
            Live.say("$what ${if (next == 1) "on" else "off"} by button")
        } catch (e: SecurityException) {
            Live.say("$what needs WRITE_SECURE_SETTINGS (adb, see README)")
        }
    }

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
        if (value == 1) { Live.buttonSwitch = "Karoo 2: button switch on"; return }
        Live.buttonSwitch = try {
            Settings.Secure.putInt(context.contentResolver, FUN_BUTTONS, 1)
            "Karoo 2: button switch put back on ($why, was $value)"
        } catch (e: SecurityException) {
            "Karoo 2: button switch is off and can't be put back: WRITE_SECURE_SETTINGS not granted"
        }
        Timber.i("%s: %s", TAG, Live.buttonSwitch)
    }

    companion object {
        private const val RAIN_LOCK = "disable_in_ride_touch"      // Settings.Global
        private const val BATTERY_SAVE = "endurance_mode"           // Settings.Global
        private const val FUN_BUTTONS = "feature.fun_buttons"       // Settings.Secure
        private val SWITCH_NEEDED = !Build.MODEL.equals("k24", ignoreCase = true)   // k24 = Karoo 3
        private val OTHER_READERS = mapOf("local.karoo.gtavimap" to "the GTA VI map add-on (karoo-neon-map)")
    }
}

/**
 * Reads the Karoo's log for Smart Button presses ("ButtonPressReceived"), on its own thread.
 * Seen on the Karoo 2 (1.613) and the Karoo 3 (5.12.2026).
 */
class ButtonWatcher(private val onPress: (Press) -> Unit) {

    data class Press(val sensor: String, val button: String, val type: String, val atMs: Long)

    @Volatile private var running = false
    @Volatile private var process: Process? = null
    private var thread: Thread? = null
    private val bursts = BurstFilter(BURST_MS)

    fun start() {
        if (running) return
        running = true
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
            val startMs = System.currentTimeMillis()
            try {
                // -T 1: start at the end of the log; lines older than now are skipped below.
                val p = ProcessBuilder("logcat", "-b", "main", "-v", "epoch", "-T", "1", "-e", MARKER)
                    .redirectErrorStream(true)
                    .start()
                process = p
                Timber.i("%s: listening for Smart Button presses", TAG)
                BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        val press = parse(line) ?: continue
                        if (press.atMs < startMs) continue
                        if (!bursts.accept(press.atMs)) {
                            Timber.i("%s: %s %s dropped: an older press repeated in a burst", TAG, press.button, press.type)
                            continue
                        }
                        onPress(press)
                    }
                }
            } catch (e: Exception) {
                if (running) Timber.w(e, "%s: reading the log for buttons failed", TAG)
            } finally {
                process?.destroy()
                process = null
            }
            if (running) {
                try { Thread.sleep(RESTART_MS) } catch (e: InterruptedException) { return }
            }
        }
    }

    /**
     * The groupset's radio page carries its last few presses and a 4-bit counter. After a pause
     * the Karoo has lost the counter and reports several at once, newest first, all within a few
     * hundredths of a second (seen 28.11.2026: bursts of 2 to 4 after 15 s or more without a
     * press). Only the first of such a burst is the rider's new press.
     */
    class BurstFilter(private val windowMs: Long) {
        private var lastAcceptedAt: Long? = null

        fun accept(atMs: Long): Boolean {
            val before = lastAcceptedAt
            if (before != null && atMs - before in 0 until windowMs) return false
            lastAcceptedAt = atMs
            return true
        }
    }

    companion object {
        const val MARKER = "ButtonPressReceived"
        private const val RESTART_MS = 5_000L
        const val BURST_MS = 150L
        private val LINE = Regex(
            """^\s*(\d+)\.(\d{3})\s.*ButtonPressReceived\(([^,]+), AntButtonPress\(button=(ANT_\d+), shiftingPressType=(SINGLE|DOUBLE|LONG)"""
        )

        /** One log line in `logcat -v epoch` form, or null when it is not a button press. */
        fun parse(line: String): Press? {
            val m = LINE.find(line) ?: return null
            val (sec, ms, sensor, button, type) = m.destructured
            return Press(sensor.trim(), button, type, sec.toLong() * 1000 + ms.toLong())
        }
    }
}
