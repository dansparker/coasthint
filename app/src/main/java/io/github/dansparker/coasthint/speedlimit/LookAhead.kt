package io.github.dansparker.coasthint.speedlimit

import io.github.dansparker.coasthint.core.UpcomingEvent

/** A point on the road ahead, reached over [way] in its [forward] direction. */
data class PathPoint(
    val position: LatLon,
    /** Distance along the road from the own (matched) position. */
    val distanceM: Double,
    /** OSM node id; null for the starting point. */
    val nodeId: Long?,
    val way: RoadWay,
    val forward: Boolean,
)

/** A speed camera on the road ahead. */
data class CameraAhead(val camera: SpeedCamera, val distanceM: Double)

/**
 * Follows the matched road in travel direction. At the end of a way it continues on the
 * straightest allowed successor, but stays on the main road at exits; it stops at dead ends, sharp turns or after [maxDistanceM].
 * On that path it finds the first place where the limit drops below the own speed, and the
 * speed cameras along it.
 */
class LookAhead(
    private val maxDistanceM: Double = 1_500.0,
    private val maxTurnDeg: Double = 100.0,
    /** How much straighter a slip road must be than staying on the main road. */
    private val linkPenaltyDeg: Double = 45.0,
    /** Cameras further than this from the path stand at another road. */
    private val cameraMaxOffsetM: Double = 30.0,
) {
    private data class Successor(val way: RoadWay, val forward: Boolean, val startIndex: Int)

    /**
     * The road ahead, starting at the matched position. Ends with the first point beyond
     * [maxDistanceM], so a way change right at the limit is still visible.
     */
    fun path(network: RoadNetwork, match: RoadMatch): List<PathPoint> {
        val points = mutableListOf(PathPoint(match.point, 0.0, null, match.way, match.forward))
        var way = match.way
        var forward = match.forward
        var nextIndex = if (forward) match.segmentIndex + 1 else match.segmentIndex
        var previous = match.point
        var distance = 0.0
        val visited = mutableSetOf(way.id)

        while (true) {
            val step = if (forward) 1 else -1
            var i = nextIndex
            while (i in way.nodeIds.indices) {
                val p = network.position(way.nodeIds[i])
                distance += Geo.distanceM(previous, p)
                points += PathPoint(p, distance, way.nodeIds[i], way, forward)
                if (distance > maxDistanceM) return points
                previous = p
                i += step
            }
            val endIndex = i - step
            val endNode = way.nodeIds[endIndex]
            val incoming = Geo.bearingDeg(network.position(way.nodeIds[endIndex - step]), previous)
            val next = successor(network, endNode, way, incoming) ?: return points
            if (!visited.add(next.way.id)) return points
            way = next.way
            forward = next.forward
            nextIndex = next.startIndex + if (forward) 1 else -1
        }
    }

    fun nextLowerLimit(network: RoadNetwork, match: RoadMatch, speedKmh: Double): UpcomingEvent.SpeedLimit? =
        lowerLimitOn(path(network, match), speedKmh)

    /** First way change on [path] to a limit below [speedKmh] and below the limit before. */
    fun lowerLimitOn(path: List<PathPoint>, speedKmh: Double): UpcomingEvent.SpeedLimit? {
        var limitBefore = path.first().way.maxspeed(path.first().forward)
        for (k in 1 until path.size) {
            val junction = path[k - 1]
            val entered = path[k]
            if (entered.way.id == junction.way.id) continue
            val newLimit = entered.way.maxspeed(entered.forward)
            if (newLimit is Maxspeed.Limit && newLimit.kmh < speedKmh && isLower(newLimit, limitBefore)) {
                return UpcomingEvent.SpeedLimit(
                    junction.distanceM, newLimit.kmh, entered.way.id, junction.position.lat, junction.position.lon,
                )
            }
            // A way without maxspeed keeps the previous limit.
            if (newLimit != null) limitBefore = newLimit
        }
        return null
    }

    /**
     * Speed cameras along [path], nearest first. A camera that is a node of the path counts
     * only if its `direction=forward/backward` (relative to that way) fits the travel direction;
     * other cameras count if they stand within [cameraMaxOffsetM] of the path.
     */
    fun camerasOn(path: List<PathPoint>, cameras: Collection<SpeedCamera>): List<CameraAhead> {
        if (cameras.isEmpty() || path.size < 2) return emptyList()
        return cameras.mapNotNull { camera ->
            val onPath = path.firstOrNull { it.nodeId == camera.id }
            if (onPath != null) {
                val fits = when (camera.direction) {
                    "forward" -> onPath.forward
                    "backward" -> !onPath.forward
                    else -> true
                }
                return@mapNotNull if (fits && onPath.distanceM in 0.0..maxDistanceM) CameraAhead(camera, onPath.distanceM) else null
            }
            nearestAlong(path, camera.position)?.let { CameraAhead(camera, it) }
        }.sortedBy { it.distanceM }
    }

    /** Distance along [path] to the point nearest [p], if [p] is ahead and close to the path. */
    private fun nearestAlong(path: List<PathPoint>, p: LatLon): Double? {
        var best: Double? = null
        var bestOffset = Double.MAX_VALUE
        for (k in 1 until path.size) {
            val a = path[k - 1]
            val b = path[k]
            val projection = Geo.projectOnSegment(p, a.position, b.position)
            if (projection.distanceM > cameraMaxOffsetM || projection.distanceM >= bestOffset) continue
            val along = a.distanceM + projection.fraction * (b.distanceM - a.distanceM)
            // Projected onto the very start: the camera is behind us.
            if (k == 1 && projection.fraction == 0.0) continue
            bestOffset = projection.distanceM
            best = along
        }
        return best?.takeIf { it <= maxDistanceM }
    }

    private fun isLower(limit: Maxspeed.Limit, before: Maxspeed?): Boolean =
        before !is Maxspeed.Limit || limit.kmh < before.kmh

    private fun successor(network: RoadNetwork, node: Long, current: RoadWay, incomingDeg: Double): Successor? {
        val from = network.position(node)
        return network.waysAt(node)
            .filter { it.way.id != current.id }
            .flatMap { (way, index) ->
                buildList {
                    if (index < way.nodeIds.lastIndex && way.allows(true)) add(Successor(way, true, index))
                    if (index > 0 && way.allows(false)) add(Successor(way, false, index))
                }
            }
            .map { s ->
                val nextNode = s.way.nodeIds[s.startIndex + if (s.forward) 1 else -1]
                s to Geo.angleDiffDeg(incomingDeg, Geo.bearingDeg(from, network.position(nextNode)))
            }
            .filter { (_, turn) -> turn <= maxTurnDeg }
            .minByOrNull { (s, turn) -> if (s.way.isLink && !current.isLink) turn + linkPenaltyDeg else turn }
            ?.first
    }
}
