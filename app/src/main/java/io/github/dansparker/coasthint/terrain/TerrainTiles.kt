package io.github.dansparker.coasthint.terrain

import io.github.dansparker.coasthint.core.Backoff
import io.github.dansparker.coasthint.speedlimit.LatLon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Terrain heights from the public "Terrain Tiles" data set. Tiles are loaded in the background
 * and kept as files in [cacheDir], so known areas work without a network. The server only learns
 * which tile (about 6.5 km wide) is needed, never the position. Call from the thread [scope]
 * runs on.
 */
class TerrainTiles(
    private val scope: CoroutineScope,
    private val cacheDir: File,
    /** Turns PNG data into ARGB pixels. */
    private val decode: (ByteArray) -> IntArray,
    private val fetch: (TileId) -> ByteArray = ::download,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxFiles: Int = 300,
) : ElevationSource {
    private val tiles = object : LinkedHashMap<TileId, ElevationTile>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<TileId, ElevationTile>) = size > MAX_IN_MEMORY
    }
    private val backoff = Backoff(initialMillis = 15_000, maxMillis = 300_000)
    private var job: Job? = null
    private var retryAtMillis = 0L

    override fun elevationM(position: LatLon): Double? = tiles[TileId.at(position)]?.elevationM(position)

    /** Makes sure the tiles around [positions] are, or soon will be, available. */
    fun prefetch(positions: List<LatLon>, nowMillis: Long) {
        if (job?.isActive == true || nowMillis < retryAtMillis) return
        val missing = positions.map(TileId::at).firstOrNull { it !in tiles } ?: return
        job = scope.launch {
            try {
                tiles[missing] = withContext(ioDispatcher) { load(missing) }
                backoff.reset()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No network or a bad file: advice goes on without the slope.
                retryAtMillis = nowMillis + backoff.next()
            }
        }
    }

    private fun load(id: TileId): ElevationTile {
        val file = File(cacheDir, "${id.zoom}-${id.x}-${id.y}.png")
        if (file.exists()) {
            try {
                return ElevationTile.fromArgb(id, decode(file.readBytes()))
            } catch (_: Exception) {
                file.delete() // damaged, load it again
            }
        }
        val data = fetch(id)
        val tile = ElevationTile.fromArgb(id, decode(data))
        // A cache that cannot be written must not cost the slope.
        runCatching { store(file, data) }
        return tile
    }

    private fun store(file: File, data: ByteArray) {
        cacheDir.mkdirs()
        file.writeBytes(data)
        cacheDir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(maxFiles).forEach { it.delete() }
    }

    companion object {
        private const val MAX_IN_MEMORY = 9
        private const val TIMEOUT_MILLIS = 20_000
        private const val SERVER = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium"

        private fun download(id: TileId): ByteArray {
            val connection = URL("$SERVER/${id.zoom}/${id.x}/${id.y}.png").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) throw IOException("Terrain HTTP $code")
                return connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
