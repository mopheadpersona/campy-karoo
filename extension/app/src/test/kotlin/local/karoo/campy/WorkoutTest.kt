package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WorkoutTest {
    private fun zwo(body: String) = Workout.parseZwo("<workout_file><name>T</name><workout>$body</workout></workout_file>".byteInputStream(), "t.zwo")

    @Test
    fun blocksOfEveryKind() {
        val w = zwo("""
            <Warmup Duration="300" PowerLow="0.4" PowerHigh="0.7"/>
            <SteadyState Duration="60" Power="0.8" Cadence="95"/>
            <IntervalsT Repeat="2" OnDuration="30" OffDuration="90" OnPower="1.2" OffPower="0.5"/>
            <FreeRide Duration="45" FlatRoad="1"/>
            <MaxEffort Duration="20"/>
            <textevent timeoffset="10" message="hi"/>
            <Cooldown Duration="120" PowerLow="0.6" PowerHigh="0.3"/>
        """)
        assertEquals("T", w.name)
        assertEquals(listOf(
            Step.Erg(300, 0.4, 0.7), Step.Erg(60, 0.8, 0.8, 95),
            Step.Erg(30, 1.2, 1.2), Step.Erg(90, 0.5, 0.5), Step.Erg(30, 1.2, 1.2), Step.Erg(90, 0.5, 0.5),
            Step.Free(45), Step.Free(20, maxEffort = true), Step.Erg(120, 0.6, 0.3),
        ), w.steps)
        assertEquals(300 + 60 + 240 + 45 + 20 + 120, w.seconds)
    }

    @Test
    fun wattsFollowRampsAndLetGoInFreeBlocks() {
        val w = zwo("""<Warmup Duration="100" PowerLow="0.5" PowerHigh="1.0"/><FreeRide Duration="30"/><SteadyState Duration="60" Power="0.6"/>""")
        assertEquals(100, w.watts(0.0, 200))
        assertEquals(150, w.watts(50.0, 200))
        assertNull(w.watts(110.0, 200))                // free: ERG off
        assertEquals(120, w.watts(130.0, 200))
        assertNull(w.watts(500.0, 200))                // over
        val spot = w.at(110.0)!!
        assertEquals(1, spot.index)
        assertEquals(20.0, spot.left, 1e-9)
    }

    @Test
    fun theWorkoutsThatComeWithTheAddOnRead() {
        val dir = File("src/main/assets/workouts")
        val files = dir.listFiles { f -> f.name.endsWith(".zwo") }.orEmpty()
        assertTrue("no workouts in $dir", files.isNotEmpty())
        for (f in files) {
            val w = f.inputStream().use { Workout.parseZwo(it, f.name) }
            assertTrue("${f.name} has no free block", w.steps.any { it is Step.Free })
            assertTrue("${f.name} has no ERG block", w.steps.any { it is Step.Erg })
        }
        val sprints = File(dir, "sprints-with-free-holes.zwo").inputStream().use { Workout.parseZwo(it, "x") }
        assertEquals("Sprints with free holes", sprints.name)
        assertEquals(55 * 60, sprints.seconds)
        assertEquals(6, sprints.steps.count { it is Step.Free })
    }

    @Test
    fun clockReads() {
        assertEquals("0:30", clock(30.0))
        assertEquals("52:00", clock(3120.0))
    }
}
