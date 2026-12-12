package local.karoo.campy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtmsTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test
    fun targetPowerIsLittleEndianWatts() {
        assertArrayEquals(bytes(0x05, 0x2c, 0x01), Ftms.targetPower(300))
        assertArrayEquals(bytes(0x05, 0x00, 0x00), Ftms.targetPower(-5))
    }

    @Test
    fun simulationCarriesGradeCrrAndCw() {
        // grade 5.25 % = 525 = 0x020d; crr 0.004 = 40; cw 0.51 = 51; no wind
        assertArrayEquals(bytes(0x11, 0, 0, 0x0d, 0x02, 40, 51), Ftms.simulation(5.25, 0.004, 0.51))
        // a downhill: -2 % = -200 = 0xff38
        assertArrayEquals(bytes(0x11, 0, 0, 0x38, 0xff, 0, 0), Ftms.simulation(-2.0, 0.0, 0.0))
        // cw over one byte is capped
        assertEquals(255, Ftms.simulation(0.0, 0.0, 9.0)[6].toInt() and 0xff)
    }

    @Test
    fun bikeDataWithSpeedCadenceAndPower() {
        // flags: bit 2 (cadence) + bit 6 (power) = 0x0044; speed 32.50 km/h = 3250; cadence 90 rpm = 180; power 250 W
        val d = Ftms.parseBikeData(bytes(0x44, 0x00, 0xb2, 0x0c, 0xb4, 0x00, 0xfa, 0x00))!!
        assertEquals(32.5, d.speedKmh!!, 1e-9)
        assertEquals(90.0, d.cadenceRpm!!, 1e-9)
        assertEquals(250, d.powerW)
    }

    @Test
    fun bikeDataSkipsFieldsItDoesNotUse() {
        // flags: average speed (1), cadence (2), distance (4), resistance (5), power (6) = 0x0076
        val d = Ftms.parseBikeData(bytes(0x76, 0x00, 0x10, 0x27, 0x00, 0x00, 0xa0, 0x00, 0x01, 0x02, 0x03, 0x05, 0x00, 0x2c, 0x01))!!
        assertEquals(100.0, d.speedKmh!!, 1e-9)
        assertEquals(80.0, d.cadenceRpm!!, 1e-9)
        assertEquals(300, d.powerW)
    }

    @Test
    fun bikeDataWithoutSpeedWhenMoreDataIsSet() {
        val d = Ftms.parseBikeData(bytes(0x41, 0x00, 0x64, 0x00))!!
        assertNull(d.speedKmh)
        assertEquals(100, d.powerW)
    }

    @Test
    fun shortBikeDataIsIgnored() {
        assertNull(Ftms.parseBikeData(bytes(0x44, 0x00, 0xb2)))
    }

    @Test
    fun controlPointAnswers() {
        val r = Ftms.parseResponse(bytes(0x80, 0x00, 0x01))!!
        assertTrue(r.ok)
        assertEquals("op 0x05: control not permitted", Ftms.parseResponse(bytes(0x80, 0x05, 0x05)).toString())
        assertNull(Ftms.parseResponse(bytes(0x05, 0x00)))
    }
}
