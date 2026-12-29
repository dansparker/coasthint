package io.github.dansparker.coasthint.location

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpsStatsTest {
    @Test
    fun `reports counts per source and starts anew`() {
        val stats = GpsStats()
        stats.onSatellites(Satellites(used = 9, visible = 28))
        stats.onFix(PositionFix(0, 47.5, 8.9, 10.0, 0.0, 4.0, FixSource.GPS))
        stats.onFix(PositionFix(0, 47.5, 8.9, 10.0, 0.0, 4.0, FixSource.FUSED))
        stats.onFix(PositionFix(0, 47.5, 8.9, null, null, 23.4, FixSource.FUSED))
        assertEquals(
            "satellites 9 of 28 used, fixes from GPS chip 1, from Google 1, without speed 1 (accuracy 23 m)",
            stats.report(),
        )
        assertEquals("satellites no data, fixes from GPS chip 0, from Google 0, without speed 0", stats.report())
    }
}
