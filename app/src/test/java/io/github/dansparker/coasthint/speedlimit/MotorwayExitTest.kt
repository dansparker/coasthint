package io.github.dansparker.coasthint.speedlimit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Driving past an exit must not look like taking it. */
class MotorwayExitTest {
    private val matcher = MapMatcher()
    private val motorway = mapOf("highway" to "motorway", "maxspeed" to "120")
    private val link = mapOf("highway" to "motorway_link", "maxspeed" to "60")

    /** Motorway north, bending slightly left at y=500, where the exit continues straight on. */
    private val exit = TestRoads.Builder()
        .node(1, 0.0, 0.0).node(2, 0.0, 500.0).node(3, -60.0, 1_100.0).node(4, -120.0, 1_700.0)
        .node(5, 6.0, 700.0).node(6, 60.0, 900.0)
        .way(1, 1, 2, tags = motorway).way(2, 2, 3, 4, tags = motorway)
        .way(3, 2, 5, 6, tags = link)
        .build()

    @Test
    fun `the road ahead stays on the motorway even if the exit is straighter`() {
        val match = matcher.match(exit, TestRoads.at(0.0, 300.0), 0.0)!!
        assertNull(LookAhead().nextLowerLimit(exit, match, speedKmh = 110.0))
    }

    @Test
    fun `GPS error towards the exit lane keeps the motorway`() {
        // 40 m after the split: motorway at x=-4, exit at x=1; the fix is on the exit lane.
        val match = matcher.match(exit, TestRoads.at(1.5, 540.0), 0.0, exit.ways.getValue(1))!!
        assertEquals(2L, match.way.id)
    }

    @Test
    fun `really taking the exit is recognised and stays recognised`() {
        val onExit = matcher.match(exit, TestRoads.at(6.0, 690.0), 2.0, exit.ways.getValue(2))!!
        assertEquals(3L, onExit.way.id)
        assertEquals(3L, matcher.match(exit, TestRoads.at(8.0, 710.0), 12.0, onExit.way)!!.way.id)
    }

    @Test
    fun `follows the slip road where the main road ends`() {
        val end = TestRoads.Builder()
            .node(1, 0.0, 0.0).node(2, 0.0, 500.0).node(3, 0.0, 900.0)
            .way(1, 1, 2, tags = motorway).way(2, 2, 3, tags = link)
            .build()
        val match = matcher.match(end, TestRoads.at(0.0, 300.0), 0.0)!!
        assertEquals(60, LookAhead().nextLowerLimit(end, match, speedKmh = 110.0)!!.limitKmh)
    }
}
