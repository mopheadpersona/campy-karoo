package local.karoo.campy

import java.util.UUID
import kotlin.math.roundToInt

/**
 * Bluetooth Fitness Machine Service (FTMS), the standard way to read and steer a smart trainer.
 * Only what this add-on needs: the bike data, ERG (target power) and simulation (grade, rolling
 * and wind resistance). Pure byte work, no Android, so it is tested on the Mac.
 */
object Ftms {
    val SERVICE: UUID = uuid16(0x1826)
    val FEATURE: UUID = uuid16(0x2ACC)
    val BIKE_DATA: UUID = uuid16(0x2AD2)
    val POWER_RANGE: UUID = uuid16(0x2AD8)
    val CONTROL_POINT: UUID = uuid16(0x2AD9)
    val STATUS: UUID = uuid16(0x2ADA)

    const val OP_REQUEST_CONTROL = 0x00
    const val OP_START = 0x07
    const val OP_TARGET_POWER = 0x05
    const val OP_SIMULATION = 0x11
    const val OP_RESPONSE = 0x80

    fun requestControl() = byteArrayOf(OP_REQUEST_CONTROL.toByte())
    fun start() = byteArrayOf(OP_START.toByte())

    /** ERG: hold this many watts whatever the cadence. */
    fun targetPower(watts: Int): ByteArray {
        val w = watts.coerceIn(0, 4000)
        return byteArrayOf(OP_TARGET_POWER.toByte(), (w and 0xff).toByte(), (w shr 8 and 0xff).toByte())
    }

    /**
     * Simulation: the trainer works out the resistance itself from its speed, so a sprint gets
     * an answer at once, as on the road. Grade in percent, cw in kg/m (air density × CdA).
     */
    fun simulation(gradePercent: Double, crr: Double, cw: Double, windMps: Double = 0.0): ByteArray {
        val wind = (windMps * 1000).roundToInt().coerceIn(-32768, 32767)
        val grade = (gradePercent * 100).roundToInt().coerceIn(-32768, 32767)
        val c = (crr * 10000).roundToInt().coerceIn(0, 255)
        val w = (cw * 100).roundToInt().coerceIn(0, 255)
        return byteArrayOf(
            OP_SIMULATION.toByte(),
            (wind and 0xff).toByte(), (wind shr 8 and 0xff).toByte(),
            (grade and 0xff).toByte(), (grade shr 8 and 0xff).toByte(),
            c.toByte(), w.toByte(),
        )
    }

    /** The largest cw the simulation command can carry (one byte of 0.01 kg/m). */
    const val MAX_CW = 2.55

    data class BikeData(val speedKmh: Double?, val cadenceRpm: Double?, val powerW: Int?)

    /** Indoor Bike Data (0x2AD2): flags first, then only the fields the flags say are there. */
    fun parseBikeData(b: ByteArray): BikeData? {
        if (b.size < 2) return null
        val flags = u16(b, 0)
        var i = 2
        var speed: Double? = null
        var cadence: Double? = null
        var power: Int? = null
        fun has(n: Int) = flags and (1 shl n) != 0
        try {
            if (!has(0)) { speed = u16(b, i) / 100.0; i += 2 }   // bit 0 "more data" clear: speed is here
            if (has(1)) i += 2                                   // average speed
            if (has(2)) { cadence = u16(b, i) / 2.0; i += 2 }
            if (has(3)) i += 2                                   // average cadence
            if (has(4)) i += 3                                   // total distance
            if (has(5)) i += 2                                   // resistance level
            if (has(6)) { power = s16(b, i); i += 2 }
        } catch (e: IndexOutOfBoundsException) {
            return null
        }
        return BikeData(speed, cadence, power)
    }

    data class Response(val opCode: Int, val result: Int) {
        val ok get() = result == 0x01
        override fun toString() = "op 0x%02x: %s".format(opCode, when (result) {
            0x01 -> "ok"
            0x02 -> "not supported"
            0x03 -> "bad value"
            0x04 -> "failed"
            0x05 -> "control not permitted"
            else -> "result 0x%02x".format(result)
        })
    }

    fun parseResponse(b: ByteArray): Response? =
        if (b.size >= 3 && (b[0].toInt() and 0xff) == OP_RESPONSE) Response(b[1].toInt() and 0xff, b[2].toInt() and 0xff) else null

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)
    private fun s16(b: ByteArray, i: Int) = u16(b, i).toShort().toInt()
}

fun uuid16(short: Int): UUID = UUID.fromString("%08x-0000-1000-8000-00805f9b34fb".format(short))

fun ByteArray.hex() = joinToString(" ") { "%02x".format(it) }
