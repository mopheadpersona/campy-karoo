package local.karoo.campy

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.ActiveRideProfile
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.ReleaseBluetooth
import io.hammerhead.karooext.models.RequestBluetooth
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.UserProfile
import timber.log.Timber
import java.io.File

/**
 * The Karoo starts this service because the manifest marks it as a Karoo extension. Two jobs:
 *
 * Smart Buttons, always ([SmartButtons]): each press of the groupset's two Smart Buttons (click,
 * double, long) does what the rider chose on the add-on's screen.
 *
 * Virtual gears, only while an Indoor profile is chosen (and the add-on is switched on) does it do anything:
 *  1. it connects to the trainer over Bluetooth FTMS and steers it: ERG for the workout's blocks,
 *     simulation with virtual gears for the free blocks (and for a ride without a workout);
 *  2. with the trainer connected, it connects to the groupset's levers, which puts the derailleur
 *     in its indoor mode; their presses change the virtual gear.
 * Leaving the Indoor profile lets go of both at once, so outdoors the derailleur always shifts.
 */
class CampyExtension : KarooExtension("campy", BuildConfig.VERSION_NAME), Live.Actions {
    private val thread = HandlerThread("campy").apply { start() }
    private val handler = Handler(thread.looper)
    private lateinit var karoo: KarooSystemService
    private lateinit var prefs: Prefs
    private lateinit var trainer: TrainerLink
    private lateinit var levers: LeversLink
    private lateinit var buttons: SmartButtons
    private var gears = Gears()
    private var ticks = 0

    private var profileIndoor = false
    private var profileName = ""
    private var recording = false
    private var bluetoothAsked = false
    private var riderKg = 75.0
    private var ftp = 200

    private var workout: Workout? = null
    private var workoutKey: String? = null
    private var elapsed = 0.0
    private var lastTick = 0L
    private var lastStep = -1
    private var warned = -1

    private var trainerSeenAt = 0L
    private var data = Ftms.BikeData(null, null, null)
    private var lastSimAt = 0L
    private var lastSim: Physics.Sim? = null
    private lateinit var rideLog: RideLog

    override val types by lazy { Fields.all(extension) }

