package com.hmj.twotone.maps

import android.net.Uri

/** Reads "geo:" links other apps use to show a place. */
object GeoLink {
    fun parse(uri: Uri): Place? {
        val ssp = uri.schemeSpecificPart.orEmpty()               // "52.37,4.89?q=52.37,4.89(Dam)"
        val q = ssp.substringAfter("?q=", "").let { Uri.decode(it) }
        // "lat,lon(label)" in the query wins; otherwise the coordinates before "?"
        Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*(?:\((.*)\))?""").find(q)?.let { m ->
            val lat = m.groupValues[1].toDouble(); val lon = m.groupValues[2].toDouble()
            if (lat != 0.0 || lon != 0.0) return Place(m.groupValues[3].ifBlank { "shared place" }, "from another app", LatLng(lat, lon), "pin")
        }
        val coords = ssp.substringBefore('?').split(',')
        val lat = coords.getOrNull(0)?.toDoubleOrNull(); val lon = coords.getOrNull(1)?.substringBefore(';')?.toDoubleOrNull()
        if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) return Place(q.ifBlank { "shared place" }, "from another app", LatLng(lat, lon), "pin")
        return null
    }
}
