package com.hmj.twotone.maps

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Finding places, and the places you keep: home, work, pins and recent destinations.
 * Addresses come from PDOK (the Dutch government's address search); shops, stops and
 * other places from Transitous, which uses OpenStreetMap.
 */
object Places {
    private const val PDOK = "https://api.pdok.nl/bzk/locatieserver/search/v3_1/free"
    const val TRANSITOUS = "https://api.transitous.org"

    var home by mutableStateOf<Place?>(null); private set
    var work by mutableStateOf<Place?>(null); private set
    var pins by mutableStateOf<List<Place>>(emptyList()); private set
    var recent by mutableStateOf<List<Place>>(emptyList()); private set
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twotone_maps", Context.MODE_PRIVATE)

    private fun line(p: Place) = listOf(p.name, p.detail, p.at.lat.toString(), p.at.lon.toString(), p.kind)
        .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }

    private fun parse(l: String): Place? {
        val f = l.split('\t'); if (f.size < 4) return null
        val lat = f[2].toDoubleOrNull() ?: return null; val lon = f[3].toDoubleOrNull() ?: return null
        return Place(f[0], f[1], LatLng(lat, lon), f.getOrElse(4) { "" })
    }

    private fun list(text: String?) = text.orEmpty().split('\n').mapNotNull { parse(it) }

    fun load(ctx: Context) {
        if (loaded) return
        val sp = prefs(ctx)
        home = sp.getString("home", null)?.let { parse(it) }
        work = sp.getString("work", null)?.let { parse(it) }
        pins = list(sp.getString("pins", null))
        recent = list(sp.getString("recent", null))
        loaded = true
    }

    fun setHome(ctx: Context, p: Place?) { home = p; prefs(ctx).edit().putString("home", p?.let { line(it) }).apply() }
    fun setWork(ctx: Context, p: Place?) { work = p; prefs(ctx).edit().putString("work", p?.let { line(it) }).apply() }

    fun isPinned(p: Place) = pins.any { Geo.metres(it.at, p.at) < 15 }
    fun togglePin(ctx: Context, p: Place) {
        pins = if (isPinned(p)) pins.filterNot { Geo.metres(it.at, p.at) < 15 } else pins + p
        prefs(ctx).edit().putString("pins", pins.joinToString("\n") { line(it) }).apply()
    }

    fun remember(ctx: Context, p: Place) {
        recent = (listOf(p) + recent.filterNot { Geo.metres(it.at, p.at) < 30 }).take(8)
        prefs(ctx).edit().putString("recent", recent.joinToString("\n") { line(it) }).apply()
    }

    fun forget(ctx: Context, p: Place) {
        recent = recent.filterNot { it == p }
        prefs(ctx).edit().putString("recent", recent.joinToString("\n") { line(it) }).apply()
    }

    /** Search both services; addresses first when the text has a number in it. */
    fun search(q: String, near: LatLng?): List<Place> {
        val addresses = runCatching { pdok(q) }.getOrDefault(emptyList())
        val places = runCatching { transitous(q, near) }.getOrDefault(emptyList())
        if (addresses.isEmpty() && places.isEmpty()) {
            // Both failing usually means no connection; let the caller say so.
            runCatching { pdok(q) }.exceptionOrNull()?.let { throw it }
        }
        val first = if (q.any { it.isDigit() }) addresses + places else places + addresses
        val out = mutableListOf<Place>()
        first.forEach { p -> if (out.none { it.name.equals(p.name, true) && Geo.metres(it.at, p.at) < 80 }) out += p }
        return if (near == null) out else out.sortedBy { if (Geo.metres(it.at, near) < 30_000) 0 else 1 }
    }

    private fun pdok(q: String): List<Place> {
        val o = Net.json("$PDOK?q=${Net.enc(q)}&rows=8&fl=weergavenaam,type,centroide_ll")
        val docs = o.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).mapNotNull { i ->
            val d = docs.getJSONObject(i)
            val pt = d.optString("centroide_ll").removePrefix("POINT(").removeSuffix(")").split(' ')
            val lon = pt.getOrNull(0)?.toDoubleOrNull(); val lat = pt.getOrNull(1)?.toDoubleOrNull()
            if (lat == null || lon == null) return@mapNotNull null
            val full = d.optString("weergavenaam")
            val kind = when (d.optString("type")) {
                "adres" -> "address"; "weg" -> "street"; "woonplaats" -> "town"; "postcode" -> "postcode"
                "gemeente" -> "municipality"; else -> d.optString("type")
            }
            // "Damrak 1, 1012LG Amsterdam" → name "Damrak 1", detail "1012LG Amsterdam"
            val name = full.substringBefore(", ").ifBlank { full }
            val rest = full.substringAfter(", ", "")
            Place(name, listOf(rest, kind).filter { it.isNotBlank() }.joinToString(" · "), LatLng(lat, lon), kind)
        }
    }

    private fun transitous(q: String, near: LatLng?): List<Place> {
        val bias = near?.let { "&place=${it.pair}" }.orEmpty()
        val arr = Net.jsonArray("$TRANSITOUS/api/v1/geocode?text=${Net.enc(q)}&language=nl$bias")
        return (0 until minOf(arr.length(), 10)).map { i -> matchToPlace(arr.getJSONObject(i)) }
    }

    private fun matchToPlace(m: org.json.JSONObject): Place {
        val kind = when (m.optString("type")) { "STOP" -> "stop"; "ADDRESS" -> "address"; else -> m.optString("category").replace('_', ' ').ifBlank { "place" } }
        val areas = m.optJSONArray("areas")
        val town = areas?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }
                .firstOrNull { it.optInt("adminLevel") in 7..10 }?.optString("name")
        }.orEmpty()
        val street = listOf(m.optString("street"), m.optString("houseNumber")).filter { it.isNotBlank() && it != "null" }.joinToString(" ")
        val name = m.optString("name")
        val detail = listOf(street.takeIf { it != name }.orEmpty(), town, kind).filter { it.isNotBlank() }.joinToString(" · ")
        return Place(name, detail, LatLng(m.optDouble("lat"), m.optDouble("lon")), kind)
    }

    /** A name for a point on the map (the nearest address or place). */
    fun nameOf(at: LatLng): Place {
        val p = runCatching {
            val arr = Net.jsonArray("$TRANSITOUS/api/v1/reverse-geocode?place=${at.pair}")
            if (arr.length() > 0) matchToPlace(arr.getJSONObject(0)) else null
        }.getOrNull()
        return if (p != null && Geo.metres(p.at, at) < 60) p.copy(at = at)
        else Place("dropped pin", "%.5f, %.5f".format(java.util.Locale.US, at.lat, at.lon), at, "pin")
    }
}
