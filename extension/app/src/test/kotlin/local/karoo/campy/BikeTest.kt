package local.karoo.campy

import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.StreamState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BikeTest {
    private fun line(page: String, frame: String = "[11][4E][03]") = " 1797954478.414  1234  3102 W antradio: Rx $frame$page[C0][39][30][22][05][20][B8][B0]"

    /** A Super Record X as the Karoo 3 logged it on 22.12.2026; the Karoo itself called 33 the left and 43 the right shifter. */
    @Test
    fun `the parts say how full they are`() {
        fun read(page: String) = ButtonWatcher.parseCharge(line(page))?.let { "${it.part} ${it.charge.level}" }
        assertEquals("REAR NEW", read("[52][FF][23][00][00][00][4C][18]"))
        assertEquals("LEFT NEW", read("[52][FF][33][FF][FF][FF][00][13]"))
        assertEquals("RIGHT NEW", read("[52][FF][43][FF][FF][FF][00][13]"))
        assertEquals("FRONT LOW", read("[52][FF][14][00][00][00][10][47]"))
        assertEquals("REAR CRITICAL", read("[52][FF][23][00][00][00][00][D6]"))         // the top bit is about the hours
        assertNull("after a pause the levers don't know", read("[52][FF][43][FF][FF][FF][FF][7F]"))
        assertNull("the whole system is no part", read("[52][FF][03][00][00][00][4C][18]"))
        assertNull(read("[02][01][03][00][00][00][00][00]"))
        assertNull(read("[01][08][01][E3][4D][00][00][00]"))
        val seen = ButtonWatcher.parseCharge(line("[52][FF][23][00][00][00][4C][18]", "[A4][11][4E][01]"))!!       // Karoo 2
        assertEquals("12345-34-5", seen.sensor)
        assertEquals(1797954478414, seen.charge.atMs)
    }

    @Test
    fun `batteries are kept, but not those of another bike`() {
        val a = Charges().with("a", Part.REAR, Charge(Battery.NEW, 100)).with("a", Part.LEFT, Charge(Battery.OK, 200)).with("a", Part.REAR, Charge(Battery.GOOD, 1797954478414))
        assertEquals(mapOf(Part.REAR to Charge(Battery.GOOD, 1797954478414), Part.LEFT to Charge(Battery.OK, 200)), a.of)
        assertEquals(a, Charges.load(a.save()))
        assertEquals(Charges(), Charges.load(""))
        assertEquals(Charges("x"), Charges.load("x;nonsense;9 9 9;2 7 1;"))
        val b = a.with("b", Part.RIGHT, Charge(Battery.LOW, 300))
        assertEquals(setOf(Part.RIGHT), b.of.keys)
    }

    private fun stream(vararg values: Pair<String, Int>) = StreamState.Streaming(DataPoint("x", values.associate { it.first to it.second.toDouble() }))
    private val rear = stream(DataType.Field.SHIFTING_REAR_GEAR to 4, DataType.Field.SHIFTING_REAR_GEAR_MAX to 13)

    @Test
    fun `the gear out of the Karoo's streams`() {
        assertEquals(RealGear(4, 13, null, null), RealGear.of(rear, StreamState.NotAvailable))
        assertEquals(RealGear(4, 13, 2, 2, 23, 50), RealGear.of(
            stream(DataType.Field.SHIFTING_REAR_GEAR to 4, DataType.Field.SHIFTING_REAR_GEAR_MAX to 13, DataType.Field.SHIFTING_REAR_GEAR_TEETH to 23),
            stream(DataType.Field.SHIFTING_FRONT_GEAR to 2, DataType.Field.SHIFTING_FRONT_GEAR_MAX to 2, DataType.Field.SHIFTING_FRONT_GEAR_TEETH to 50)))
        // Without a front derailleur the groupset sends 7, "not known", of 2.
        assertNull(RealGear.of(rear, stream(DataType.Field.SHIFTING_FRONT_GEAR to 8, DataType.Field.SHIFTING_FRONT_GEAR_MAX to 2))!!.ring)
        assertNull(RealGear.of(StreamState.Searching, StreamState.Searching))
        assertNull(RealGear.of(StreamState.NotAvailable, stream(DataType.Field.SHIFTING_FRONT_GEAR to 1)))
    }

    @Test
    fun `cassettes and chainrings`() {
        assertEquals(listOf("10-29", "10-33", "11-32", "11-36", "9-42", "10-48"), Gearing.CASSETTES.keys.toList())
        for (teeth in Gearing.CASSETTES.values) { assertEquals(13, teeth.size); assertEquals(teeth.sorted().distinct(), teeth) }
        assertTrue(Gearing.CASSETTES.keys.containsAll(Gearing.GRAVEL))
        assertEquals("cog 1 is the biggest", 48, Gearing.cog("10-48", 1, 13))
        assertEquals(10, Gearing.cog("10-48", 13, 13))
        assertNull("another number of cogs", Gearing.cog("10-48", 1, 12))
        assertNull(Gearing.cog("", 1, 13))
        assertEquals("ring 1 is the small one", 36, Gearing.ring("52/36", 1))
        assertEquals(52, Gearing.ring("52/36", 2))
        assertNull(Gearing.ring("52/36", null))
        assertEquals("the only one", 42, Gearing.ring("42", null))
        assertNull(Gearing.ring("", 1))
    }

    private fun charges(vararg of: Pair<Part, Battery>) = Charges("x", of.associate { it.first to Charge(it.second, 1_000) })
    private val mine = charges(Part.REAR to Battery.NEW, Part.LEFT to Battery.NEW, Part.RIGHT to Battery.NEW)
    private val gear = RealGear(4, 13, null, 2)

    @Test
    fun `the gear in as many words as are known`() {
        fun said(g: RealGear?, cassette: String = "", rings: String = "") = BikeFace.of(g, mine, cassette, rings, Groupset.HERE).number
        assertEquals("4/13", said(gear))
        assertEquals("30T", said(gear, "10-48"))
        assertEquals("42×30", said(gear, "10-48", "42"))
        assertEquals("one of two isn't guessed", "26T", said(gear, "11-36", "52/36"))
        assertEquals("36×26", said(RealGear(4, 13, 1, 2), "11-36", "52/36"))
        assertEquals("what the Karoo knows comes first", "50×23", said(RealGear(4, 13, 2, 2, 23, 50), "10-48", "42"))
        assertEquals("–", said(null, "10-48", "42"))
    }

    /** A front derailleur, or a lever that only brakes: what was never heard of isn't shown. */
    @Test
    fun `only the parts that are there`() {
        fun face(c: Charges, cassette: String = "") = BikeFace.of(gear, c, cassette, "", Groupset.HERE)
        assertFalse(face(mine).front)
        assertTrue(face(charges(Part.FRONT to Battery.OK, Part.REAR to Battery.OK)).front)
        assertEquals(setOf(Part.REAR, Part.RIGHT), face(charges(Part.REAR to Battery.OK, Part.RIGHT to Battery.OK)).levels.keys)
        assertTrue("one chainring: most likely an X", face(mine).gravel)
        assertFalse(face(charges(Part.FRONT to Battery.OK)).gravel)
        assertFalse("the cassette knows better", face(mine, "10-33").gravel)
        assertTrue(face(charges(Part.FRONT to Battery.OK), "9-42").gravel)
    }

    @Test
    fun `the row of cogs falls from the biggest to the smallest`() {
        for (heights in Gearing.CASSETTES.values.map { BikeFace.heights(it, 13) } + listOf(BikeFace.heights(null, 13), BikeFace.heights(null, 12))) {
            assertEquals(1f, heights.first(), 1e-6f)
            assertEquals(.3f, heights.last(), 1e-6f)
            assertTrue(heights.zipWithNext().all { (a, b) -> a > b })
        }
        assertEquals(1, BikeFace.heights(null, 1).size)
    }

    @Test
    fun `the line under the picture`() {
        fun hint(c: Charges, s: Groupset = Groupset.HERE, g: RealGear? = gear, cassette: String = "10-48", now: Long = 2_000) = BikeFace.hint(BikeFace.of(g, c, cassette, "42", s), c, s, now)
        assertEquals("All batteries are fine." to false, hint(mine))
        assertEquals("Rear derailleur: charge it soon" to true, hint(charges(Part.REAR to Battery.LOW)))
        assertEquals("Left lever: new battery soon" to true, hint(charges(Part.REAR to Battery.OK, Part.LEFT to Battery.CRITICAL), Groupset.AWAY, null))
        assertEquals("Tap the gear to choose your cassette." to false, hint(mine, cassette = ""))
        assertEquals("a cassette that isn't in the list is asked for once only", "All batteries are fine." to false, hint(mine, cassette = Gearing.OTHER))
        assertEquals("4/13", BikeFace.of(gear, mine, Gearing.OTHER, Gearing.OTHER, Groupset.HERE).number)
        assertEquals("The batteries show within a minute." to false, hint(Charges()))
        assertTrue(hint(mine, Groupset.MISSING, null).second)
        assertTrue(hint(mine, now = 3 * 86_400_000L).first.startsWith("Batteries as of 1 Jan"))
        // They have to fit on one line of the Karoo: 480 wide, 20 high letters.
        for (s in Groupset.entries) assertTrue(hint(mine, s, null).first.length <= 44)
    }
}
