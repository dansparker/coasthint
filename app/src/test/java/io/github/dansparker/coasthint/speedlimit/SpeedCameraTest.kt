package io.github.dansparker.coasthint.speedlimit

import io.github.dansparker.coasthint.roaddb.StoredCamera
import io.github.dansparker.coasthint.roaddb.StoredWay
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpeedCameraTest {
    private val matcher = MapMatcher()
    private val lookAhead = LookAhead(maxDistanceM = 1_500.0)

    /** North-south road: node 1 (0,0) → node 2 (0,500) → node 3 (0,1000), plus a parallel road 80 m east. */
    private fun network(vararg cameras: SpeedCamera) = TestRoads.Builder()
        .node(1, 0.0, 0.0).node(2, 0.0, 500.0).node(3, 0.0, 1_000.0)
        .node(4, 80.0, 0.0).node(5, 80.0, 1_000.0)
        .way(1, 1, 2, maxspeed = 100)
        .way(2, 2, 3, maxspeed = 100)
        .way(3, 4, 5, maxspeed = 50)
        .build()
        .let { RoadNetwork(it.ways.values, it.nodes, cameras.toList()) }

    /** Cameras ahead when driving north (or south) at y = 100. */
    private fun ahead(network: RoadNetwork, bearing: Double = 0.0, y: Double = 100.0): List<CameraAhead> {
        val match = matcher.match(network, TestRoads.at(0.0, y), bearing)!!
        return lookAhead.camerasOn(lookAhead.path(network, match), network.cameras)
    }

    private fun camera(id: Long, x: Double, y: Double, direction: String? = null) =
        SpeedCamera(id, TestRoads.at(x, y), direction)

    @Test
    fun `camera beside the road ahead is found with its distance along the road`() {
        val found = ahead(network(camera(100, 8.0, 700.0)))
        assertEquals(1, found.size)
        assertEquals(600.0, found.single().distanceM, 1.0)
    }

    @Test
    fun `nearest camera comes first`() {
        val found = ahead(network(camera(100, 5.0, 900.0), camera(101, -5.0, 300.0)))
        assertEquals(listOf(101L, 100L), found.map { it.camera.id })
    }

    @Test
    fun `camera at the parallel road is ignored`() {
        assertEquals(emptyList<CameraAhead>(), ahead(network(camera(100, 80.0, 600.0))))
    }

    @Test
    fun `camera behind is ignored`() {
        assertEquals(emptyList<CameraAhead>(), ahead(network(camera(100, 3.0, 50.0))))
    }

    @Test
    fun `camera beyond the look-ahead distance is ignored`() {
        val far = TestRoads.Builder()
            .node(1, 0.0, 0.0).node(2, 0.0, 2_500.0)
            .way(1, 1, 2, maxspeed = 100)
            .build()
            .let { RoadNetwork(it.ways.values, it.nodes, listOf(camera(100, 0.0, 2_000.0))) }
        assertEquals(emptyList<CameraAhead>(), ahead(far))
    }

    @Test
    fun `camera node with direction forward only counts in way direction`() {
        // Camera is node 2 itself, measuring traffic in the direction of way 1 (northbound)
        val net = network(SpeedCamera(2, TestRoads.at(0.0, 500.0), direction = "forward"))
        assertEquals(400.0, ahead(net, bearing = 0.0, y = 100.0).single().distanceM, 0.5)
        assertEquals(emptyList<CameraAhead>(), ahead(net, bearing = 180.0, y = 900.0))
    }

    @Test
    fun `camera node with direction backward only counts against way direction`() {
        val net = network(SpeedCamera(2, TestRoads.at(0.0, 500.0), direction = "backward"))
        assertEquals(emptyList<CameraAhead>(), ahead(net, bearing = 0.0, y = 100.0))
        assertEquals(400.0, ahead(net, bearing = 180.0, y = 900.0).single().distanceM, 0.5)
    }

    @Test
    fun `cameras come from Overpass answers`() {
        val json = """{"elements":[
            {"type":"node","id":1,"lat":48.2,"lon":16.37},
            {"type":"node","id":2,"lat":48.21,"lon":16.37},
            {"type":"node","id":9,"lat":48.205,"lon":16.3701,"tags":{"highway":"speed_camera","maxspeed":"50","direction":"forward"}},
            {"type":"node","id":8,"lat":48.205,"lon":16.3702,"tags":{"highway":"bus_stop"}},
            {"type":"way","id":7,"nodes":[1,2],"tags":{"highway":"primary"}}
        ]}"""
        val camera = OverpassQuery.parse(json).cameras.single()
        assertEquals(9L, camera.id)
        assertEquals(50, camera.maxspeedKmh)
        assertEquals("forward", camera.direction)
    }

    @Test
    fun `Overpass query asks for cameras in the corridor`() {
        val query = OverpassQuery.build(listOf(LatLon(48.2, 16.37)), 250)
        assertTrue("node(around:250,48.200000,16.370000)[highway=speed_camera]" in query, query)
    }

    @Test
    fun `cameras come from the offline database`() {
        val way = StoredWay(1, mapOf("highway" to "primary"), longArrayOf(1, 2), intArrayOf(482_000_000, 482_010_000), intArrayOf(163_700_000, 163_700_000))
        val network = roadNetworkOf(listOf(way), listOf(StoredCamera(9, 482_005_000, 163_700_100, mapOf("maxspeed" to "AT:urban"))))
        val camera = network.cameras.single()
        assertEquals(50, camera.maxspeedKmh)
        assertEquals(48.2005, camera.position.lat, 1e-9)
    }

    @Test
    fun `merging keeps each camera once`() {
        val a = network(camera(100, 5.0, 300.0))
        val b = network(camera(100, 5.0, 300.0), camera(101, 5.0, 600.0))
        assertEquals(listOf(100L, 101L), RoadNetwork.merge(listOf(a, b)).cameras.map { it.id }.sorted())
    }

    @Test
    fun `monitor warns once, 15 seconds ahead but at least 300 m`() {
        val monitor = SpeedCameraMonitor(SpeedCameraSettings(enabled = true))
        val cam = SpeedCamera(100, TestRoads.at(0.0, 0.0))
        // 80 km/h = 22.2 m/s → 333 m
        assertNull(monitor.update(CameraAhead(cam, 400.0), 22.2))
        assertNotNull(monitor.update(CameraAhead(cam, 330.0), 22.2))
        assertNull(monitor.update(CameraAhead(cam, 200.0), 22.2))
        // 30 km/h: at least 300 m
        val slow = SpeedCameraMonitor(SpeedCameraSettings(enabled = true))
        assertNotNull(slow.update(CameraAhead(SpeedCamera(101, TestRoads.at(0.0, 0.0)), 299.0), 8.3))
    }

    @Test
    fun `cameras at the same site are announced together, the next site separately`() {
        val monitor = SpeedCameraMonitor(SpeedCameraSettings(enabled = true))
        assertNotNull(monitor.update(CameraAhead(camera(1, 0.0, 1_000.0), 290.0), 15.0))
        assertNull(monitor.update(CameraAhead(camera(2, 5.0, 1_030.0), 5.0), 15.0))
        assertNotNull(monitor.update(CameraAhead(camera(3, 0.0, 1_200.0), 190.0), 15.0))
    }

    @Test
    fun `monitor is silent when switched off or standing`() {
        val cam = CameraAhead(SpeedCamera(100, TestRoads.at(0.0, 0.0)), 100.0)
        assertNull(SpeedCameraMonitor().update(cam, 20.0))
        assertNull(SpeedCameraMonitor(SpeedCameraSettings(enabled = true)).update(cam, 1.0))
    }
}
