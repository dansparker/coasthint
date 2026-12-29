package io.github.dansparker.coasthint.location

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FixSelectorTest {
    private val selector = FixSelector(chipSilentAfterMillis = 3_000)

    private fun fix(atMillis: Long, source: FixSource, speedMps: Double? = 15.0) =
        PositionFix(atMillis, 47.5, 8.9, speedMps, bearingDeg = 0.0, accuracyM = 5.0, source = source)

    @Test
    fun `chip delivers speed while Google sends only rough positions`() {
        // The drive of 2026-12-03: Google sent a position without speed about every 7 s.
        val used = (0L..60_000L step 1_000).flatMap { t ->
            listOfNotNull(
                fix(t, FixSource.GPS),
                if (t % 7_000 == 0L) fix(t + 100, FixSource.FUSED, speedMps = null) else null,
            )
        }.filter(selector::accept)
        assertEquals(61, used.size)
        assertTrue(used.all { it.source == FixSource.GPS })
    }

    @Test
    fun `no double fixes when both sources work`() {
        assertTrue(selector.accept(fix(1_000, FixSource.GPS)))
        assertFalse(selector.accept(fix(1_200, FixSource.FUSED)))
        assertTrue(selector.accept(fix(2_000, FixSource.GPS)))
    }

    @Test
    fun `Google takes over when the chip is silent, and hands back`() {
        assertTrue(selector.accept(fix(1_000, FixSource.GPS)))
        assertFalse(selector.accept(fix(4_000, FixSource.FUSED)))
        assertTrue(selector.accept(fix(5_000, FixSource.FUSED)))
        assertFalse(selector.accept(fix(4_900, FixSource.GPS)), "older than the last used fix")
        assertTrue(selector.accept(fix(5_900, FixSource.GPS)))
        assertFalse(selector.accept(fix(6_000, FixSource.FUSED)))
    }

    @Test
    fun `chip fix without speed does not block Google`() {
        assertFalse(selector.accept(fix(1_000, FixSource.GPS, speedMps = null)))
        assertTrue(selector.accept(fix(1_100, FixSource.FUSED)))
    }
}
