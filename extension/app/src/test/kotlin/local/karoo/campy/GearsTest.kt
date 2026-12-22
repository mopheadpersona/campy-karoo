package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GearsTest {
    @Test
    fun stepsAndRange() {
        for (step in Gears.STEPS) {
            val g = Gears(step)
            assertEquals(0.6, g.factorOf(1), 1e-9)
            assertTrue("step $step: top gear ${g.factorOf(g.count)}", g.factorOf(g.count) >= 2.06)
            assertTrue("step $step: one gear too many", g.factorOf(g.count - 1) < 2.06)
            for (n in 2..g.count) assertEquals(1 + step / 100.0, g.factorOf(n) / g.factorOf(n - 1), 1e-9)
        }
        assertEquals(12, Gears().count)
        assertEquals(14, Gears(10).count)
        assertEquals(12, Gears(12).count)
        assertEquals(10, Gears(15).count)
        assertEquals(8, Gears(20).count)
    }

    /** It starts in the lightest gear, about Zwift's 8th or 9th. */
    @Test
    fun startsInALightGear() {
        assertEquals(1, Gears().number)
        for (step in Gears.STEPS) {
            val ratio = Gears(step).factor * 48 / 14
            assertTrue("step $step starts at ratio $ratio", ratio in 1.7..2.2)
        }
    }

    @Test
    fun shiftingStopsAtTheEnds() {
        val g = Gears(12, start = 11)
        assertTrue(g.shift(1))
        assertFalse(g.shift(1))
        assertEquals(12, g.number)
        assertTrue(g.shift(-30))
        assertEquals(1, g.number)
    }

    @Test
    fun aNewStepKeepsAboutTheSameGear() {
        val old = Gears(12, start = 7)                   // 0.6 * 1.12^6 = 1.18
        val fresh = Gears(20)
        assertEquals(1.18, fresh.factorOf(fresh.nearest(old.factor)), 0.12)
    }

    private val rider = Physics.Rider(massKg = 83.0)

    /** In the real gear (k = 1) the trainer should give exactly the road's power. */
    @Test
    fun realGearGivesRoadPower() {
        for (v in listOf(5.0, 10.0, 15.0)) {
            val sim = Physics.simFor(rider, 1.0, v, 0.0, 75.0)
            assertEquals(Physics.roadPower(rider, v, 0.0), Physics.trainerPower(sim, v, 75.0), 1.0)
        }
    }

    /** In a gear twice as big, the same pedalling rides twice as fast: the power of that speed. */
    @Test
    fun biggerGearGivesThePowerOfTheVirtualSpeed() {
        for (k in listOf(0.5, 1.5, 2.0)) {
            val v = 8.0
            val sim = Physics.simFor(rider, k, v, 0.0, 75.0)
            assertEquals("k=$k", Physics.roadPower(rider, k * v, 0.0), Physics.trainerPower(sim, v, 75.0), 2.0)
        }
    }

    /** Past what cw can carry, the rest of the air goes into the grade: right at the speed it was worked out for. */
    @Test
    fun hugeGearStillMatchesAtTheCurrentSpeed() {
        val k = 1.6 / 0.75 * 1.2                     // well past cw's one byte
        val v = 11.0
        val sim = Physics.simFor(rider, k, v, 0.0, 75.0)
        assertEquals(Ftms.MAX_CW, sim.cw, 1e-9)
        assertEquals(Physics.roadPower(rider, k * v, 0.0), Physics.trainerPower(sim, v, 75.0), 3.0)
    }

    /** A sprint of about 700 W at 100 rpm is well inside the table, with harder gears left. */
    @Test
    fun sprintFitsInTheTable() {
        val vT = 100 / 60.0 * 48 / 14 * 2.1              // 12 m/s on the trainer
        val g = Gears()
        val watts = (1..g.count).map { n -> Physics.roadPower(rider, vT * g.factorOf(n), 0.0) }
        val gear = watts.indexOfFirst { it > 700 } + 1
        assertTrue("a 700 W sprint at 100 rpm lands in gear $gear", gear in 6..9)
    }

    /**
     * Cruising at 90 rpm: a click is felt but doesn't jump (1.4 times the watts was right, 1.6 too
     * much), and the lightest gear is about the KICKR's own least, so no two light gears feel the same.
     */
    @Test
    fun clicksAreEvenWhereTheRiderCruises() {
        val vT = 90 / 60.0 * 48 / 14 * 2.1
        val g = Gears()
        val watts = (1..g.count).map { n -> Physics.roadPower(rider, vT * g.factorOf(n), 0.0) }
        assertTrue("lightest gear ${watts.first()} W", watts.first() in 60.0..90.0)
        for ((a, b) in watts.zipWithNext()) assertTrue("$a -> $b W", b / a in 1.25..1.45)
    }

    /** The grade the trainer is told scales with the weight it assumes. */
    @Test
    fun trainerWeightScalesTheGrade() {
        val light = Physics.simFor(rider, 1.0, 5.0, 0.05, 60.0)
        val heavy = Physics.simFor(rider, 1.0, 5.0, 0.05, 90.0)
        assertTrue(light.gradePercent > heavy.gradePercent)
        assertEquals(Physics.roadPower(rider, 5.0, 0.05), Physics.trainerPower(light, 5.0, 60.0), 1.0)
        assertEquals(Physics.roadPower(rider, 5.0, 0.05), Physics.trainerPower(heavy, 5.0, 90.0), 1.0)
    }
}
