package io.github.dansparker.coasthint.location

/** Where a fix came from. */
enum class FixSource {
    /** Straight from the phone's GPS chip. */
    GPS,

    /** Google's location service: may be GPS, but also a rough Wi-Fi or cell position. */
    FUSED,
}

/** One position; [elapsedMillis] is on the [android.os.SystemClock.elapsedRealtime] clock. */
data class PositionFix(
    val elapsedMillis: Long,
    val lat: Double,
    val lon: Double,
    val speedMps: Double?,
    val bearingDeg: Double?,
    val accuracyM: Double?,
    val source: FixSource = FixSource.FUSED,
    val altitudeM: Double? = null,
)
