package io.github.dansparker.coasthint.roaddb

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.execSQL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CameraStorageTest {
    private val driver = BundledSQLiteDriver()

    private val way = StoredWay(
        1, mapOf("highway" to "primary"), longArrayOf(10, 11),
        intArrayOf(482_000_000, 482_010_000), intArrayOf(163_700_000, 163_700_000),
    )

    private fun build(file: File, source: String, vararg cameras: StoredCamera) {
        driver.open(file.path).use { connection ->
            val writer = RoadDbWriter(connection)
            writer.add(way)
            cameras.forEach(writer::addCamera)
            writer.finish(source, "2026-11-28T12:00:00Z")
        }
    }

    @Test
    fun `cameras are stored with their tags and found by area`(@TempDir dir: File) {
        val file = File(dir, "roads.db")
        build(
            file, "test.osm.pbf",
            StoredCamera(100, 482_005_000, 163_700_100, mapOf("direction" to "forward", "maxspeed" to "50")),
            StoredCamera(101, 470_000_000, 150_000_000, emptyMap()),
        )
        driver.open(file.path, SQLITE_OPEN_READONLY).use { connection ->
            val reader = RoadDbReader(connection)
            assertEquals(2, reader.info().cameraCount)
            val found = reader.camerasIn(Bounds(48.19, 16.36, 48.21, 16.38))
            assertEquals(listOf(100L), found.map { it.id })
            val camera = found.single()
            assertEquals(48.2005, camera.lat, 1e-9)
            assertEquals(16.37001, camera.lon, 1e-9)
            assertEquals(mapOf("direction" to "forward", "maxspeed" to "50"), camera.tags)
        }
    }

    @Test
    fun `cameras at the box edge are included`(@TempDir dir: File) {
        val file = File(dir, "roads.db")
        build(file, "test.osm.pbf", StoredCamera(100, 482_000_000, 163_700_000, emptyMap()))
        driver.open(file.path, SQLITE_OPEN_READONLY).use { connection ->
            assertEquals(1, RoadDbReader(connection).camerasIn(Bounds(48.2, 16.37, 48.21, 16.38)).size)
        }
    }

    @Test
    fun `version 1 files are still readable, without cameras`(@TempDir dir: File) {
        val file = File(dir, "v1.db")
        build(file, "old.osm.pbf")
        // Turn it into a version 1 file: no camera table, old version number
        driver.open(file.path).use { connection ->
            connection.execSQL("DROP TABLE cameras")
            connection.execSQL("DELETE FROM meta WHERE key = 'camera_count'")
            connection.execSQL("UPDATE meta SET value = '1' WHERE key = 'format_version'")
        }
        driver.open(file.path, SQLITE_OPEN_READONLY).use { connection ->
            val reader = RoadDbReader(connection)
            val info = reader.info()
            assertEquals(1, info.formatVersion)
            assertEquals(0, info.cameraCount)
            assertEquals(emptyList<StoredCamera>(), reader.camerasIn(Bounds(-90.0, -180.0, 90.0, 180.0)))
            assertEquals(1, reader.waysIn(Bounds(-90.0, -180.0, 90.0, 180.0)).size)
        }
    }

    @Test
    fun `library merges cameras of several regions`(@TempDir dir: File) {
        val a = File(dir, "a.db").also { build(it, "austria-latest.osm.pbf", StoredCamera(100, 482_005_000, 163_700_000, emptyMap())) }
        val b = File(dir, "b.db").also {
            build(it, "germany-latest.osm.pbf", StoredCamera(100, 482_005_000, 163_700_000, emptyMap()), StoredCamera(200, 482_006_000, 163_700_000, emptyMap()))
        }
        val library = RoadDbLibrary(File(dir, "installed")) { driver.open(it, SQLITE_OPEN_READONLY) }
        a.inputStream().use(library::import)
        b.inputStream().use(library::import)
        assertEquals(listOf(100L, 200L), library.camerasIn(Bounds(48.0, 16.0, 48.5, 16.5)).map { it.id }.sorted())
        library.close()
    }
}
