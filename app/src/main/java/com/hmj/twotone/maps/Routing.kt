package com.hmj.twotone.maps

import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/** The ways to travel. [motis] is the name Transitous uses. */
enum class TravelMode(val label: String, val motis: String) {
    BIKE("bike", "BIKE"),
    WALK("walk", "WALK"),
    CAR("car", "CAR"),
    TRANSIT("ov", "TRANSIT");
}

/** One instruction: "turn left onto Singel", where it happens and how far it runs. */
data class Step(
    val text: String,
    val metres: Double,
    val at: LatLng,
    /** Index of [at] in the route's whole line. */
    val index: Int,
    /** "L", "R" or "" — sets how the phone buzzes before the turn. */
    val side: String = ""
)

/** A cycle or walking junction (knooppunt) the route passes. */
data class Junction(val ref: String, val at: LatLng, val index: Int, val along: Double)

data class RouteLeg(
    val mode: String,            // WALK, BIKE, CAR, BUS, TRAM, RAIL, …
    val from: String,
    val to: String,
    val start: OffsetDateTime?,
    val end: OffsetDateTime?,
    val delayMinutes: Long,
    val line: String,            // "IC 3045", "22"
    val headsign: String,
    val track: String,
    val stops: Int,
    val metres: Double,
    val seconds: Long,
    val cancelled: Boolean
) {
    val isStreet: Boolean get() = mode in setOf("WALK", "BIKE", "CAR")
    /** "bus", "train", "walk", … */
    val word: String get() = when (mode) {
        "WALK" -> "walk"; "BIKE" -> "bike"; "CAR" -> "drive"; "BUS", "COACH" -> "bus"; "TRAM" -> "tram"
        "SUBWAY", "METRO" -> "metro"; "FERRY" -> "ferry"
        "RAIL", "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_FAST_RAIL", "REGIONAL_RAIL", "SUBURBAN" -> "train"
        else -> mode.lowercase().replace('_', ' ')
    }
}

data class Route(
    val mode: TravelMode,
    val legs: List<RouteLeg>,
    val seconds: Long,
    val start: OffsetDateTime?,
    val end: OffsetDateTime?,
    val transfers: Int,
    /** The whole way, every leg joined. */
    val line: List<LatLng>,
    val steps: List<Step>,
    val to: LatLng
) {
    val metres: Double get() = legs.sumOf { it.metres }
    /** Distance along the line up to each point. */
    val along: DoubleArray by lazy {
        val a = DoubleArray(line.size)
        for (i in 1 until line.size) a[i] = a[i - 1] + Geo.metres(line[i - 1], line[i])
        a
    }
    val length: Double get() = along.lastOrNull() ?: 0.0
}

object Routing {

    /** Routes from [from] to [to]. Bike, walk and car give one; ov gives several departures. */
    fun plan(from: LatLng, to: LatLng, mode: TravelMode, time: Instant? = null, arriveBy: Boolean = false): List<Route> {
        val base = "${Places.TRANSITOUS}/api/v5/plan?fromPlace=${from.pair}&toPlace=${to.pair}&detailedTransfers=true&language=en"
        val o: JSONObject = if (mode == TravelMode.TRANSIT) {
            val t = time?.let { "&time=${Net.enc(it.toString())}&arriveBy=$arriveBy" }.orEmpty()
            Net.json("$base&transitModes=TRANSIT&directModes=WALK&numItineraries=6&maxPreTransitTime=1500&maxPostTransitTime=1500$t")
        } else {
            val direct = "$base&directModes=${mode.motis}&maxDirectTime=21600"
            // An empty transitModes asks for no transit at all (quicker); fall back if refused.
            try { Net.json("$direct&transitModes=") } catch (e: IOException) { Net.json(direct) }
        }
        val list = if (mode == TravelMode.TRANSIT) o.optJSONArray("itineraries") else o.optJSONArray("direct")
        val routes = (0 until (list?.length() ?: 0)).map { itinerary(list!!.getJSONObject(it), mode, to) }
        val wanted = if (mode == TravelMode.TRANSIT) routes.filter { r -> r.legs.any { !it.isStreet } } else routes.take(1)
        if (wanted.isEmpty()) throw IOException(
            if (mode == TravelMode.TRANSIT) "No public transport found for this trip." else "No ${mode.label} route found."
        )
        return wanted
    }

