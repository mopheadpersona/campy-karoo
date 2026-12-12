package local.karoo.campy

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Handler
import android.os.ParcelUuid
import android.os.SystemClock
import timber.log.Timber
import java.util.UUID

/**
 * The trainer over Bluetooth FTMS: reads speed, cadence and power, and sets ERG or simulation.
 * The Karoo itself must not steer the trainer at the same time (README, "Set up the virtual gears").
 */
class TrainerLink(context: Context, handler: Handler, private val nameHas: () -> String) : GattLink(context, handler, "trainer") {
    var onData: ((Ftms.BikeData) -> Unit)? = null
    @Volatile var control = "not asked"
        private set
    private var controlPoint: BluetoothGattCharacteristic? = null
    private var lastCommand: ByteArray? = null
    private var lastAt = 0L

    /** Cycling Power too: some older trainers advertise only that ([matches] then goes by name). */
    override val advertised = listOf(Ftms.SERVICE, uuid16(0x1818))

    /** By name when one is set (the trainer may not advertise FTMS), else the first FTMS trainer. */
    override fun matches(r: ScanResult): Boolean {
        val want = nameHas().trim()
        val name = r.device.name ?: r.scanRecord?.deviceName ?: ""
        if (want.isNotEmpty()) return name.contains(want, ignoreCase = true)
        return ParcelUuid(Ftms.SERVICE) in r.scanRecord?.serviceUuids.orEmpty()
    }

    override fun onReady(g: BluetoothGatt) {
        controlPoint = find(g, Ftms.SERVICE, Ftms.CONTROL_POINT)
        if (controlPoint == null) note = "connected, but no FTMS control point: can't steer it"
        subscribe(find(g, Ftms.SERVICE, Ftms.BIKE_DATA))
        subscribe(find(g, Ftms.SERVICE, Ftms.STATUS))
        subscribe(controlPoint)
        read(find(g, Ftms.SERVICE, Ftms.POWER_RANGE))
        lastCommand = null
        control = "asking"
        write(controlPoint, Ftms.requestControl())
        write(controlPoint, Ftms.start())
    }

    override fun onValue(ch: UUID, value: ByteArray) {
        when (ch) {
            Ftms.BIKE_DATA -> Ftms.parseBikeData(value)?.let { onData?.invoke(it) }
            Ftms.CONTROL_POINT -> Ftms.parseResponse(value)?.let { r ->
                // Only the first answers and refusals: an "ok" every 3 s got our log lines pruned.
                if (r.opCode == Ftms.OP_REQUEST_CONTROL) {
                    control = if (r.ok) "ours" else "refused: $r"
                    Live.say("Trainer: control ${if (r.ok) "is ours" else "refused ($r)"}")
                } else if (!r.ok) Live.say("Trainer: $r")
            }
            Ftms.POWER_RANGE -> if (value.size >= 6) {
                fun s16(i: Int) = ((value[i].toInt() and 0xff) or (value[i + 1].toInt() shl 8)).toShort().toInt()
                Timber.i("%s: trainer power range %d to %d W", TAG, s16(0), s16(2))
            }
            Ftms.STATUS -> Timber.i("%s: trainer status %s", TAG, value.hex())
        }
    }

    override fun onLost() { control = "not asked"; controlPoint = null }

    val ready get() = state == State.READY && controlPoint != null

    /**
     * Sends a command unless the same one went out within [sameEveryMs]; a command still waiting
     * is not stacked behind (the trainer only needs the newest).
     */
    private fun send(cmd: ByteArray, sameEveryMs: Long): Boolean {
        if (!ready) return false
        val now = SystemClock.elapsedRealtime()
        if (lastCommand?.contentEquals(cmd) == true && now - lastAt < sameEveryMs) return false
        if (pending() > 2) return false
        lastCommand = cmd
        lastAt = now
        write(controlPoint, cmd)
        return true
    }

    fun erg(watts: Int) = send(Ftms.targetPower(watts), 5000)

    fun sim(s: Physics.Sim) = send(Ftms.simulation(s.gradePercent, s.crr, s.cw), 3000)

    /** Before letting go: a flat road, so nobody is left pushing a hard ERG target. */
    fun flat() = send(Ftms.simulation(0.0, 0.004, 0.51), 0)
}

/**
 * The groupset's levers over Bluetooth, the way Zwift reads them (Campagnolo firmware 3.1.16).
 * While this link is up the derailleur no longer shifts: it is only started in the Indoor profile
 * with the trainer connected ([CampyExtension.evaluate]).
 */
class LeversLink(context: Context, handler: Handler, private val nameHas: () -> String) : GattLink(context, handler, "levers") {
    var onPress: ((ZwiftKeys.Button) -> Unit)? = null
    /** The groupset answered: its full Bluetooth name. */
    var onGroupset: ((String) -> Unit)? = null
    private val tracker = PressTracker()

    /** All of the groupset's parts advertise this one; the name tells the derailleur from the shifters. */
    override val advertised = listOf(uuid16(0x0480))

    override fun matches(r: ScanResult): Boolean {
        val want = nameHas().trim()
        if (want.isEmpty()) return false           // never guess which device is the groupset
        val name = r.device.name ?: r.scanRecord?.deviceName ?: return false
        val services = r.scanRecord?.serviceUuids.orEmpty()
        if (ParcelUuid(Ftms.SERVICE) in services) return false     // that's a trainer
        return name.contains(want, ignoreCase = true)
    }

    override fun onReady(g: BluetoothGatt) {
        tracker.reset()
        // The groupset keeps Zwift's characteristics in a service numbered FC82 (Zwift's own
        // trainers use 00000001-19CA-…), so they are looked for by their own numbers, anywhere.
        val chars = g.services.flatMap { it.characteristics }
        fun char(u: UUID) = chars.firstOrNull { it.uuid == u }
        val async = char(ZwiftKeys.ASYNC)
        val rx = char(ZwiftKeys.SYNC_RX)
        if (async == null || rx == null) {
            note = "connected, but no Zwift characteristics: firmware 3.1.16 or newer?"
            Live.say("Levers: $note")
            return
        }
        subscribe(async)
        subscribe(char(ZwiftKeys.SYNC_TX))
        write(rx, ZwiftKeys.RIDE_ON)
        note = "connected, greeting sent"
    }

    override fun onValue(ch: UUID, value: ByteArray) {
        // Button messages come 8 times a second even when nothing is pressed; logging those got
        // all of the add-on's lines pruned from the Karoo's log (11.12.2026). Only the rest.
        // A held button repeats at 8 Hz too, so only messages that aren't buttons are logged
        // here; presses are logged once each below.
        val keys = ZwiftKeys.pressed(value)
        if (keys == null) Timber.i("%s: levers %s: %s", TAG, ch, value.hex())
        if (keys == null || keys.isNotEmpty()) Live.lastLevers = value.hex()
        if (ch == ZwiftKeys.SYNC_TX && value.size >= 6 && value.copyOf(6).contentEquals(ZwiftKeys.RIDE_ON)) {
            note = "connected, indoor mode (the derailleur holds still)"
            Live.say("Levers: the groupset answered RideOn: indoor mode on")
            deviceName?.let { onGroupset?.invoke(it) }
            return
        }
        val held = keys ?: return
        for (b in tracker.update(held)) {
            Timber.i("%s: lever press %s", TAG, b)
            onPress?.invoke(b)
        }
    }

    override fun onLost() {
        tracker.reset()
        Live.say("Levers disconnected: the derailleur should shift for real again")
    }
}
