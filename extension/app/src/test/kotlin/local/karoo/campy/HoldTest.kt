package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeverHoldTest {
    private val min = 60_000L

    @Test fun `nothing is held before the trainer comes`() {
        assertFalse(LeverHold().wanted(5_000, rideOn = false))
    }

    /** The ride is saved, the profile stays Indoor, the trainer keeps its power. */
    @Test fun `ten minutes after the last pedal stroke the groupset may sleep`() {
        val h = LeverHold()
        h.used(0)
        h.used(44 * min)                                       // the end of the workout
        assertTrue(h.wanted(53 * min, rideOn = false))
        assertFalse(h.wanted(54 * min, rideOn = false))
        assertFalse(h.wanted(48 * 60 * min, rideOn = false))   // two days later
    }

    @Test fun `a break in a ride does not let go`() {
        val h = LeverHold()
        h.used(0)
        assertTrue(h.wanted(29 * min, rideOn = true))
        assertFalse(h.wanted(30 * min, rideOn = true))
    }

    @Test fun `the first pedal stroke takes the levers back`() {
        val h = LeverHold()
        h.used(0)
        assertFalse(h.wanted(60 * min, rideOn = false))
        h.used(61 * min)
        assertTrue(h.wanted(61 * min, rideOn = false))
        h.begin()
        assertFalse(h.wanted(61 * min, rideOn = false))
    }

    @Test fun `a trainer that drops and comes back by itself does not hold the levers again`() {
        val h = LeverHold()
        h.trainerCame(0)
        assertTrue(h.wanted(9 * min, rideOn = false))
        assertFalse(h.wanted(10 * min, rideOn = false))
        h.trainerCame(11 * min)
        assertFalse(h.wanted(11 * min, rideOn = false))
        h.used(12 * min)                                       // but a pedal stroke does
        assertTrue(h.wanted(12 * min, rideOn = false))
        h.begin()                                              // and so does choosing Indoor anew
        h.trainerCame(200 * min)
        assertTrue(h.wanted(200 * min, rideOn = false))
    }

    @Test fun `a trainer plugged in again hours later does`() {
        val h = LeverHold()
        h.trainerCame(0)
        h.trainerBack(20_000)                                  // a short drop
        h.trainerCame(12 * min)
        assertFalse(h.wanted(12 * min, rideOn = false))
        h.trainerBack(180 * min)
        h.trainerCame(200 * min)
        assertTrue(h.wanted(200 * min, rideOn = false))
    }

    @Test fun `a moved bike gets the levers for five minutes, a ridden one for longer`() {
        val h = LeverHold()
        h.used(0)
        assertFalse(h.wanted(60 * min, rideOn = false))
        h.stirred(60 * min)
        assertTrue(h.wanted(64 * min, rideOn = false))
        assertFalse(h.wanted(65 * min, rideOn = false))        // only bumped into
        h.stirred(80 * min)
        h.used(82 * min)                                       // on the bike and off
        assertTrue(h.wanted(91 * min, rideOn = false))
        assertFalse(h.wanted(92 * min, rideOn = false))
    }

    /** Let go, it showed for 178 s more, by itself. That is not somebody moving the bike. */
    @Test fun `the derailleur shows for three minutes after it was let go`() {
        assertFalse(LeverHold.quiet(leftAt = 0, now = 178_000))
        assertFalse(LeverHold.quiet(leftAt = 0, now = 200_000))
        assertTrue(LeverHold.quiet(leftAt = 0, now = 211_000))
        assertTrue(LeverHold.quiet(leftAt = null, now = 5_000))   // never held: asleep when the trainer came
    }

    @Test fun `a trainer that only stands there is not riding`() {
        assertFalse(LeverHold.riding(Ftms.BikeData(0.0, 0.0, 3)))
        assertFalse(LeverHold.riding(Ftms.BikeData(0.0, 0.0, 0)))
        assertFalse(LeverHold.riding(Ftms.BikeData(null, null, null)))
        assertTrue(LeverHold.riding(Ftms.BikeData(24.0, 85.0, 180)))
        assertTrue(LeverHold.riding(Ftms.BikeData(0.0, 60.0, 0)))
    }
}

class WaitingDerailleurTest {
    /** Let go, and the first real shift came 60 s later (22.12.2026). */
    @Test
    fun `after the indoor mode it waits for a minute`() {
        assertEquals(0, LeverHold.waitsFor(null, 5_000))
        assertEquals(60, LeverHold.waitsFor(5_000, 5_000))
        assertEquals(42, LeverHold.waitsFor(5_000, 23_000))
        assertEquals(1, LeverHold.waitsFor(5_000, 64_900))
        assertEquals(0, LeverHold.waitsFor(5_000, 65_000))
        assertEquals(0, LeverHold.waitsFor(5_000, 9_000_000))
    }
}

class BlindSwitchTest {
    /**
     * A Karoo setting as Android 12 keeps it: writing answers whether the value or the writer
     * changed, and every such change is told [delay] ms later, without the value.
     */
    private class Karoo(var value: Boolean = false, var writer: String = "us", var delay: Long = 10) {
        var now = 100_000L
        val writes = ArrayList<Boolean>()
        private val todo = ArrayList<Pair<Long, () -> Unit>>()
        val switch = BlindSwitch({ v -> writes += v; put(v, "us") }, { now })

