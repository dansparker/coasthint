package io.github.dansparker.coasthint.terrain

import io.github.dansparker.coasthint.speedlimit.LatLon
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** Ground elevation in metres, or null if it is not known (yet). */
fun interface ElevationSource {
    fun elevationM(position: LatLon): Double?
}

/** Web Mercator tile number. */
data class TileId(val x: Int, val y: Int, val zoom: Int = ZOOM) {
    companion object {
        /** One tile is about 6.5 km wide at 47° N, one pixel about 26 m. */
        const val ZOOM = 12
        const val SIZE = 256

        fun at(position: LatLon): TileId = TileId(
            floor(worldX(position)).toInt() / SIZE,
            floor(worldY(position)).toInt() / SIZE,
        )

        internal fun worldX(p: LatLon): Double = (p.lon + 180) / 360 * SIZE * (1 shl ZOOM)

        internal fun worldY(p: LatLon): Double =
            (1 - asinh(tan(Math.toRadians(p.lat))) / PI) / 2 * SIZE * (1 shl ZOOM)
    }
}

/** The heights of one tile, row by row from the north-west corner. */
class ElevationTile(private val id: TileId, private val heights: FloatArray) {
    init {
        require(heights.size == TileId.SIZE * TileId.SIZE)
    }

    /** Interpolated between the four nearest pixels; at the tile edge the edge pixel is used. */
    fun elevationM(position: LatLon): Double {
        val max = TileId.SIZE - 1.0
        val x = (TileId.worldX(position) - id.x * TileId.SIZE - 0.5).coerceIn(0.0, max)
        val y = (TileId.worldY(position) - id.y * TileId.SIZE - 0.5).coerceIn(0.0, max)
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = minOf(x0 + 1, TileId.SIZE - 1)
        val y1 = minOf(y0 + 1, TileId.SIZE - 1)
        fun h(px: Int, py: Int) = heights[py * TileId.SIZE + px].toDouble()
        val north = h(x0, y0) + (h(x1, y0) - h(x0, y0)) * (x - x0)
        val south = h(x0, y1) + (h(x1, y1) - h(x0, y1)) * (x - x0)
        return north + (south - north) * (y - y0)
    }

    companion object {
        /** "Terrarium" encoding: height = red · 256 + green + blue / 256 − 32768. */
        fun fromArgb(id: TileId, pixels: IntArray) = ElevationTile(
            id,
            FloatArray(pixels.size) { i ->
                val p = pixels[i]
                ((p shr 16 and 0xFF) * 256 + (p shr 8 and 0xFF) + (p and 0xFF) / 256f) - 32768f
            },
        )
    }
}
