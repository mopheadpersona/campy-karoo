package local.karoo.campy

import android.content.Context
import android.os.SystemClock
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

const val TAG = "Campy"

/**
 * What the add-on is doing right now, for its screen and its data fields. The service and the
 * screen run in the same process, so a plain object will do.
 */
object Live {
    /** Pretend the Indoor profile is on (the screen's desk-test switch). Never saved. */
    @Volatile var deskTest = false

    @Volatile var profile = "none yet"
    @Volatile var indoor = false
    @Volatile var ride = "Idle"
    @Volatile var active = false

    @Volatile var trainer = "off"
    @Volatile var trainerReady = false
    @Volatile var levers = "off"
    @Volatile var leversReady = false
    /** Seconds until the derailleur shifts for real again after the indoor mode; 0 when it does. */
    @Volatile var shiftsIn = 0
    @Volatile var lastLevers = ""

    @Volatile var gear = 0
    @Volatile var gearCount = 0
    @Volatile var ratio = 0.0
    @Volatile var mode = "off"                  // "ERG 210 W", "FREE", "off"
    @Volatile var targetW: Int? = null
    @Volatile var stepLeft: Double? = null
    /** Seconds to the end of the whole workout, or null without one. */
    @Volatile var workoutLeft: Double? = null
    /** Why the gears don't work just now ("NO TRAINER", "NO LEVERS"), or empty. */
    @Volatile var problem = ""
    @Volatile var workout = "free ride"
    @Volatile var next = ""

    @Volatile var powerW: Int? = null
    @Volatile var cadence: Double? = null
    @Volatile var trainerKmh: Double? = null
    @Volatile var virtualKmh: Double? = null
    @Volatile var sim = ""
    /** Trainer's power against what the model expects in free ride, and the trainer weight that would match. */
    @Volatile var check = ""

    // Smart Buttons
    @Volatile var hearing = Hearing.STARTING
    /** Allowed over adb: to see the presses, and to switch Rain Lock and Battery Save. */
    @Volatile var mayReadLog = false
    @Volatile var maySwitch = false
    /** The add-on's own screen is in front: a press lights up there instead of doing something. */
    @Volatile var screenOpen = false
    /** What the Karoo says about the groupset; only asked while the screen is open or [gearFields] are shown. */
    @Volatile var groupset = Groupset.UNKNOWN
    /** The gear the chain is in, while the Karoo hears the groupset. */
    @Volatile var realGear: RealGear? = null
    /** The groupset's batteries, the last that was heard of each. */
    @Volatile var charges = Charges()
    /** How many fields on the page being shown want the real gear. */
    val gearFields = AtomicInteger()
    /** When the Ride screen last came to another page, on Android's clock since the start. */
    @Volatile var pageShownAt = 0L
    /** The cassette and the chainrings chosen on the screen. */
    @Volatile var cassette = ""
    @Volatile var rings = ""

    /** What was kept about the bike; the screen may be open before the service runs. */
    fun remember(p: Prefs) {
        cassette = p.cassette
        rings = p.rings
        if (charges.of.isEmpty()) charges = p.charges
    }
    /** The last press heard, and what it is set to. */
    @Volatile var lastPress: PressSeen? = null
    /** The last shift lever pressed in the indoor mode. */
    @Volatile var lastLever: LeverSeen? = null

    /** A newer version of the add-on, once GitHub has told of one ([Updates]). */
    @Volatile var newVersion: Version? = null

    data class PressSeen(val slot: Slots.Slot, val action: Action, val atUp: Long, val at: String)
    data class LeverSeen(val slot: Levers.Slot, val atUp: Long)

    fun press(slot: Slots.Slot, action: Action) {
        lastPress = PressSeen(slot, action, SystemClock.elapsedRealtime(), synchronized(lines) { time.format(Date()) })
    }

    fun lever(slot: Levers.Slot) { lastLever = LeverSeen(slot, SystemClock.elapsedRealtime()) }

    /** Things the service can be asked to do from the screen. */
    @Volatile var actions: Actions? = null

    interface Actions {
        fun shift(by: Int)
        fun settingsChanged()
    }

    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun say(s: String) {
        Timber.i("%s: %s", TAG, s)
        synchronized(lines) {
            lines.addFirst("${time.format(Date())}  $s")
            while (lines.size > 40) lines.removeLast()
        }
    }

    fun recent(): List<String> = synchronized(lines) { lines.toList() }
}

