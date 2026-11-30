package com.hmj.twotone.maps

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A point on the earth, in degrees. */
data class LatLng(val lat: Double, val lon: Double) {
    /** "52.37,4.89", the form the route services want. */
    val pair: String get() = "%.6f,%.6f".format(java.util.Locale.US, lat, lon)
}

/** A place to go to or start from. */
data class Place(val name: String, val detail: String, val at: LatLng, val kind: String = "")

object Geo {
    /** Metres between two points. */
    fun metres(a: LatLng, b: LatLng): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    /** "350 m", "1.2 km", "24 km". */
    fun distance(m: Double): String = when {
        m < 950 -> "${((m / 10).roundToInt() * 10).coerceAtLeast(10)} m"
        m < 10_000 -> "%.1f km".format(java.util.Locale.US, m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }

    /** "12 min", "1 h 05". */
    fun duration(seconds: Long): String {
        val min = ((seconds + 30) / 60).coerceAtLeast(1)
        return if (min < 60) "$min min" else "${min / 60} h %02d".format(min % 60)
    }

    /** Google-style encoded polyline; MOTIS says which precision it used (6 or 7). */
    fun decode(points: String, precision: Int): List<LatLng> {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = ArrayList<LatLng>()
        var i = 0; var lat = 0L; var lon = 0L
        while (i < points.length) {
            for (k in 0..1) {
                var shift = 0; var result = 0L
                while (true) {
                    val b = points[i++].code - 63
                    result = result or ((b and 0x1f).toLong() shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                val d = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
                if (k == 0) lat += d else lon += d
            }
            out += LatLng(lat / factor, lon / factor)
        }
        return out
    }

    /** The point on [line] nearest to [p]: its index and how far away it is. */
    fun nearest(line: List<LatLng>, p: LatLng, from: Int = 0): Pair<Int, Double> {
        var best = from.coerceIn(0, (line.size - 1).coerceAtLeast(0)); var bestD = Double.MAX_VALUE
        for (i in from until line.size) {
            val d = metres(line[i], p)
            if (d < bestD) { bestD = d; best = i }
        }
        return best to bestD
    }

    /** Fewer points, same shape (within [tolerance] metres). */
    fun simplify(line: List<LatLng>, tolerance: Double): List<LatLng> {
        if (line.size < 3) return line
        val keep = BooleanArray(line.size); keep[0] = true; keep[line.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>(); stack.add(0 to line.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var far = -1; var farD = 0.0
            for (i in a + 1 until b) {
                val d = offLine(line[i], line[a], line[b])
                if (d > farD) { farD = d; far = i }
            }
            if (far >= 0 && farD > tolerance) { keep[far] = true; stack.add(a to far); stack.add(far to b) }
        }
        return line.filterIndexed { i, _ -> keep[i] }
    }

    private fun offLine(p: LatLng, a: LatLng, b: LatLng): Double {
        // flat-earth is fine over a few kilometres
        val kx = 111_320.0 * cos(Math.toRadians(a.lat)); val ky = 110_540.0
        val ax = a.lon * kx; val ay = a.lat * ky; val bx = b.lon * kx; val by = b.lat * ky
        val px = p.lon * kx; val py = p.lat * ky
        val dx = bx - ax; val dy = by - ay
        val len = dx * dx + dy * dy
        val t = if (len == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len).coerceIn(0.0, 1.0)
        val cx = ax + t * dx; val cy = ay + t * dy
        return sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
    }

    /** Whether location is switched on in the phone's settings. */
    fun locationOn(ctx: Context): Boolean =
        LocationManagerCompat.isLocationEnabled(ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager)

    /** Which location sources the phone has switched on, in words: "gps on · network off". */
    fun sources(ctx: Context): String {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        fun on(p: String) = try { lm.isProviderEnabled(p) } catch (e: Exception) { false }
        val all = lm.allProviders
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")
            .filter { it in all }
            .joinToString(" · ") { "$it ${if (on(it)) "on" else "off"}" }
            .ifBlank { "no location sources" }
    }

    /** The newest position any app got (HERE WeGo included), however old; null if none. */
    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.allProviders
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
    }

    /** The first fix from any source, including fixes other apps ask for (the passive source). */
    @SuppressLint("MissingPermission")
    private suspend fun firstFix(lm: LocationManager): Location? = suspendCancellableCoroutine { cont ->
        val listener = object : android.location.LocationListener {
            override fun onLocationChanged(location: Location) {
                try { lm.removeUpdates(this) } catch (e: Exception) { }
                if (cont.isActive) cont.resume(location)
            }
            @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        cont.invokeOnCancellation { try { lm.removeUpdates(listener) } catch (e: Exception) { } }
        var asked = 0
        lm.allProviders.forEach { p ->
            try { lm.requestLocationUpdates(p, 1000L, 0f, listener, android.os.Looper.getMainLooper()); asked++ } catch (e: Exception) { }
        }
        if (asked == 0 && cont.isActive) cont.resume(null)
    }

    /**
     * The phone's position: a fix from the last two minutes if there is one, otherwise
     * whichever answers first: nearby Wi-Fi and masts (a second or two), or GPS (a cold
     * start can take minutes indoors). Falls back to the last known position.
     */
    suspend fun here(ctx: Context, waitMs: Long = 120_000L): LatLng? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val last = lastKnown(ctx)
        if (last != null && System.currentTimeMillis() - last.time < 120_000L) return LatLng(last.latitude, last.longitude)
        val found = kotlinx.coroutines.coroutineScope {
            val result = kotlinx.coroutines.CompletableDeferred<LatLng?>()
            val net = launch(kotlinx.coroutines.Dispatchers.IO) { NetLocate.locate(ctx)?.let { result.complete(it.first) } }
            val gps = launch { firstFix(lm)?.let { result.complete(LatLng(it.latitude, it.longitude)) } }
            val r = withTimeoutOrNull(waitMs) { result.await() }
            net.cancel(); gps.cancel()
            r
        }
        return found ?: last?.let { LatLng(it.latitude, it.longitude) }
    }
}

/** Small web helper shared by the map services. */
object Net {
    const val AGENT = "TwoTone/1.9 (personal Mudita Kompakt launcher; github.com/rajatrrao1/TwoTone)"

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun get(url: String, timeout: Int = 20_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = timeout
        c.setRequestProperty("User-Agent", AGENT)
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            if (code !in 200..299) {
                val msg = c.errorStream?.bufferedReader()?.readText()?.take(200).orEmpty()
                throw IOException("The service answered $code. $msg".trim())
            }
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    fun post(url: String, form: String, timeout: Int = 30_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = timeout
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("User-Agent", AGENT)
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        try {
            c.outputStream.use { it.write(form.toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("The service answered ${c.responseCode}.")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    fun json(url: String): JSONObject = JSONObject(get(url))
    fun jsonArray(url: String): JSONArray = JSONArray(get(url))
}
