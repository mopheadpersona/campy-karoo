package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private fun manifest(code: Int, name: String = "1.2", app: String = "local.karoo.campy") =
        """{"label": "Campy Karoo", "packageName": "$app", "latestApkUrl": "https://example.org/a.apk", "latestVersion": "$name", "latestVersionCode": $code, "tags": ["buttons"], "somethingNew": {"a": 1}}"""

    @Test
    fun `only a higher number is news`() {
        assertEquals(Version(12, "1.2"), Updates.newer(manifest(12), 11))
        assertNull(Updates.newer(manifest(11), 11))
        assertNull(Updates.newer(manifest(10), 11))
        assertNull("another add-on's file", Updates.newer(manifest(12, app = "x.y"), 11))
        for (rubbish in listOf("", "Not Found", "<html></html>", "{}", """{"latestVersionCode": "many"}""")) assertNull(rubbish, Updates.newer(rubbish, 11))
    }

    @Test
    fun `the beginning of what is new`() {
        assertEquals("One. Two!", Updates.short("One. Two! Three is too long for it.", 12))
        assertEquals("A page with the…", Updates.short("A page with the bike, its gear and its batteries.", 18))
        assertEquals("All of it.", Updates.short(" All of it. "))
        val notes = "New page Bike: the gear and how full the groupset's batteries are. A press can now pause, ring a bell or drop a pin. Updates tell of themselves."
        assertEquals("New page Bike: the gear and how full the groupset's batteries are.", Updates.short(notes))
        assertEquals("One. Two.", Updates.newer("""{"label": "x", "packageName": "local.karoo.campy", "latestApkUrl": "u", "latestVersion": "1.2", "latestVersionCode": 12, "releaseNotes": "One. Two."}""", 11)?.news)
        assertEquals("no notes, no words", "", Updates.newer(manifest(12), 11)?.news)
    }

    @Test
    fun `once a day, and when the clock was set back`() {
        val day = 24 * 3_600_000L
        val now = 1_798_000_000_000
        assertTrue(Updates.due(0, now))
        assertFalse(Updates.due(now, now))
        assertFalse(Updates.due(now - day + 1, now))
        assertTrue(Updates.due(now - day, now))
        assertTrue(Updates.due(now + 1, now))
    }
}
