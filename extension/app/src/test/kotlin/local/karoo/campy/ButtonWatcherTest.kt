package local.karoo.campy

import io.hammerhead.karooext.models.PauseRide
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.ResumeRide
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonWatcherTest {
    @Test
    fun readsAPressLine() {
        // As the Karoo 2 (1.613) writes it with `logcat -v epoch`.
        val line = "         1795858599.904  3191  3191 D b       : Event received: ButtonPressReceived(12345-34-5, " +
            "AntButtonPress(button=ANT_3, shiftingPressType=SINGLE, functionSetName=null))"
        val press = ButtonWatcher.parse(line)
        assertEquals(ButtonWatcher.Heard("12345-34-5", "ANT_3", "SINGLE", 1795858599904L), press)
    }

    @Test
    fun readsDoubleAndLong() {
        val double = "1795858600.010  3191  3191 D b: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_4, shiftingPressType=DOUBLE, functionSetName=null))"
        val long = "1795858601.500  3191  3191 D b: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_4, shiftingPressType=LONG, functionSetName=x))"
        assertEquals("DOUBLE", ButtonWatcher.parse(double)?.type)
        assertEquals("LONG", ButtonWatcher.parse(long)?.type)
        assertEquals("ANT_4", ButtonWatcher.parse(long)?.button)
    }

    /** 22.12.2026: 3 s after the add-on had started, the Karoo set its clock back by 34 s. */
    @Test
    fun theKaroosClockGoingBackLosesNoPress() {
        val startWall = 1_797_947_584_776L
        val old = ButtonWatcher.OldLines(startWall, startUpMs = 40_000)
        // Read in the first moments: what was in the log before is old, a new press is not.
        assertEquals(true, old.contains(startWall - 86_400_000, nowUpMs = 40_050))
        assertEquals(false, old.contains(startWall + 900, nowUpMs = 40_900))
        // A press 10 s later, stamped 24 s before the start because the clock went back.
        assertEquals(false, old.contains(startWall + 10_000 - 33_900, nowUpMs = 50_000))
    }

    /** As /proc/self/status shows them on the Karoo 3, with READ_LOGS and before the restart. */
    @Test
    fun theLogGroupTellsWhetherReadingIsInEffect() {
        assertEquals(true, LogAccess.hasLogGroup("Name:\tlocal.karoo.campy\nUid:\t10029\t10029\nGroups:\t1007 9997 20029 50029 \n"))
        assertEquals(false, LogAccess.hasLogGroup("Name:\tlocal.karoo.campy\nGroups:\t9997 20029 50029 \n"))
        assertEquals(false, LogAccess.hasLogGroup("Groups:\t11007 9997\n"))
        assertEquals(false, LogAccess.hasLogGroup("Groups:\t\n"))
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
        for (slot in Slots.all) assertEquals(slot, Slots.find(slot.left, slot.press))
    }

    /** The names under which 0.8 and 0.9 kept the rider's choices: an update must find them again. */
    @Test
    fun savedChoicesKeepTheirNames() {
        assertEquals(
            listOf("btn_ANT_3_SINGLE", "btn_ANT_4_SINGLE", "btn_ANT_3_DOUBLE", "btn_ANT_4_DOUBLE", "btn_ANT_3_LONG", "btn_ANT_4_LONG"),
            Slots.all.map { it.key },
        )
        val before = listOf("none", "page_back", "page_next", "zoom_in", "zoom_out", "control_center", "rain_lock", "battery_save", "lap", "gear_up", "gear_down")
        for (id in before) assertEquals(id, Action.of(id)?.id)
        assertEquals(Action.entries.size, Action.entries.map { it.id }.toSet().size)
    }

    /** Every action does something: the Karoo by itself, or one of the few we see to. */
    @Test
    fun everyActionIsSeenTo() {
        val ours = setOf(Action.PIN, Action.RAIN_LOCK, Action.BATTERY_SAVE, Action.GEAR_UP, Action.GEAR_DOWN, Action.NONE)
        assertEquals(ours, Action.entries.filter { it.effect(RideState.Recording) == null }.toSet())
        assertEquals("each its own icon", Action.entries.size, Action.entries.map(Icons::of).toSet().size)
        assertEquals("groups in one piece", Action.entries.map { it.group }.toSet().size, 1 + Action.entries.zipWithNext().count { (a, b) -> a.group != b.group })
    }

    @Test
    fun theFourKeysOfTheKaroo() {
        fun key(a: Action) = a.effect(RideState.Idle)
        assertEquals(PerformHardwareAction.TopLeftPress, key(Action.PAGE_BACK))
        assertEquals(PerformHardwareAction.TopRightPress, key(Action.PAGE_NEXT))
        assertEquals(PerformHardwareAction.BottomLeftPress, key(Action.KEY_BACK))
        assertEquals(PerformHardwareAction.BottomRightPress, key(Action.KEY_SELECT))
        assertEquals(PerformHardwareAction.DrawerActionComboPress, key(Action.DRAWER))
    }

    @Test
    fun pauseGoesOnAgainAndMakesAutoPauseARealOne() {
        assertEquals(PauseRide, Action.PAUSE.effect(RideState.Recording))
        assertEquals(ResumeRide, Action.PAUSE.effect(RideState.Paused(auto = false)))
        assertEquals(PauseRide, Action.PAUSE.effect(RideState.Paused(auto = true)))
        assertNull(Action.PAUSE.effect(RideState.Idle))
    }

    /** Short enough to ring again at the next press, and it ends with a tone, not with silence. */
    @Test
    fun theBellIsShort() {
        assertTrue(Action.RING.tones.sumOf { it.durationMs } in 400..800)
        assertNotNull(Action.RING.tones.last().frequency)
        assertTrue(Action.BELL.worksInTheDark)
    }

    /** Every action id the Karoo may send back as a bonus action is one we know. */
    @Test
    fun bonusActionsInTheManifestAreActions() {
        val xml = java.io.File("src/main/res/xml/extension_info.xml").readText()
        val ids = Regex("""actionId="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
        assertEquals(6, ids.size)
        for (id in ids) assertEquals(id, Action.of(id)?.id)
    }

    @Test
    fun `a battery's five levels are the Karoo's own, in its order`() {
        assertEquals(io.hammerhead.karooext.models.BatteryStatus.entries.map { it.name }.dropLast(1), Battery.entries.map { it.name })
        assertEquals(Battery.NEW, Battery.of(0.0))
        assertEquals(Battery.CRITICAL, Battery.of(4.0))
        assertNull(Battery.of(5.0))                 // INVALID
        assertNull(Battery.of(null))
        assertEquals(listOf(5, 4, 3, 2, 1), Battery.entries.map { it.bars })
        assertEquals(listOf(Battery.LOW, Battery.CRITICAL), Battery.entries.filter { it.low })
    }

    /** As a Karoo 3 wrote them: the first press after the groupset connected, a double click and a hold. */
    @Test
    fun `reads the groupset's own message about a press`() {
        val first = ButtonWatcher.parseMessage("         1797953176.750  1234  3102 W antradio: Rx [11][4E][03][02][01][03][00][00][00][00][00][C0][39][30][22][05][20][BD][B0]")!!
        assertEquals(1, first.count)
        assertEquals(ButtonWatcher.Heard("12345-34-5", "ANT_3", "SINGLE", 1797953176750), first.press)
        val double = ButtonWatcher.parseMessage(" 1797953185.002  1234  3102 W antradio: Rx [11][4E][03][02][03][14][04][03][00][00][00][C0][39][30][22][05][20][BA][B0]")!!
        assertEquals("ANT_4 DOUBLE", "${double.press.button} ${double.press.type}")
        val hold = ButtonWatcher.parseMessage(" 1797953493.982  1234  3102 W antradio: Rx [11][4E][03][02][0B][23][04][14][13][23][00][C0][39][30][22][05][20][AE][B0]")!!
        assertEquals("ANT_3 LONG", "${hold.press.button} ${hold.press.type}")
        assertEquals(11, hold.count)
    }

    /** The Karoo 2 writes the same line with its own frame around it. */
    @Test
    fun `reads the message on the Karoo 2 too`() {
        val m = ButtonWatcher.parseMessage(" 1795858276.388   716  3336 W antradio: Rx [A4][11][4E][01][02][07][14][03][00][00][00][00][C0][39][30][22][05][20][BE][B0][92][B3]")!!
        assertEquals(7, m.count)
        assertEquals("ANT_4 DOUBLE", "${m.press.button} ${m.press.type}")
    }

    @Test
    fun `other radio messages are no presses`() {
        val gear = " 1797954478.414  1234  3102 W antradio: Rx [11][4E][03][01][08][01][E3][4D][00][00][00][C0][39][30][22][05][20][B8][B0]"
        val battery = " 1797954478.414  1234  3102 W antradio: Rx [11][4E][03][52][FF][23][00][00][00][4C][18][C0][39][30][22][05][20][B8][B0]"
        val heart = " 1797954478.414  1234  3102 W antradio: Rx [11][4E][01][02][07][03][03][00][00][00][60][C0][11][22][78][05][20][B8][B0]"
        for (line in listOf(gear, battery, heart)) assertNull(ButtonWatcher.parseMessage(line))
        assertNull(ButtonWatcher.parse(gear))
    }

    /** What logcat itself is asked to look for has to let the same lines through. */
    @Test
    fun `the filter for logcat fits the lines`() {
        val filter = Regex(ButtonWatcher.FILTER)
        assertTrue(filter.containsMatchIn("Rx [11][4E][03][02][01][03][00][00][00][00][00][C0][39][30][22][05][20][BD][B0]"))
        assertTrue(filter.containsMatchIn("Rx [A4][11][4E][01][02][07][14][03][00][00][00][00][C0][39][30][22][05][20][BE][B0][92][B3]"))
        assertTrue(filter.containsMatchIn("Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_3, shiftingPressType=LONG, functionSetName=null))"))
        assertTrue(filter.containsMatchIn("Rx [11][4E][03][52][FF][23][00][00][00][4C][18][C0][39][30][22][05][20][B8][B0]"))
        assertTrue(filter.containsMatchIn("Rx [A4][11][4E][01][52][FF][23][00][00][00][4C][18][C0][39][30][22][05][20][BE][B0][92][B3]"))
        // The gear comes four times a second: it stays out.
        assertFalse(filter.containsMatchIn("Rx [11][4E][03][01][08][01][E3][4D][00][00][00][C0][39][30][22][05][20][B8][B0]"))
        assertFalse(filter.containsMatchIn("Rx [11][4E][01][52][FF][23][00][00][00][4C][18][C0][11][22][78][05][20][B8][B0]"))   // a heart rate belt's battery
        assertFalse(filter.containsMatchIn("Rx [11][4E][01][02][07][03][03][00][00][00][60][C0][11][22][78][05][20][B8][B0]"))
    }
}

class GroupsetTest {
    /** Paired but asleep: up to 0.9 the screen said that none was paired. */
    @Test
    fun `asleep is not unpaired`() {
        assertEquals(Groupset.AWAY, Groupset.of(StreamState.NotAvailable, paired = true))
        assertEquals(Groupset.AWAY, Groupset.of(StreamState.NotAvailable, paired = null))
        assertEquals(Groupset.MISSING, Groupset.of(StreamState.NotAvailable, paired = false))
        assertEquals(Groupset.SEARCHING, Groupset.of(StreamState.Searching, paired = true))
        assertEquals(Groupset.UNKNOWN, Groupset.of(StreamState.Idle, paired = false))
    }
}

/** One press each time, whatever the Karoo's log says about it. */
class OnePressTest {
    /** Feeds log lines the way [ButtonWatcher] and [SmartButtons] do; the epoch time is the clock. */
    private fun done(vararg lines: String): List<String> {
        val once = OnePress()
        val out = mutableListOf<String>()
        var settleAt: Long? = null
        fun act(h: ButtonWatcher.Heard?) { if (h != null) out += Slots.find(h.button, h.type)?.label ?: "unknown" }
        for (line in lines) {
            val message = ButtonWatcher.parseMessage(line)
            val report = ButtonWatcher.parse(line)
            val now = message?.press?.atMs ?: report!!.atMs
            settleAt?.let { if (now >= it) { act(once.settled()); settleAt = null } }
            if (message != null) act(once.message(message, now))
            if (report != null && once.report(report, now)) settleAt = now + OnePress.BURST_MS
        }
        act(once.settled())
        return out
    }

    private fun message(at: String, count: String, presses: String) =
        " $at  1234  3102 W antradio: Rx [11][4E][03][02][$count]$presses[C0][39][30][22][05][20][C9][B0]"

    private fun report(at: String, button: Int, type: String) =
        " $at  2799  3067 D SensorService: Event received: ButtonPressReceived(12345-34-5, AntButtonPress(button=ANT_$button, shiftingPressType=$type, functionSetName=null))"

    /** Seen on a Karoo 3, a hold on the right after the groupset had slept: up to 0.9 nothing happened. */
    @Test
    fun `the new press of a burst is the last one`() {
        val reports = arrayOf(
            report("1797955616.165", 1, "SINGLE"), report("1797955616.165", 1, "SINGLE"),
            report("1797955616.166", 1, "SINGLE"), report("1797955616.166", 1, "SINGLE"),
            report("1797955616.166", 4, "LONG"),
        )
        assertEquals(listOf("Right hold"), done(message("1797955616.158", "01", "[24][00][00][00][00][00]"), *reports))
        // The same without the radio message, should a Karoo not log it.
        assertEquals(listOf("Right hold"), done(*reports))
    }

    /** Seen on a Karoo 2: a left click of 20 s before came once more, then the right one. */
    @Test
    fun `an old press in front of the new one is left out`() {
        assertEquals(listOf("Right click"), done(report("1795862175.580", 3, "SINGLE"), report("1795862175.594", 4, "SINGLE")))
    }

    /** Seen on a Karoo 3: the message came, the Karoo said nothing. Two seconds later both did. */
    @Test
    fun `a press the Karoo doesn't report is done`() {
        assertEquals(listOf("Left click", "Right click"), done(
            message("1797953176.750", "01", "[03][00][00][00][00][00]"),
            message("1797953178.750", "02", "[04][03][00][00][00][00]"),
            report("1797953178.755", 4, "SINGLE"),
        ))
    }

    @Test
    fun `quick presses all count`() {
        assertEquals(List(3) { "Right click" }, done(
            message("1797953178.000", "02", "[04][03][00][00][00][00]"), report("1797953178.005", 4, "SINGLE"),
            message("1797953178.400", "03", "[04][04][03][00][00][00]"), report("1797953178.405", 4, "SINGLE"),
            message("1797953178.800", "04", "[04][04][04][03][00][00]"), report("1797953178.805", 4, "SINGLE"),
        ))
        assertEquals(List(3) { "Right click" }, done(
            report("1797953178.005", 4, "SINGLE"), report("1797953178.405", 4, "SINGLE"), report("1797953178.805", 4, "SINGLE"),
        ))
    }

    @Test
    fun `the same message sent again is no new press`() {
        assertEquals(listOf("Left double"), done(
            message("1797953178.000", "07", "[13][03][00][00][00][00]"), report("1797953178.006", 3, "DOUBLE"),
            message("1797953178.250", "07", "[13][03][00][00][00][00]"),
            message("1797953178.500", "07", "[13][03][00][00][00][00]"),
        ))
    }

    /** One press, a sleep that sets the count back, and the first press after it. */
    @Test
    fun `the same count long after is a new press`() {
        assertEquals(listOf("Left click", "Left click"), done(
            message("1797953178.000", "01", "[03][00][00][00][00][00]"),
            message("1797953778.000", "01", "[03][00][00][00][00][00]"),
        ))
    }

    /** Never seen, but it must not do a press twice. */
    @Test
    fun `a report in front of its message counts once`() {
        assertEquals(listOf("Right double"), done(
            report("1797953178.000", 4, "DOUBLE"),
            message("1797953178.010", "05", "[14][03][00][00][00][00]"),
        ))
    }
}
