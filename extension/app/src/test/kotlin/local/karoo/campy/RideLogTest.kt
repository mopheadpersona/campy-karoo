package local.karoo.campy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date

class RideLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `a line per call under the header, blanks for what is unknown`() {
        val log = RideLog(tmp.root, now = { Date(0) })
        log.add(listOf(null, 3, 0.576, 30.0, 85.5, 120, 48.123, 0.3, 0.07))
        log.close()
        val lines = tmp.root.listFiles()!!.single().readLines()
        assertEquals(RideLog.HEADER, lines[0])
        assertEquals(RideLog.HEADER.split(",").size, lines[1].split(",").size)
        assertTrue(lines[1].endsWith(",,3,0.58,30.00,85.50,120,48.12,0.30,0.07"))
    }

    @Test fun `only the newest files stay`() {
        for (i in 1..5) File(tmp.root, "2026120$i-100000.csv").writeText("x")
        val log = RideLog(tmp.root, keep = 3)
        log.add(listOf(1))
        log.close()
        assertEquals(3, tmp.root.listFiles()!!.size)
        assertFalse(File(tmp.root, "20261203-100000.csv").exists())
        assertTrue(File(tmp.root, "20261205-100000.csv").exists())
    }
}