/** The add-on's settings. Most are set on its screen; the device names also over adb (README). */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("campy", Context.MODE_PRIVATE)

    /** Read the Smart Button presses from the Karoo's log and act on them. */
    var smartButtons: Boolean
        get() = p.getBoolean("smartButtons", true)
        set(v) = p.edit().putBoolean("smartButtons", v).apply()

    fun action(slot: Slots.Slot): Action = Action.of(p.getString(slot.key, null)) ?: slot.default
    fun setAction(slot: Slots.Slot, a: Action) = p.edit().putString(slot.key, a.id).apply()

    /**
     * Virtual gears in Indoor profiles (the trainer and the levers). Off until switched on: most
     * riders come for the Smart Buttons, and nobody's trainer should be taken over unasked.
     */
    var enabled: Boolean
        get() = p.getBoolean("enabled", false)
        set(v) = p.edit().putBoolean("enabled", v).apply()

    /** Use the groupset's levers for the virtual gears. */
    var useLevers: Boolean
        get() = p.getBoolean("useLevers", true)
        set(v) = p.edit().putBoolean("useLevers", v).apply()

    /** Part of the groupset's Bluetooth name; empty = never connect to it (found on the desk test). */
    var leversName: String
        get() = p.getString("leversName", "") ?: ""
        set(v) = p.edit().putString("leversName", v).apply()

    /** Part of the trainer's Bluetooth name; empty = the first FTMS trainer found. */
    var trainerName: String
        get() = p.getString("trainerName", "") ?: ""
        set(v) = p.edit().putString("trainerName", v).apply()

    /** Only Indoor profiles whose name contains this; empty = every Indoor profile. */
    var profileHas: String
        get() = p.getString("profileHas", "") ?: ""
        set(v) = p.edit().putString("profileHas", v).apply()

    /** The cassette and the chainrings on the bike ([Gearing]), "10-29" and "52/36"; empty until chosen. */
    var cassette: String
        get() = p.getString("cassette", "") ?: ""
        set(v) = p.edit().putString("cassette", v).apply()

    var rings: String
        get() = p.getString("rings", "") ?: ""
        set(v) = p.edit().putString("rings", v).apply()

    /** Look for a new version of the add-on once a day ([Updates]). */
    var updates: Boolean
        get() = p.getBoolean("updates", true)
        set(v) = p.edit().putBoolean("updates", v).apply()

    /** When GitHub last answered, by the clock. */
    var updatesAskedAt: Long
        get() = p.getLong("updatesAskedAt", 0L)
        set(v) = p.edit().putLong("updatesAskedAt", v).apply()

    /** The last version the rider was told about. */
    var updatesTold: Int
        get() = p.getInt("updatesTold", 0)
        set(v) = p.edit().putInt("updatesTold", v).apply()

    /** The groupset's batteries as last heard, kept for when it is asleep. */
    var charges: Charges
        get() = Charges.load(p.getString("charges", "") ?: "")
        set(v) = p.edit().putString("charges", v.save()).apply()

    /** For the virtual gears: the ring the chain is on while indoors. */
    var chainring: Int
        get() = p.getInt("chainring", 48)
        set(v) = p.edit().putInt("chainring", v).apply()

    /** Teeth of the cog on the trainer (the Zwift Cog). */
    var cog: Int
        get() = p.getInt("cog", 14)
        set(v) = p.edit().putInt("cog", v).apply()

    /** Rider's weight in kg; 0 = the Karoo's own rider profile. */
    var riderKg: Float
        get() = p.getFloat("riderKg", 0f)
        set(v) = p.edit().putFloat("riderKg", v).apply()

    var bikeKg: Float
        get() = p.getFloat("bikeKg", 8f)
        set(v) = p.edit().putFloat("bikeKg", v).apply()

    /** The weight the trainer's own simulation assumes; 75 kg until the desk test measures it. */
    var trainerKg: Float
        get() = p.getFloat("trainerKg", 75f)
        set(v) = p.edit().putFloat("trainerKg", v).apply()

    /** How much harder each virtual gear is than the one below, in percent ([Gears.STEPS]). */
    var gearStep: Int
        get() = p.getInt("gearStep", Gears.DEFAULT_STEP)
        set(v) = p.edit().putInt("gearStep", v).apply()

    /** How many virtual gears a lever button moves, plus is harder. */
    fun lever(slot: Levers.Slot): Int = p.getInt(slot.key, slot.default)
    fun setLever(slot: Levers.Slot, by: Int) = p.edit().putInt(slot.key, by).apply()

    /** The workout chosen: "" = free ride only, "asset:x.zwo" or a file name in the workouts folder. */
    var workout: String
        get() = p.getString("workout", "") ?: ""
        set(v) = p.edit().putString("workout", v).apply()
}