        fun put(v: Boolean, by: String): Boolean {
            if (v == value && by == writer) return false
            value = v
            writer = by
            todo += (now + delay) to { switch.changed() }
            return true
        }

        fun run(ms: Long) {
            val until = now + ms
            while (true) {
                val next = todo.filter { it.first <= until }.minByOrNull { it.first } ?: break
                todo.remove(next)
                now = maxOf(now, next.first)
                next.second()
            }
            now = until
        }
    }

    @Test fun `on, off and on again`() {
        val k = Karoo()
        val said = ArrayList<Boolean>()
        repeat(3) { said += k.switch.toggle(); k.run(3000) }
        assertEquals(listOf(true, false, true), k.writes)
        assertEquals(listOf(true, false, true), said)
        assertTrue(k.value)
    }

    /** The add-on was updated or restarted while Battery Save was on: it thinks it is off. */
    @Test fun `the first press works though it was already on`() {
        val k = Karoo(value = true)
        assertFalse(k.switch.toggle())
        assertFalse(k.value)
        k.run(3000)
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
    }

    @Test fun `a tap on the tile in the Control Center is followed`() {
        val k = Karoo()
        k.switch.pageShown(heldBack = false)
        k.run(3000)
        k.put(true, "tile")
        k.run(1000)
        assertTrue(k.switch.on)
        assertFalse(k.switch.toggle())
        assertFalse(k.value)
    }

    /** After a real restart: told 10.0 s after it was written, and the first press was lost (22.12.2026). */
    @Test fun `told ten seconds late it is still the Karoo itself`() {
        val k = Karoo(delay = 10_000)
        k.switch.pageShown(heldBack = true)
        k.run(90)
        k.put(false, "ride app")
        k.run(5_000)
        k.switch.pageShown(heldBack = false)          // the rider turns the page meanwhile
        k.run(60_000)
        assertFalse(k.switch.on)
        k.delay = 10
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
        k.run(3000)
        assertFalse(k.switch.toggle())
        assertFalse(k.value)
    }

    /** Which comes first, the page or the writing, can't be told from the log of that restart. */
    @Test fun `told late, and written before the page was told`() {
        val k = Karoo(delay = 10_000)
        k.put(false, "ride app")
        k.run(700)
        k.switch.pageShown(heldBack = false)          // it hasn't written since the start, so far as we know
        k.run(60_000)
        assertFalse(k.switch.on)
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
    }

    @Test fun `a press before the late word counts`() {
        val k = Karoo(delay = 10_000)
        k.switch.pageShown(heldBack = true)
        k.run(90)
        k.put(false, "ride app")
        k.run(4_000)
        k.delay = 10
        assertTrue(k.switch.toggle())
        k.run(20_000)
        assertTrue(k.switch.on)
        assertFalse(k.switch.toggle())
        assertFalse(k.value)
    }

    /** As it goes after a start: a page is told when we connect, and twice when the Ride screen opens. */
    @Test fun `pages told before the opening use nothing up`() {
        val k = Karoo(delay = 10_000)
        k.switch.pageShown(heldBack = false)
        k.run(11_300)
        k.switch.pageShown(heldBack = false)
        k.run(270)
        k.switch.pageShown(heldBack = false)
        k.run(140)
        k.put(false, "ride app")
        k.run(60_000)
        assertFalse(k.switch.on)
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
    }

    @Test fun `a hand on the tile ten seconds after a page was turned is followed`() {
        val k = Karoo()
        k.switch.pageShown(heldBack = false)
        k.run(90)
        k.put(false, "ride app")                      // its one writing after the start, told at once
        k.run(60_000)
        k.switch.pageShown(heldBack = false)
        k.run(10_500)
        k.put(true, "tile")
        k.run(1000)
        assertTrue(k.switch.on)
        assertFalse(k.switch.toggle())
        assertFalse(k.value)
    }

    /** Seen at a start: both settings written again, off as they were, and the first press was lost. */
    @Test fun `the Karoo writing it again at the start is not a change`() {
        val k = Karoo()
        k.switch.pageShown(heldBack = false)
        k.run(75)
        k.put(false, "ride app")
        k.run(60_000)
        assertFalse(k.switch.on)
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
    }

    @Test fun `on from yesterday, put to off by the Karoo at the start`() {
        val k = Karoo()
        k.switch.toggle()
        k.run(5000)
        k.switch.pageShown(heldBack = false)
        k.run(75)
        k.put(false, "ride app")
        k.run(5000)
        assertTrue(k.switch.toggle())
        assertTrue(k.value)
    }

    /** On a dark screen Android keeps its word back; 1.0 before this took the silence for "already so" and undid the press. */
    @Test fun `on a dark screen every press counts too`() {
        val k = Karoo(delay = 10_000)
        assertTrue(k.switch.toggle())
        k.run(2000)
        assertTrue(k.value)
        assertFalse(k.switch.toggle())
        k.run(2000)
        assertFalse(k.value)
        k.run(30_000)                                          // both words come
        assertFalse(k.switch.on)
        assertTrue(k.switch.toggle())
        assertEquals(listOf(true, false, true), k.writes)
    }
}
