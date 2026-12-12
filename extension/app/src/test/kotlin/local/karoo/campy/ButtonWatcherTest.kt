package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ButtonWatcherTest {
    @Test
    fun readsAPressLine() {
        // As the Karoo 2 (1.613) writes it with `logcat -v epoch`.
        val line = "         1795858599.904  3191  3191 D b       : Event received: ButtonPressReceived(12345-34-5, " +
            "AntButtonPress(button=ANT_3, shiftingPressType=SINGLE, functionSetName=null))"
        val press = ButtonWatcher.parse(line)
        assertEquals(ButtonWatcher.Press("12345-34-5", "ANT_3", "SINGLE", 1795858599904L), press)
    }

    @Test
    fun readsDoubleAndLong() {
        val double = "1795858600.010  3191  3191 D b: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_4, shiftingPressType=DOUBLE, functionSetName=null))"
        val long = "1795858601.500  3191  3191 D b: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_4, shiftingPressType=LONG, functionSetName=x))"
        assertEquals("DOUBLE", ButtonWatcher.parse(double)?.type)
        assertEquals("LONG", ButtonWatcher.parse(long)?.type)
        assertEquals("ANT_4", ButtonWatcher.parse(long)?.button)
    }

    @Test
    fun aBurstCountsOnceAsItsFirstPress() {
        // As seen at 11:35:52: four presses within 65 ms after a pause, newest first.
        val f = ButtonWatcher.BurstFilter(ButtonWatcher.BURST_MS)
        assertEquals(true, f.accept(1_000_000L))
        assertEquals(false, f.accept(1_000_053L))
        assertEquals(false, f.accept(1_000_059L))
        assertEquals(false, f.accept(1_000_065L))
        // The next real press, 3 s later, and quick ones 400 ms apart all count.
        assertEquals(true, f.accept(1_003_000L))
        assertEquals(true, f.accept(1_003_400L))
        assertEquals(true, f.accept(1_003_800L))
    }

    @Test
    fun ignoresOtherLines() {
        assertNull(ButtonWatcher.parse("1795858276.388   716  3336 W antradio: Rx [A4][11][4E][01][01][02]"))
        assertNull(ButtonWatcher.parse("1795858276.388  3191  3191 I HHApp: ignoring function press: enabled=true, suspended=true"))
        // Our own log line about a press must not count as a press.
        assertNull(ButtonWatcher.parse("1795858276.388   311   311 I Campy: Campy: smart button ANT_3 SINGLE: PAGE_BACK"))
        // A SYSTEM press is not one of the rider's.
        assertNull(ButtonWatcher.parse("1795858276.388  3191  3191 D b: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_1, shiftingPressType=SYSTEM, functionSetName=null))"))
    }
}

class SlotsTest {
    /** The defaults are the setup ridden since 28.11.2026. */
    @Test
    fun defaultsAreTheRiddenSetup() {
        fun a(button: String, type: String) = Slots.find(button, type)?.default
        assertEquals(Action.PAGE_BACK, a("ANT_3", "SINGLE"))
        assertEquals(Action.PAGE_NEXT, a("ANT_4", "SINGLE"))
        assertEquals(Action.ZOOM_OUT, a("ANT_3", "DOUBLE"))
        assertEquals(Action.ZOOM_IN, a("ANT_4", "DOUBLE"))
        assertEquals(Action.BATTERY_SAVE, a("ANT_3", "LONG"))
        assertEquals(Action.RAIN_LOCK, a("ANT_4", "LONG"))
        assertNull(Slots.find("ANT_1", "SINGLE"))        // the mode buttons are left alone
    }

    /** Every action id the Karoo may send back as a bonus action is one we know. */
    @Test
    fun bonusActionsInTheManifestAreActions() {
        val xml = java.io.File("src/main/res/xml/extension_info.xml").readText()
        val ids = Regex("""actionId="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
        assertEquals(6, ids.size)
        for (id in ids) assertEquals(id, Action.of(id)?.id)
    }
}
