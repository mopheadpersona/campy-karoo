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
        assertEquals("PEDAL FIRST", GearFace.problem(trainerReady = true, leversExpected = true, leversReady = false, resting = true))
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

    /** With all the neighbours' devices a scan without a filter took a quarter of a core (22.12.2026). */
    @Test fun `without a filter only shortly, and calmer when nothing is found for minutes`() {
        val rounds = (0..60).map { GattLink.scanMs(GattLink.wideScan(it, screenOn = true)) to GattLink.restMs(it) }
        val wide = rounds.filter { it.first < 10_000 }.sumOf { it.first }
        val all = rounds.sumOf { it.first + it.second }
        assertTrue(wide < all / 5)
        assertTrue(rounds.take(12).all { it.second <= 1_000 })       // at first it looks without a pause
        assertTrue(rounds.all { it.second <= 10_000 })               // a trainer switched on later is still found soon
    }
}
