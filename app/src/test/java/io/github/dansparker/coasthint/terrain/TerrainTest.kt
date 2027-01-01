package io.github.dansparker.coasthint.terrain

import io.github.dansparker.coasthint.speedlimit.LatLon
import io.github.dansparker.coasthint.speedlimit.PathPoint
import io.github.dansparker.coasthint.speedlimit.RoadWay
import io.github.dansparker.coasthint.speedlimit.TestRoads
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class TerrainTest {
    private val ground = RoadWay(1, listOf(1, 2), "primary")
    private val bridge = RoadWay(2, listOf(2, 3), "primary", onGround = false)

    private fun point(y: Double, way: RoadWay = ground) = PathPoint(TestRoads.at(0.0, y), y, null, way, true)

    /** Height as a function of the metres driven north. */
    private fun terrain(height: (Double) -> Double) = ElevationSource { p ->
        height((p.lat - TestRoads.ORIGIN.lat) / (TestRoads.at(0.0, 1_000.0).lat - TestRoads.ORIGIN.lat) * 1_000)
    }

    @Test
    fun `constant slope is found`() {
        val path = listOf(point(0.0), point(130.0), point(1_000.0))
        assertEquals(0.03, RoadGrade.average(path, 600.0, terrain { 400 + 0.03 * it })!!, 1e-4)
        assertEquals(-0.05, RoadGrade.average(path, 300.0, terrain { 400 - 0.05 * it })!!, 1e-4)
    }

    @Test
    fun `only the stretch up to the event counts`() {
        val hill = terrain { if (it <= 400) 0.0 else (it - 400) * 0.08 }
        val path = listOf(point(0.0), point(1_000.0))
        assertEquals(0.0, RoadGrade.average(path, 400.0, hill)!!, 1e-4)
    }

    @Test
    fun `valley under a bridge is ignored`() {
        val path = listOf(point(0.0), point(400.0), point(600.0, bridge), point(1_000.0))
        val valley = terrain { if (it > 405 && it < 595) 300.0 else 400.0 }
        assertEquals(0.0, RoadGrade.average(path, 1_000.0, valley)!!, 1e-6)
    }

    @Test
    fun `no slope from tunnels, unknown heights or too short stretches`() {
        val flat = terrain { 400.0 }
        assertNull(RoadGrade.average(listOf(point(0.0), point(50.0), point(1_000.0, bridge)), 1_000.0, flat))
        assertNull(RoadGrade.average(listOf(point(0.0), point(1_000.0)), 500.0, { null }))
        assertNull(RoadGrade.average(listOf(point(0.0), point(1_000.0)), 90.0, flat))
        assertNull(RoadGrade.average(listOf(point(0.0), point(300.0)), 800.0, flat))
        assertNull(RoadGrade.average(emptyList(), 500.0, flat))
    }

    @Test
    fun `impossible slopes are capped`() {
        assertEquals(0.10, RoadGrade.average(listOf(point(0.0), point(1_000.0)), 500.0, terrain { it * 0.5 })!!, 1e-9)
    }

    private val bregenz = LatLon(47.503, 9.747)

    @Test
    fun `tile number and pixel decoding`() {
        // Reference: standard slippy map formula at zoom 12
        assertEquals(TileId(2158, 1432), TileId.at(bregenz))
        val argb = 0xFF shl 24 or (129 shl 16) or (144 shl 8) or 128 // 129·256 + 144 + 0.5 − 32768
        val tile = ElevationTile.fromArgb(TileId.at(bregenz), IntArray(256 * 256) { argb })
        assertEquals(400.5, tile.elevationM(bregenz), 1e-6)
    }

    private fun TestScope.tiles(dir: File, fetch: (TileId) -> ByteArray) = TerrainTiles(
        this, dir,
        decode = { data -> if (data.isEmpty()) throw IOException("bad") else IntArray(256 * 256) { 0x819000 } },
        fetch = fetch, ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun `tiles are loaded once and then come from the cache`(@TempDir dir: File) = runTest {
        var loads = 0
        val first = tiles(dir) { loads++; byteArrayOf(1) }
        assertNull(first.elevationM(bregenz))
        repeat(3) {
            first.prefetch(listOf(bregenz), it * 1_000L)
            advanceUntilIdle()
        }
        assertEquals(400.0, first.elevationM(bregenz)!!, 1e-6)
        val second = tiles(dir) { throw IOException("offline") }
        second.prefetch(listOf(bregenz), 0)
        advanceUntilIdle()
        assertNotNull(second.elevationM(bregenz))
        assertEquals(1, loads)
    }

    @Test
    fun `failed loads are retried after a pause`(@TempDir dir: File) = runTest {
        var loads = 0
        val tiles = tiles(dir) { loads++; throw IOException("offline") }
        for (t in listOf(0L, 5_000L, 16_000L)) {
            tiles.prefetch(listOf(bregenz), t)
            advanceUntilIdle()
        }
        assertEquals(2, loads)
        assertNull(tiles.elevationM(bregenz))
    }

    @Test
    fun `damaged cache file is replaced`(@TempDir dir: File) = runTest {
        File(dir, "12-2158-1432.png").writeBytes(ByteArray(0))
        val tiles = tiles(dir) { byteArrayOf(1) }
        tiles.prefetch(listOf(bregenz), 0)
        advanceUntilIdle()
        assertNotNull(tiles.elevationM(bregenz))
    }
}
