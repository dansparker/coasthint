package io.github.dansparker.coasthint.speedlimit

import io.github.dansparker.coasthint.core.UpcomingEvent
import io.github.dansparker.coasthint.location.PositionFix
import kotlinx.coroutines.flow.StateFlow

data class SpeedLimitInfo(
    /** Road we are matched to, or null if no road fits. */
    val road: RoadWay? = null,
    /** Limit on the current road in travel direction; null if unknown. */
    val current: Maxspeed? = null,
    /** First place ahead where the limit drops below the own speed. */
    val ahead: UpcomingEvent.SpeedLimit? = null,
    /** Nearest fixed speed camera on the road ahead. */
    val camera: CameraAhead? = null,
    /** The road ahead, starting at the own position. */
    val path: List<PathPoint> = emptyList(),
)

sealed interface SpeedLimitStatus {
    data object Idle : SpeedLimitStatus
    data object Loading : SpeedLimitStatus
    data class Ready(val wayCount: Int, val source: RoadDataSource) : SpeedLimitStatus
    data class Failed(val reason: String, val retryInMillis: Long) : SpeedLimitStatus
}

/** Source of speed limits around the own position. */
interface SpeedLimitProvider {
    val status: StateFlow<SpeedLimitStatus>

    /** Called for every GPS fix. Must return quickly; loading happens in the background. */
    fun lookup(fix: PositionFix, speedKmh: Double): SpeedLimitInfo
}