    override fun onCreate() {
        super.onCreate()
        if (Timber.treeCount == 0) Timber.plant(Timber.DebugTree())
        prefs = Prefs(this)
        Live.active = false                                  // the process may outlive an older service
        gears = Gears(prefs.gearStep)
        rideLog = RideLog(File(getExternalFilesDir(null), "log"))
        trainer = TrainerLink(this, handler) { prefs.trainerName }
        levers = LeversLink(this, handler) { prefs.leversName }
        trainer.onData = { d -> data = d; Live.powerW = d.powerW; Live.cadence = d.cadenceRpm; Live.trainerKmh = d.speedKmh }
        levers.onPress = { b -> onLever(b) }
        levers.onGroupset = { name ->
            val keep = Levers.remember(prefs.leversName, name)
            if (keep != prefs.leversName) { prefs.leversName = keep; Live.say("Groupset remembered: $keep") }
        }
        Live.actions = this

        karoo = KarooSystemService(this)
        buttons = SmartButtons(this, handler, prefs, { e -> karoo.dispatch(e) }, { by -> shift(by) })
        karoo.connect { connected -> handler.post { Live.say("Karoo connected=$connected"); evaluate() } }
        karoo.addConsumer<ActiveRideProfile> { e ->
            handler.post {
                profileIndoor = e.profile.indoor
                profileName = e.profile.name
                Live.profile = e.profile.name
                Live.indoor = e.profile.indoor
                Live.say("Profile: ${e.profile.name}${if (e.profile.indoor) " (indoor)" else ""}")
                // An outdoor profile ends any desk test, so nothing indoor carries on outside.
                if (!e.profile.indoor && Live.deskTest) { Live.deskTest = false; Live.say("Desk test ended by an outdoor profile") }
                evaluate()
            }
        }
        karoo.addConsumer<RideState> { s ->
            handler.post {
                recording = s is RideState.Recording
                Live.ride = when (s) { is RideState.Recording -> "recording"; is RideState.Paused -> "paused"; else -> "not started" }
                if (s is RideState.Idle) { elapsed = 0.0; lastStep = -1; warned = -1 }
            }
        }
        karoo.addConsumer<UserProfile> { u ->
            handler.post {
                if (u.weight > 20) riderKg = u.weight.toDouble()
                if (u.ftp > 50) ftp = u.ftp
            }
        }
        handler.post(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        val t = trainer
        val l = levers
        val b = buttons
        val log = rideLog
        handler.post { l.stop(); t.stop(); b.stop(); log.close() }
        thread.quitSafely()
        if (Live.actions === this) Live.actions = null
        karoo.disconnect()
        super.onDestroy()
    }

    /** A button the rider set up in the Karoo itself asks for one of our actions (extension_info.xml). */
    override fun onBonusAction(actionId: String) {
        val a = Action.of(actionId) ?: return
        handler.post { buttons.perform(a) }
    }

    // Live.Actions, called from the screen
    override fun shift(by: Int) {
        if (Thread.currentThread() != thread) { handler.post { shift(by) }; return }
        if (!Live.active) { Live.say("Gear change ignored: not in an Indoor profile"); return }
        if (gears.shift(by)) {
            Live.gear = gears.number
            Live.say("Gear ${gears.number} of ${gears.count}")
            lastSimAt = 0                                    // send the new gear at once
            control()
        } else {
            // Already in the easiest or hardest gear: a low beep, so a press never goes unnoticed.
            Live.say("Gear ${gears.number} of ${gears.count}: no ${if (by > 0) "harder" else "easier"} gear")
            beep(listOf(330 to 180))
        }
    }

    /**
     * A press from the groupset in its indoor mode: the shift levers change gear; the Smart
     * Buttons (which then reach the Karoo only this way, one kind of press each) do what a
     * click of that button does outdoors.
     */
    private fun onLever(b: ZwiftKeys.Button) {
        val by = ZwiftKeys.gearsFor(b, prefs::lever)
        if (by != 0) { shift(by); return }
        val slot = when (b) {
            ZwiftKeys.Button.Y -> Slots.find("ANT_3", "SINGLE")
            ZwiftKeys.Button.Z -> Slots.find("ANT_4", "SINGLE")
            else -> null
        } ?: return
        val a = prefs.action(slot)
        Live.lastButton = "${slot.label} (indoor): ${a.label}"
        buttons.perform(a)
    }

    override fun settingsChanged() {
        handler.post {
            workoutKey = null
            if (prefs.gearStep != gears.stepPercent) {
                // Keep about the same gear in the new table.
                val fresh = Gears(prefs.gearStep)
                gears = Gears(prefs.gearStep, fresh.nearest(gears.factor))
                lastSimAt = 0
                Live.say("Gear step ${gears.stepPercent} %: ${gears.count} gears, now in ${gears.number}")
            }
            evaluate()
            buttons.evaluate()
        }
    }

    private fun profileFits() = profileIndoor && profileName.contains(prefs.profileHas.trim(), ignoreCase = true)

    /** Connects or lets go, by the profile, the switches and whether the trainer is there. */
    private fun evaluate() {
        val active = prefs.enabled && (profileFits() || Live.deskTest)
        // The levers only while the trainer is there (so never outdoors), with 15 s of grace for
        // a trainer that drops for a moment: the derailleur shouldn't wake up mid-sprint.
        val now = SystemClock.elapsedRealtime()
        if (trainer.ready) trainerSeenAt = now
        val trainerHere = trainerSeenAt != 0L && now - trainerSeenAt < 15_000
        val leversWanted = active && prefs.useLevers && prefs.leversName.isNotBlank() && trainerHere
        if (!leversWanted && levers.state != GattLink.State.OFF) {
            Live.say("Letting go of the levers")
            levers.stop()
        }
        if (active != Live.active) {
            Live.active = active
            if (active) {
                gears = Gears(prefs.gearStep)                // every session starts in the same, light gear
                Live.say(if (Live.deskTest) "On: desk test" else "On: Indoor profile \"$profileName\"")
            } else {
                Live.say("Off: not an Indoor profile, or switched off")
                trainerSeenAt = 0L
                rideLog.close()
                // A flat road before letting go, so nobody is left pushing a hard ERG target.
                if (trainer.ready) trainer.flat()
                handler.postDelayed({ if (!Live.active) trainer.stop() }, 500)
                if (bluetoothAsked) { karoo.dispatch(ReleaseBluetooth("campy")); bluetoothAsked = false }
            }
        }
        if (active) {
            if (!bluetoothAsked) bluetoothAsked = karoo.dispatch(RequestBluetooth("campy"))
            trainer.start()
            if (leversWanted) levers.start()
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            try { tick() } catch (e: Exception) { Timber.e(e, "%s: tick", TAG) }
            handler.postDelayed(this, 250)
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastTick == 0L) 0.0 else (now - lastTick) / 1000.0
        lastTick = now
        if (ticks++ % 40 == 0) buttons.evaluate()        // every 10 s: a grant or another reader may have changed
        evaluate()
        loadWorkout()
        if (Live.active && recording && workout != null) elapsed += dt

        Live.trainer = if (trainer.ready) "${trainer.note}, control ${trainer.control}" else trainer.note
        Live.levers = when {
            !prefs.useLevers -> "switched off"
            prefs.leversName.isBlank() -> "no groupset chosen"
            !trainer.ready && Live.active -> "waiting for the trainer"
            else -> levers.note
        }
        Live.gear = gears.number
        Live.gearCount = gears.count
        Live.ratio = gears.factor * prefs.chainring / prefs.cog.coerceAtLeast(1)
        Live.problem = GearFace.problem(trainer.ready, prefs.useLevers && prefs.leversName.isNotBlank(), levers.state == GattLink.State.READY)
        if (!Live.active) { Live.mode = "off"; Live.targetW = null; Live.stepLeft = null; Live.workoutLeft = null; return }
        control()
        if (ticks % 4 == 0) note()
    }

    /** Once a second while the trainer turns: what it was told and what it did ([RideLog]). */
    private fun note() {
        val kmh = data.speedKmh?.takeIf { it > 0.5 && trainer.ready } ?: return
        val sim = lastSim.takeIf { Live.targetW == null }
        val model = sim?.let { Physics.trainerPower(it, kmh / 3.6, prefs.trainerKg.toDouble()) }
        rideLog.add(listOf(Live.targetW, gears.number, gears.factor, kmh, data.cadenceRpm, data.powerW, model, sim?.gradePercent, sim?.cw))
    }

    /** What the trainer should do now, and telling the rider when a block changes. */
    private fun control() {
        val w = workout
        val spot = w?.at(elapsed)
        Live.workoutLeft = w?.let { (it.seconds - elapsed).coerceAtLeast(0.0) }
        if (w != null && spot != null) {
            Live.stepLeft = spot.left
            if (spot.index != lastStep) {
                lastStep = spot.index
                announce(spot.step, w.watts(elapsed, ftp))
            }
            val next = w.steps.getOrNull(spot.index + 1)
            Live.next = when (next) { is Step.Free -> "next: FREE ${clock(next.seconds.toDouble())}"; is Step.Erg -> "next: ERG ${(next.from * ftp).toInt()} W"; null -> "last block" }
            if (next is Step.Free && spot.left <= 5 && warned != spot.index) {
                warned = spot.index
                beep(listOf(880 to 120, 0 to 80, 880 to 120))
            }
        } else {
            Live.stepLeft = null
            Live.next = if (w != null && elapsed > 0) "workout done" else ""
        }
        val watts = if (spot != null) w?.watts(elapsed, ftp) else null
        if (watts != null) {
            Live.mode = "ERG $watts W"
            Live.targetW = watts
            Live.virtualKmh = null
            trainer.erg(watts)
        } else {
            Live.mode = "FREE"
            Live.targetW = null
            free()
        }
    }

    /** Free ride: simulation of a flat road in the chosen virtual gear. */
    private fun free() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSimAt < 250) return
        val k = gears.factor
        val vT = (data.speedKmh ?: 0.0) / 3.6
        val rider = Physics.Rider(massKg = (if (prefs.riderKg > 20) prefs.riderKg.toDouble() else riderKg) + prefs.bikeKg)
        val sim = Physics.simFor(rider, k, vT, 0.0, prefs.trainerKg.toDouble())
        lastSim = sim
        Live.virtualKmh = vT * k * 3.6
        Live.sim = "$sim, k ${"%.2f".format(k)}"     // sim's text has a % in it: not a format string
        if (trainer.sim(sim)) lastSimAt = now
        // How well the trainer follows: its power against what the same formula expects.
        val p = data.powerW
        if (p != null && p > 60 && vT > 3) {
            val expected = Physics.trainerPower(sim, vT, prefs.trainerKg.toDouble())
            if (expected > 30) Live.check = "trainer %d W, model %.0f W (×%.2f)".format(p, expected, p / expected)
        }
    }

    private fun announce(step: Step, watts: Int?) {
        val (title, detail) = when (step) {
            is Step.Free -> (if (step.maxEffort) "MAX EFFORT" else "FREE RIDE") to "${clock(step.seconds.toDouble())}: shift and go"
            is Step.Erg -> "ERG ${watts ?: 0} W" to clock(step.seconds.toDouble())
        }
        Live.say("$title, $detail")
        karoo.dispatch(InRideAlert("indoor-step", R.drawable.ic_campy, title, detail, 4000L, R.color.alert_bg, R.color.alert_text))
        beep(if (step is Step.Free) listOf(1320 to 250) else listOf(660 to 250))
    }

    private fun beep(tones: List<Pair<Int, Int>>) {
        karoo.dispatch(PlayBeepPattern(tones.map { (f, ms) -> PlayBeepPattern.Tone(if (f == 0) null else f, ms) }))
    }

    private fun loadWorkout() {
        val key = prefs.workout
        if (key == workoutKey) return
        workoutKey = key
        workout = try { Workouts.load(this, key) } catch (e: Exception) { Live.say("Workout not read: ${e.message}"); null }
        elapsed = 0.0
        lastStep = -1
        warned = -1
        Live.workout = workout?.let { "${it.name} (${clock(it.seconds.toDouble())})" } ?: "free ride"
    }
}

/** Workouts: a few that come with the add-on, and .zwo files put in its folder on the Karoo. */
object Workouts {
    fun folder(c: Context) = File(c.getExternalFilesDir(null), "workouts")

    /** Keys for every workout there is, "" (free ride) first. */
    fun list(c: Context): List<String> {
        val bundled = c.assets.list("workouts").orEmpty().filter { it.endsWith(".zwo") }.sorted().map { "asset:$it" }
        val own = folder(c).listFiles { f -> f.name.endsWith(".zwo", ignoreCase = true) }.orEmpty().map { it.name }.sorted()
        return listOf("") + bundled + own
    }

    fun load(c: Context, key: String): Workout? = when {
        key.isEmpty() -> null
        key.startsWith("asset:") -> c.assets.open("workouts/" + key.removePrefix("asset:")).use { Workout.parseZwo(it, key.removePrefix("asset:")) }
        else -> File(folder(c), key).inputStream().use { Workout.parseZwo(it, key) }
    }

    fun title(c: Context, key: String): String = if (key.isEmpty()) "Free ride (no workout)" else
        try { load(c, key)?.let { "${it.name} (${clock(it.seconds.toDouble())})" } ?: key } catch (e: Exception) { "$key (unreadable)" }
}
