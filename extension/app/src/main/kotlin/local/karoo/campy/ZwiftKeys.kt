package local.karoo.campy

import java.util.UUID

/**
 * Reads lever presses sent the way Zwift's own controllers send them.
 *
 * Seen on the rider's Super Record 13 (rear derailleur "R_DER_N1_…", firmware 3.1.16) at the
 * desk test, 11.12.2026: it advertises Zwift's FC82 mark; after "RideOn" is written to sync RX
 * it answers "RideOn" + 02 03 on sync TX, **stops moving the derailleur**, and sends about 8
 * messages a second on async, exactly as Zwift Ride: type 0x23, then protobuf field 1 = the
 * buttons, a bit per button, 0 while pressed ("23 08 ff ff ff ff 0f" = none). Left lever = bits
 * 8/9, right lever = bits 12/13, left Smart Button = bit 6 (Y), right = bit 7 (Z); a Smart
 * Button gives one short press whatever the gesture (no double or long), and nothing reaches the
 * Karoo over ANT meanwhile. On disconnect the derailleur shifts for real again.
 */
object ZwiftKeys {
    val SERVICE: UUID = UUID.fromString("00000001-19ca-4651-86e5-fa29dcdd09d1")
    val ASYNC: UUID = UUID.fromString("00000002-19ca-4651-86e5-fa29dcdd09d1")
    val SYNC_RX: UUID = UUID.fromString("00000003-19ca-4651-86e5-fa29dcdd09d1")
    val SYNC_TX: UUID = UUID.fromString("00000004-19ca-4651-86e5-fa29dcdd09d1")
    /** The short service number Zwift Ride and Click v2 advertise with. */
    val ADVERTISED: UUID = uuid16(0xFC82)

    val RIDE_ON = "RideOn".toByteArray(Charsets.US_ASCII)

    const val TYPE_RIDE_KEYS = 0x23
    const val TYPE_CLICK_KEYS = 0x37

    /** Buttons of the Zwift Ride layout, by bit. */
    enum class Button(val bit: Int) {
        LEFT(0), UP(1), RIGHT(2), DOWN(3), A(4), B(5), Y(6), Z(7),
        SHIFT_UP_LEFT(8), SHIFT_DOWN_LEFT(9), POWERUP_LEFT(10), ONOFF_LEFT(11),
        SHIFT_UP_RIGHT(12), SHIFT_DOWN_RIGHT(13), POWERUP_RIGHT(14), ONOFF_RIGHT(15),
        CLICK_PLUS(100), CLICK_MINUS(101),
    }

    /**
     * Gears to move for a press, plus is harder: what the rider chose for that lever button
     * ([Levers]), and one gear for a Zwift Click's plus and minus.
     */
    fun gearsFor(b: Button, chosen: (Levers.Slot) -> Int = { it.default }): Int = when (b) {
        Button.CLICK_PLUS -> 1
        Button.CLICK_MINUS -> -1
        else -> Levers.find(b)?.let(chosen) ?: 0
    }

    /** The buttons held down in this message, or null when it is not a button message. */
    fun pressed(msg: ByteArray): Set<Button>? {
        if (msg.size < 2) return null
        val fields = varintFields(msg, 1) ?: return null
        return when (msg[0].toInt() and 0xff) {
            TYPE_RIDE_KEYS -> {
                val map = fields[1] ?: return null
                Button.entries.filter { it.bit < 32 && (map shr it.bit) and 1L == 0L }.toSet()
            }
            TYPE_CLICK_KEYS -> buildSet {
                if (fields[1] == 0L) add(Button.CLICK_PLUS)
                if (fields[2] == 0L) add(Button.CLICK_MINUS)
            }
            else -> null
        }
    }

    /** The plain number fields of a protobuf message starting at [from]; null when it isn't one. */
    fun varintFields(b: ByteArray, from: Int): Map<Int, Long>? {
        val out = HashMap<Int, Long>()
        var i = from
        fun varint(): Long? {
            var v = 0L
            var shift = 0
            while (i < b.size) {
                val c = b[i++].toInt() and 0xff
                v = v or ((c and 0x7f).toLong() shl shift)
                if (c and 0x80 == 0) return v
                shift += 7
                if (shift > 63) return null
            }
            return null
        }
        while (i < b.size) {
            val key = varint() ?: return null
            if (key == 0L) return null
            val field = (key shr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> out[field] = varint() ?: return null
                2 -> { val n = varint() ?: return null; i += n.toInt(); if (i > b.size) return null }
                5 -> i += 4
                1 -> i += 8
                else -> return null
            }
        }
        return out
    }
}

/** Turns "buttons held now" into presses: a press counts when a button goes down. */
class PressTracker {
    private var held: Set<ZwiftKeys.Button> = emptySet()

    fun update(now: Set<ZwiftKeys.Button>): List<ZwiftKeys.Button> {
        val down = now - held
        held = now
        return down.toList()
    }

    fun reset() { held = emptySet() }
}

/**
 * The four shift buttons of the two levers and how many virtual gears each moves.
 *
 * The thumb button is "up" and the paddle "down" on both sides, by the groupset's own messages.
 * By default everything on the right hand is harder and everything on the left easier, so there is
 * nothing to think about in a sprint; the paddle moves one gear, for cruising, and the thumb
 * button two, to drop or gather gears fast.
 */
object Levers {
    data class Slot(val button: ZwiftKeys.Button, val left: Boolean, val thumb: Boolean, val default: Int) {
        val key get() = "lever_${button.name}"
        val label get() = "${if (left) "Left" else "Right"} ${if (thumb) "thumb button" else "paddle"}"
        /** This part's name in the drawing (Shapes.LEVER). */
        val part get() = if (thumb) "THUMB" else "PADDLE"
    }

    val all = listOf(
        Slot(ZwiftKeys.Button.SHIFT_DOWN_LEFT, left = true, thumb = false, default = -1),
        Slot(ZwiftKeys.Button.SHIFT_DOWN_RIGHT, left = false, thumb = false, default = 1),
        Slot(ZwiftKeys.Button.SHIFT_UP_LEFT, left = true, thumb = true, default = -2),
        Slot(ZwiftKeys.Button.SHIFT_UP_RIGHT, left = false, thumb = true, default = 2),
    )

    /** Every Campagnolo rear derailleur's Bluetooth name starts like this, then its own number. */
    const val ANY_DERAILLEUR = "R_DER"

    /**
     * The name to keep after connecting to [found]: with "any" chosen, the first one found is
     * remembered by its full name, so another bike's derailleur is never picked up later.
     */
    fun remember(chosen: String, found: String): String =
        if (chosen == ANY_DERAILLEUR && found.startsWith(ANY_DERAILLEUR)) found else chosen

    /** What a lever button can do: so many gears harder, or easier. */
    val CHOICES = listOf(2, 1, -1, -2, 0)

    fun find(b: ZwiftKeys.Button): Slot? = all.firstOrNull { it.button == b }

    fun label(by: Int) = when {
        by == 0 -> "Nothing"
        else -> "${kotlin.math.abs(by)} gear${if (kotlin.math.abs(by) == 1) "" else "s"} ${if (by > 0) "harder" else "easier"}"
    }

    fun about(by: Int) = when (by) {
        0 -> "This button does nothing indoors."
        1, -1 -> "One small step, for steady riding."
        else -> "A bigger jump, for getting into a sprint or out of one."
    }
}
