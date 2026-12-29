package io.github.dansparker.coasthint.location

import kotlin.math.roundToInt

/** Satellites the phone receives ([visible]) and those good enough for the position ([used]). */
data class Satellites(val used: Int, val visible: Int)

/**
 * Counts what arrives from each source, for the trip log. Tells bad reception (no satellites
 * used) apart from the system withholding positions (satellites used, but no fixes).
 */
class GpsStats {
    private var satellites: Satellites? = null
    private var chip = 0
    private var google = 0
    private var withoutSpeed = 0
    private var roughAccuracyM: Double? = null

    fun onSatellites(value: Satellites) {
        satellites = value
    }

    fun onFix(fix: PositionFix) {
        when {
            fix.speedMps == null -> {
                withoutSpeed++
                roughAccuracyM = fix.accuracyM
            }
            fix.source == FixSource.GPS -> chip++
            else -> google++
        }
    }

    /** Summary since the previous call; starts counting anew. */
    fun report(): String {
        val satelliteText = satellites?.let { "${it.used} of ${it.visible} used" } ?: "no data"
        val accuracyText = roughAccuracyM?.let { " (accuracy ${it.roundToInt()} m)" }.orEmpty()
        val text = "satellites $satelliteText, fixes from GPS chip $chip, from Google $google, " +
            "without speed $withoutSpeed$accuracyText"
        satellites = null
        chip = 0
        google = 0
        withoutSpeed = 0
        roughAccuracyM = null
        return text
    }
}
