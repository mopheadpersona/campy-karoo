package local.karoo.campy

import local.karoo.campy.ZwiftKeys.Button
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZwiftKeysTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    /** A Ride-style message: type 0x23, field 1 = all bits set except the pressed ones. */
    private fun ride(vararg pressed: Button): ByteArray {
        var map = 0xffffffffL
        for (b in pressed) map = map and (1L shl b.bit).inv()
        val out = mutableListOf(0x23, 0x08)
        var v = map
        while (true) {
            val low = (v and 0x7f).toInt()
            v = v ushr 7
            if (v == 0L) { out += low; break } else out += low or 0x80
        }
        return bytes(*out.toIntArray())
    }

    @Test
    fun rideKeysReadAsPressedWhenTheirBitIsZero() {
        assertEquals(setOf(Button.SHIFT_UP_RIGHT), ZwiftKeys.pressed(ride(Button.SHIFT_UP_RIGHT)))
        assertEquals(emptySet<Button>(), ZwiftKeys.pressed(ride()))
        assertEquals(setOf(Button.SHIFT_DOWN_LEFT, Button.A), ZwiftKeys.pressed(ride(Button.SHIFT_DOWN_LEFT, Button.A)))
    }

    /** As the rider's Super Record 13 sent them at the desk test (11.12.2026). */
    @Test
    fun theGroupsetsOwnMessages() {
        fun h(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        assertEquals(emptySet<Button>(), ZwiftKeys.pressed(h("23 08 ff ff ff ff 0f")))
        assertEquals(emptySet<Button>(), ZwiftKeys.pressed(h("23 08 ff ff ff ff 0f 1a 04 08 00 10 00")))
        assertEquals(setOf(Button.SHIFT_DOWN_LEFT), ZwiftKeys.pressed(h("23 08 ff fb ff ff 0f")))
        assertEquals(setOf(Button.SHIFT_UP_LEFT), ZwiftKeys.pressed(h("23 08 ff fd ff ff 0f")))
        assertEquals(setOf(Button.SHIFT_DOWN_RIGHT), ZwiftKeys.pressed(h("23 08 ff bf ff ff 0f")))
        assertEquals(setOf(Button.SHIFT_UP_RIGHT), ZwiftKeys.pressed(h("23 08 ff df ff ff 0f")))
        assertEquals(setOf(Button.Y), ZwiftKeys.pressed(h("23 08 bf ff ff ff 0f")))
        assertEquals(setOf(Button.Z), ZwiftKeys.pressed(h("23 08 ff fe ff ff 0f")))
        assertNull(ZwiftKeys.pressed(h("52 69 64 65 4f 6e 02 03")))       // its "RideOn" answer
    }

    @Test
    fun clickKeys() {
        assertEquals(setOf(Button.CLICK_PLUS), ZwiftKeys.pressed(bytes(0x37, 0x08, 0x00, 0x10, 0x01)))
        assertEquals(setOf(Button.CLICK_MINUS), ZwiftKeys.pressed(bytes(0x37, 0x08, 0x01, 0x10, 0x00)))
    }

    @Test
    fun otherMessagesAreNotButtons() {
        assertNull(ZwiftKeys.pressed("RideOn".toByteArray()))
        assertNull(ZwiftKeys.pressed(bytes(0x19, 0x10, 0x55)))       // e.g. a battery message
        assertNull(ZwiftKeys.pressed(bytes(0x23)))
    }

    @Test
    fun aPressCountsOnceUntilLetGo() {
        val t = PressTracker()
        assertEquals(listOf(Button.SHIFT_UP_RIGHT), t.update(setOf(Button.SHIFT_UP_RIGHT)))
        assertEquals(emptyList<Button>(), t.update(setOf(Button.SHIFT_UP_RIGHT)))   // still held
        assertEquals(emptyList<Button>(), t.update(emptySet()))
        assertEquals(listOf(Button.SHIFT_UP_RIGHT), t.update(setOf(Button.SHIFT_UP_RIGHT)))
    }

    /** The defaults: the right hand only harder, the left only easier; paddle 1, thumb 2. */
    @Test
    fun rightHarderLeftEasier() {
        assertEquals(1, ZwiftKeys.gearsFor(Button.SHIFT_DOWN_RIGHT))
        assertEquals(2, ZwiftKeys.gearsFor(Button.SHIFT_UP_RIGHT))
        assertEquals(-1, ZwiftKeys.gearsFor(Button.SHIFT_DOWN_LEFT))
        assertEquals(-2, ZwiftKeys.gearsFor(Button.SHIFT_UP_LEFT))
        assertEquals(0, ZwiftKeys.gearsFor(Button.Y))
        assertEquals(0, ZwiftKeys.gearsFor(Button.Z))
        assertEquals(1, ZwiftKeys.gearsFor(Button.CLICK_PLUS))
    }

    @Test
    fun aLeverButtonDoesWhatWasChosen() {
        val swapped = { s: Levers.Slot -> if (s.button == Button.SHIFT_UP_RIGHT) 1 else s.default }
        assertEquals(1, ZwiftKeys.gearsFor(Button.SHIFT_UP_RIGHT, swapped))
        assertEquals(-2, ZwiftKeys.gearsFor(Button.SHIFT_UP_LEFT, swapped))
    }

    @Test
    fun everyChoiceHasWords() {
        assertEquals(listOf("1 gear harder", "2 gears harder", "1 gear easier", "2 gears easier", "nothing"), Levers.CHOICES.map { Levers.label(it) })
    }

    @Test
    fun theFirstDerailleurFoundIsRemembered() {
        assertEquals("R_DER_N1_AB12", Levers.remember("R_DER", "R_DER_N1_AB12"))
        assertEquals("R_DER_N1_AB12", Levers.remember("R_DER_N1_AB12", "R_DER_N1_AB12"))
        assertEquals("R_DER", Levers.remember("R_DER", "AA:BB:CC:DD:EE:FF"))      // no name seen, only an address
        assertEquals("", Levers.remember("", "R_DER_N1_AB12"))
    }
}
