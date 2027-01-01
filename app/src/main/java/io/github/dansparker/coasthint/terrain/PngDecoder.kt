package io.github.dansparker.coasthint.terrain

import android.graphics.BitmapFactory
import java.io.IOException

/** PNG tile → ARGB pixels. */
fun decodePngTile(data: ByteArray): IntArray {
    val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Not an image")
    try {
        if (bitmap.width != TileId.SIZE || bitmap.height != TileId.SIZE) throw IOException("Unexpected tile size")
        return IntArray(TileId.SIZE * TileId.SIZE).also {
            bitmap.getPixels(it, 0, TileId.SIZE, 0, 0, TileId.SIZE, TileId.SIZE)
        }
    } finally {
        bitmap.recycle()
    }
}
