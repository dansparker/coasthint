package io.github.dansparker.coasthint.terrain

import io.github.dansparker.coasthint.speedlimit.Geo
import io.github.dansparker.coasthint.speedlimit.LatLon
import io.github.dansparker.coasthint.speedlimit.PathPoint

/** Average slope of the road ahead, from terrain heights along it. */
object RoadGrade {
    private const val STEP_M = 50.0

    /** On shorter stretches the error of the terrain model outweighs the slope. */
    private const val MIN_DISTANCE_M = 100.0

    /** Steeper results are more likely embankments and cuttings than the road itself. */
    private const val MAX_GRADE = 0.10

    /**
     * Slope (rise per metre, positive = uphill) of [path] from its start to [distanceM]: a line
     * fitted through the heights, so single bad values hardly matter. Null if the path is too
     * short, heights are missing or most of it runs over bridges and through tunnels, where the
     * terrain says nothing about the road.
     */
    fun average(path: List<PathPoint>, distanceM: Double, elevation: ElevationSource): Double? {
        if (path.size < 2 || distanceM < MIN_DISTANCE_M || path.last().distanceM < distanceM - STEP_M) return null
        val distances = ArrayList<Double>()
        val heights = ArrayList<Double>()
        var segment = 1
        val samples = (distanceM / STEP_M).toInt() + 1
        for (n in 0 until samples) {
            val d = (n * STEP_M).coerceAtMost(path.last().distanceM)
            while (segment < path.lastIndex && path[segment].distanceM < d) segment++
            if (!path[segment].way.onGround) continue
            distances += d
            heights += elevation.elevationM(pointAt(path[segment - 1], path[segment], d)) ?: return null
        }
        if (distances.size < 3 || distances.size < samples / 2.0) return null
        val meanD = distances.average()
        val meanH = heights.average()
        val covariance = distances.indices.sumOf { (distances[it] - meanD) * (heights[it] - meanH) }
        val variance = distances.sumOf { (it - meanD) * (it - meanD) }
        return (covariance / variance).coerceIn(-MAX_GRADE, MAX_GRADE)
    }

    private fun pointAt(a: PathPoint, b: PathPoint, distanceM: Double): LatLon {
        val length = b.distanceM - a.distanceM
        if (length <= 0) return a.position
        return Geo.interpolate(a.position, b.position, ((distanceM - a.distanceM) / length).coerceIn(0.0, 1.0))
    }
}
