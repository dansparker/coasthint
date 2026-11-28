package io.github.dansparker.coasthint.speedlimit

import kotlin.math.max

/** A fixed speed camera from OpenStreetMap (node with `highway=speed_camera`). */
data class SpeedCamera(
    val id: Long,
    val position: LatLon,
    /** OSM `direction`: "forward"/"backward" relative to the way it sits on, or a bearing; null if unknown. */
    val direction: String? = null,
    val maxspeedKmh: Int? = null,
) {
    companion object {
        fun fromTags(id: Long, position: LatLon, tags: Map<String, String>) = SpeedCamera(
            id = id,
            position = position,
            direction = tags["direction"],
            maxspeedKmh = (MaxspeedParser.parse(tags["maxspeed"]) as? Maxspeed.Limit)?.kmh,
        )
    }
}

data class SpeedCameraSettings(val enabled: Boolean = false)

/**
 * Decides when to warn about a speed camera ahead: once per camera, when it is closer than
 * [warnSeconds] of driving, but at least [minWarnDistanceM]. Pure Kotlin.
 */
class SpeedCameraMonitor(
    var settings: SpeedCameraSettings = SpeedCameraSettings(),
    private val minWarnDistanceM: Double = 300.0,
    private val warnSeconds: Double = 15.0,
    private val minSpeedMps: Double = 5.0,
) {
    private val warned = LinkedHashSet<Long>()

    fun update(camera: CameraAhead?, speedMps: Double): CameraAhead? {
        if (!settings.enabled || camera == null || speedMps < minSpeedMps) return null
        if (camera.camera.id in warned) return null
        if (camera.distanceM > max(minWarnDistanceM, speedMps * warnSeconds)) return null
        warned += camera.camera.id
        if (warned.size > MAX_REMEMBERED) warned.remove(warned.first())
        return camera
    }

    private companion object {
        const val MAX_REMEMBERED = 64
    }
}
