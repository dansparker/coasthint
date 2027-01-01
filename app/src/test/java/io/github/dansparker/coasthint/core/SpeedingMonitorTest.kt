package io.github.dansparker.coasthint.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SpeedingMonitorTest {

    private fun at(kmh: Double, accel: Double = 0.0) = DrivingState(kmhToMps(kmh), accel)

    /** Feeds one fix per second; returns the times (s) and limits of warnings. */
    private fun SpeedingMonitor.drive(vararg fixes: Pair<Double, Int?>, accel: Double = 0.0): List<Pair<Int, Int>> =
        fixes.mapIndexedNotNull { second, (kmh, limit) ->
            update(second * 1000L, at(kmh, accel), limit)?.let { second to it }
        }

    @Test
    fun `warns after three seconds above limit plus tolerance`() {
        val warnings = SpeedingMonitor().drive(*Array(6) { 58.0 to 50 })
        assertEquals(listOf(3 to 50), warnings)
    }

    @Test
    fun `no warning within the tolerance`() {
        assertEquals(emptyList<Pair<Int, Int>>(), SpeedingMonitor().drive(*Array(10) { 55.0 to 50 }))
    }

    @Test
    fun `short peaks do not warn`() {
        val warnings = SpeedingMonitor().drive(60.0 to 50, 60.0 to 50, 55.0 to 50, 60.0 to 50, 60.0 to 50, 55.0 to 50)
        assertEquals(emptyList<Pair<Int, Int>>(), warnings)
    }

    @Test
    fun `only one warning per episode`() {
        assertEquals(1, SpeedingMonitor().drive(*Array(30) { 65.0 to 50 }).size)
    }

    @Test
    fun `warns again after slowing down below the limit`() {
        val monitor = SpeedingMonitor()
        val fixes = Array(5) { 60.0 to 50 } + Array(3) { 52.0 to 50 } + Array(5) { 60.0 to 50 }
        assertEquals(listOf(3 to 50, 11 to 50), monitor.drive(*fixes))
    }

    @Test
    fun `hovering just around the threshold does not repeat the warning`() {
        val fixes = Array(5) { 60.0 to 50 } + Array(3) { 54.0 to 50 } + Array(5) { 60.0 to 50 }
        assertEquals(listOf(3 to 50), SpeedingMonitor().drive(*fixes))
    }

    @Test
    fun `a new lower limit starts a new episode`() {
        val fixes = Array(5) { 90.0 to 80 } + Array(5) { 90.0 to 70 }
        assertEquals(listOf(3 to 80, 8 to 70), SpeedingMonitor().drive(*fixes))
    }

    @Test
    fun `no warning while already slowing down`() {
        assertEquals(emptyList<Pair<Int, Int>>(), SpeedingMonitor().drive(*Array(6) { 70.0 to 50 }, accel = -0.6))
    }

    @Test
    fun `no warning while rolling out after a cue`() {
        val monitor = SpeedingMonitor().apply { onCue(0, kmhToMps(70.0)) }
        assertEquals(emptyList<Pair<Int, Int>>(), monitor.drive(*Array(10) { 57.0 to 50 }, accel = -0.2))
        // Without a cue the same gentle slowdown does not count
        assertEquals(1, SpeedingMonitor().drive(*Array(10) { 57.0 to 50 }, accel = -0.2).size)
    }

    @Test
    fun `driver who ignores the cue is still warned`() {
        val monitor = SpeedingMonitor().apply { onCue(0, kmhToMps(70.0)) }
        assertEquals(listOf(3 to 50), monitor.drive(*Array(10) { 70.0 to 50 }))
    }

    @Test
    fun `a cue long ago no longer matters`() {
        val monitor = SpeedingMonitor().apply { onCue(-61_000, kmhToMps(70.0)) }
        assertEquals(1, monitor.drive(*Array(10) { 57.0 to 50 }, accel = -0.2).size)
    }

    @Test
    fun `no warning without a known limit`() {
        assertEquals(emptyList<Pair<Int, Int>>(), SpeedingMonitor().drive(*Array(6) { 140.0 to null }))
    }

    @Test
    fun `short loss of the limit keeps the episode`() {
        val fixes = Array<Pair<Double, Int?>>(5) { 65.0 to 50 } + arrayOf(65.0 to null) + Array(5) { 65.0 to 50 }
        assertEquals(listOf(3 to 50), SpeedingMonitor().drive(*fixes))
    }

    @Test
    fun `tolerance and switch are configurable`() {
        val strict = SpeedingMonitor(SpeedWarningSettings(toleranceKmh = 3.0))
        assertEquals(listOf(3 to 50), strict.drive(*Array(5) { 54.0 to 50 }))
        val off = SpeedingMonitor(SpeedWarningSettings(enabled = false))
        assertNull(off.drive(*Array(10) { 90.0 to 50 }).firstOrNull())
    }
}
