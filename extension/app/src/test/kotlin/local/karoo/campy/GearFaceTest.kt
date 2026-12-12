package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GearFaceTest {
    @Test fun `the ends of the range are named`() {
        assertEquals("MIN", GearFace(1, 12, "FREE").end)
        assertEquals("", GearFace(2, 12, "FREE").end)
        assertEquals("", GearFace(11, 12, "FREE").end)
        assertEquals("MAX", GearFace(12, 12, "FREE").end)
        assertEquals("", GearFace(0, 0, "OFF").end)
    }

    @Test fun `the trainer is missed before the levers`() {
        assertEquals("NO TRAINER", GearFace.problem(trainerReady = false, leversExpected = true, leversReady = false))
        assertEquals("NO LEVERS", GearFace.problem(trainerReady = true, leversExpected = true, leversReady = false))
        assertEquals("", GearFace.problem(trainerReady = true, leversExpected = false, leversReady = false))
        assertEquals("", GearFace.problem(trainerReady = true, leversExpected = true, leversReady = true))
    }

    @Test fun `bars go beside the number only in a full-width thin cell`() {
        assertTrue(GearArt.beside(480, 125))
        assertFalse(GearArt.beside(240, 125))
        assertFalse(GearArt.beside(480, 250))
    }

    @Test fun `scans never go without a filter while the screen is off`() {
        for (round in 0..5) assertFalse(GattLink.wideScan(round, screenOn = false))
        assertFalse(GattLink.wideScan(0, screenOn = true))
        assertTrue(GattLink.wideScan(1, screenOn = true))
    }
}
