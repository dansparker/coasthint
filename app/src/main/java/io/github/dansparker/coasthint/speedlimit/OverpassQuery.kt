package io.github.dansparker.coasthint.speedlimit

import io.github.dansparker.coasthint.roaddb.RoadDbFormat
import org.json.JSONObject
import java.util.Locale

/** Builds Overpass queries for the road corridor ahead and parses the JSON answer. */
object OverpassQuery {
    /**
     * All drivable roads, not only those with `maxspeed`: roads without a limit are needed
     * to follow the road ahead across gaps. Same selection as the offline database.
     */
    private val HIGHWAY_FILTER = RoadDbFormat.DRIVABLE_HIGHWAYS.sorted().joinToString("|", "^(", ")$")

    /** Further ahead, where the exact course is unknown: a wide corridor, but only main roads. */
    private const val MAIN_ROADS_FILTER = "^(motorway|trunk|primary|secondary|tertiary)(_link)?$"
    private const val FAR_RADIUS_M = 700

    /** Points 2 to 5 km ahead, to be queried with [FAR_RADIUS_M]. */
    fun farCorridor(position: LatLon, bearingDeg: Double?): List<LatLon> {
        if (bearingDeg == null) return emptyList()
        return (2_000..5_000 step 600).map { Geo.destination(position, bearingDeg, it.toDouble()) }
    }

    /** Points along the expected path: a little behind, then straight ahead in travel direction. */
    fun corridor(
        position: LatLon,
        bearingDeg: Double?,
        behindM: Double = 100.0,
        aheadM: Double = 1_500.0,
        stepM: Double = 300.0,
    ): List<LatLon> {
        if (bearingDeg == null) return listOf(position)
        val distances = generateSequence(-behindM) { it + stepM }.takeWhile { it < aheadM } + aheadM
        return distances.map { d ->
            if (d < 0) Geo.destination(position, bearingDeg + 180, -d) else Geo.destination(position, bearingDeg, d)
        }.toList()
    }

    fun build(corridor: List<LatLon>, radiusM: Int, farCorridor: List<LatLon> = emptyList()): String {
        fun points(line: List<LatLon>) = line.joinToString(",") { String.format(Locale.ROOT, "%.6f,%.6f", it.lat, it.lon) }
        val points = points(corridor)
        val far = if (farCorridor.isEmpty()) "" else {
            val around = "around:$FAR_RADIUS_M,${points(farCorridor)}"
            "way($around)[highway~\"$MAIN_ROADS_FILTER\"];node($around)[highway=speed_camera];"
        }
        // Roads with their nodes, plus fixed speed cameras in the same corridor.
        return "[out:json][timeout:25];" +
            "(way(around:$radiusM,$points)[highway~\"$HIGHWAY_FILTER\"];" +
            "node(around:$radiusM,$points)[highway=speed_camera];$far);" +
            "(._;>;);out body qt;"
    }

    fun parse(json: String): RoadNetwork {
        val elements = JSONObject(json).getJSONArray("elements")
        val nodes = HashMap<Long, LatLon>()
        val ways = ArrayList<RoadWay>()
        val cameras = ArrayList<SpeedCamera>()
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val tagObject = e.optJSONObject("tags")
            val tags = tagObject?.keys()?.asSequence()?.associateWith { tagObject.getString(it) }.orEmpty()
            when (e.getString("type")) {
                "node" -> {
                    val position = LatLon(e.getDouble("lat"), e.getDouble("lon"))
                    nodes[e.getLong("id")] = position
                    if (tags["highway"] == "speed_camera") cameras += SpeedCamera.fromTags(e.getLong("id"), position, tags)
                }
                "way" -> {
                    val nodeArray = e.getJSONArray("nodes")
                    val nodeIds = List(nodeArray.length()) { nodeArray.getLong(it) }
                    ways += RoadWay.fromTags(e.getLong("id"), nodeIds, tags)
                }
            }
        }
        return RoadNetwork(ways, nodes, cameras)
    }
}
