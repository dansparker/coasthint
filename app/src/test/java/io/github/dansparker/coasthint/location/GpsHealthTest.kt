package io.github.dansparker.coasthint.location

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GpsHealthTest {

    @Test
    fun `regular fixes keep GPS healthy`() {
        val gps = GpsHealth()
        for (t in 0L..60_000L step 1_000) {
            assertNull(gps.onFix(t))
            assertFalse(gps.check(t + 500, startMillis = 0))
        }
        assertFalse(gps.isLost)
    }

    @Test
    fun `no fix after start counts as lost`() {
        val gps = GpsHealth(lostAfterMillis = 10_000)
        assertFalse(gps.check(9_000, startMillis = 0))
        assertTrue(gps.check(10_000, startMillis = 0))
        assertTrue(gps.isLost)
    }

    @Test
    fun `loss is reported once and recovery reports the gap`() {
        val gps = GpsHealth(lostAfterMillis = 10_000)
        gps.onFix(1_000)
        assertTrue(gps.check(12_000, startMillis = 0))
        assertFalse(gps.check(20_000, startMillis = 0))
        // Back after 4.5 minutes
        assertEquals(265_000L, gps.onFix(266_000))
        assertFalse(gps.isLost)
        assertNull(gps.onFix(267_000))
    }
}