    private fun time(s: String?): OffsetDateTime? =
        s?.takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }

    private fun itinerary(o: JSONObject, mode: TravelMode, to: LatLng): Route {
        val legsJ = o.optJSONArray("legs")
        val legs = mutableListOf<RouteLeg>()
        val line = mutableListOf<LatLng>()
        val steps = mutableListOf<Step>()
        for (i in 0 until (legsJ?.length() ?: 0)) {
            val l = legsJ!!.getJSONObject(i)
            val m = l.optString("mode")
            val from = l.optJSONObject("from"); val dest = l.optJSONObject("to")
            val start = time(l.optString("startTime")); val end = time(l.optString("endTime"))
            val planned = time(l.optString("scheduledStartTime"))
            val delay = if (start != null && planned != null) Duration.between(planned, start).toMinutes() else 0
            val geo = l.optJSONObject("legGeometry")
            val pts = geo?.let { Geo.decode(it.optString("points"), it.optInt("precision", 6)) }.orEmpty()
            val offset = line.size
            line += pts
            val name = l.optString("displayName").takeIf { it.isNotBlank() && it != "null" }
                ?: l.optString("routeShortName").takeIf { it != "null" }.orEmpty()
            val leg = RouteLeg(
                mode = m,
                from = from?.optString("name").orEmpty().let { if (it == "START") "start" else it },
                to = dest?.optString("name").orEmpty().let { if (it == "END") "destination" else it },
                start = start, end = end, delayMinutes = delay,
                line = name,
                headsign = l.optString("headsign").takeIf { it != "null" }.orEmpty(),
                track = from?.optString("track")?.takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
                stops = l.optJSONArray("intermediateStops")?.length() ?: 0,
                metres = l.optDouble("distance", Double.NaN).takeIf { !it.isNaN() } ?: pathLength(pts),
                seconds = l.optLong("duration"),
                cancelled = l.optBoolean("cancelled", false)
            )
            legs += leg
            if (leg.isStreet) {
                steps += streetSteps(l, pts, offset, leg)
            } else {
                val at = pts.firstOrNull() ?: LatLng(from?.optDouble("lat") ?: 0.0, from?.optDouble("lon") ?: 0.0)
                val clock = leg.start?.let { " · " + clock(it) }.orEmpty()
                val track = if (leg.track.isNotBlank()) " · track ${leg.track}" else ""
                val towards = if (leg.headsign.isNotBlank()) " to ${leg.headsign}" else ""
                steps += Step("take ${leg.word} ${leg.line}$towards$clock$track".replace("  ", " "), leg.metres, at, offset)
                val off = pts.lastOrNull() ?: at
                steps += Step("get off at ${leg.to}", 0.0, off, offset + (pts.size - 1).coerceAtLeast(0))
            }
        }
        if (line.isNotEmpty()) steps += Step("arrive", 0.0, line.last(), line.size - 1)
        return Route(
            mode = mode, legs = legs,
            seconds = o.optLong("duration"),
            start = time(o.optString("startTime")), end = time(o.optString("endTime")),
            transfers = o.optInt("transfers"),
            line = line, steps = steps, to = to
        )
    }

    fun clock(t: OffsetDateTime): String =
        t.atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

    private fun pathLength(p: List<LatLng>): Double = (1 until p.size).sumOf { Geo.metres(p[it - 1], p[it]) }

    private fun streetSteps(l: JSONObject, pts: List<LatLng>, offset: Int, leg: RouteLeg): List<Step> {
        val arr = l.optJSONArray("steps") ?: return listOf(Step("${leg.word} to ${leg.to}", leg.metres, pts.firstOrNull() ?: LatLng(0.0, 0.0), offset))
        data class Raw(val dir: String, val street: String, var metres: Double, val at: LatLng)
        val raw = mutableListOf<Raw>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val dir = s.optString("relativeDirection")
            val street = s.optString("streetName").takeIf { it != "null" }.orEmpty().trim()
            val metres = s.optDouble("distance", 0.0)
            val poly = s.optJSONObject("polyline")
            val at = poly?.let { Geo.decode(it.optString("points"), it.optInt("precision", 6)).firstOrNull() } ?: pts.firstOrNull() ?: continue
            val prev = raw.lastOrNull()
            // A "continue" on the same (or an unnamed) street is not worth a separate line.
            if (prev != null && dir == "CONTINUE" && (street.isBlank() || street == prev.street)) { prev.metres += metres; continue }
            if (prev != null && street.isNotBlank() && street == prev.street && dir.startsWith("SLIGHTLY")) { prev.metres += metres; continue }
            raw += Raw(dir, street, metres, at)
        }
        var from = 0
        return raw.mapIndexed { n, r ->
            val (idx, _) = Geo.nearest(pts, r.at, from)
            from = idx
            val onto = if (r.street.isBlank()) "" else " onto ${r.street}"
            val on = if (r.street.isBlank()) "" else " on ${r.street}"
            val text = when (r.dir) {
                "DEPART" -> if (n == 0) "start$on" else "continue$on"
                "CONTINUE" -> "continue$onto"
                "SLIGHTLY_LEFT" -> "bear left$onto"
                "LEFT" -> "turn left$onto"
                "HARD_LEFT" -> "sharp left$onto"
                "SLIGHTLY_RIGHT" -> "bear right$onto"
                "RIGHT" -> "turn right$onto"
                "HARD_RIGHT" -> "sharp right$onto"
                "UTURN_LEFT", "UTURN_RIGHT" -> "turn around"
                "CIRCLE_CLOCKWISE", "CIRCLE_COUNTERCLOCKWISE" -> "at the roundabout, go$onto".let { if (onto.isEmpty()) "go round the roundabout" else it }
                "STAIRS" -> "take the stairs"
                "ELEVATOR" -> "take the lift"
                else -> "continue$onto"
            }
            val side = when {
                r.dir.contains("LEFT") -> "L"
                r.dir.contains("RIGHT") -> "R"
                else -> ""
            }
            Step(text, r.metres, r.at, offset + idx, side)
        }
    }

    /**
     * The knooppunten (numbered cycle junctions, or walking junctions) along a route,
     * in the order you reach them, from OpenStreetMap via Overpass.
     */
    fun junctions(route: Route): List<Junction> {
        if (route.line.size < 2) return emptyList()
        val key = if (route.mode == TravelMode.WALK) "rwn_ref" else "rcn_ref"
        var tol = 8.0
        var simple = Geo.simplify(route.line, tol)
        while (simple.size > 450 && tol < 200) { tol *= 2; simple = Geo.simplify(route.line, tol) }
        val coords = simple.joinToString(",") { "%.5f,%.5f".format(java.util.Locale.US, it.lat, it.lon) }
        val query = "[out:json][timeout:25];node(around:25,$coords)[\"$key\"];out;"
        val o = JSONObject(Net.post("https://overpass-api.de/api/interpreter", "data=" + Net.enc(query), 40_000))
        val els = o.optJSONArray("elements") ?: return emptyList()
        val found = (0 until els.length()).mapNotNull { i ->
            val e = els.getJSONObject(i)
            val ref = e.optJSONObject("tags")?.optString(key).orEmpty()
            if (ref.isBlank()) return@mapNotNull null
            val at = LatLng(e.optDouble("lat"), e.optDouble("lon"))
            val (idx, d) = Geo.nearest(route.line, at)
            if (d > 35) null else Junction(ref, at, idx, route.along[idx])
        }.sortedBy { it.along }
        val out = mutableListOf<Junction>()
        found.forEach { j -> if (out.lastOrNull()?.ref != j.ref) out += j }
        return out
    }
}
