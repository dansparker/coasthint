package io.github.dansparker.coasthint.core

data class SpeedWarningSettings(
    val enabled: Boolean = true,
    /** Warn above limit + tolerance. */
    val toleranceKmh: Double = 7.0,
)

/**
 * Decides when to warn about driving too fast. Pure Kotlin, no Android dependencies.
 *
 * Warns once the own speed has stayed above limit + tolerance for [confirmMillis] (GPS noise,
 * the moment of passing a sign), but not while the driver is clearly slowing down already.
 * One warning per episode: the next one needs the speed to drop [rearmKmh] below the warning
 * threshold first, or a different limit.
 */
class SpeedingMonitor(
    var settings: SpeedWarningSettings = SpeedWarningSettings(),
    private val confirmMillis: Long = 3_000,
    private val rearmKmh: Double = 3.0,
    private val slowingDownMps2: Double = -0.4,
) {
    private var overSinceMillis: Long? = null
    private var warnedLimitKmh: Int? = null
    private var lastLimitKmh: Int? = null

    /**
     * @param limitKmh current limit, or null if unknown/none (no warning then).
     * @return the limit to announce, or null if no warning is due.
     */
    fun update(timeMillis: Long, driving: DrivingState, limitKmh: Int?): Int? {
        val s = settings
        if (!s.enabled) {
            overSinceMillis = null
            warnedLimitKmh = null
            return null
        }
        if (limitKmh == null) {
            // Map matching can drop out for a moment; keep the episode, just stop counting.
            overSinceMillis = null
            return null
        }
        // A new limit gives the driver time to adapt: start counting again at the sign.
        if (limitKmh != lastLimitKmh) {
            lastLimitKmh = limitKmh
            overSinceMillis = null
        }
        val speedKmh = mpsToKmh(driving.speedMps)
        val threshold = limitKmh + s.toleranceKmh
        warnedLimitKmh?.let { warned ->
            if (warned != limitKmh || speedKmh <= threshold - rearmKmh) warnedLimitKmh = null
        }
        if (speedKmh <= threshold || driving.accelerationMps2 < slowingDownMps2) {
            overSinceMillis = null
            return null
        }
        val since = overSinceMillis ?: timeMillis.also { overSinceMillis = it }
        if (warnedLimitKmh == null && timeMillis - since >= confirmMillis) {
            warnedLimitKmh = limitKmh
            return limitKmh
        }
        return null
    }
}
