package com.hmj.twotone.maps

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * A quick position from the Wi-Fi networks and phone masts around you, like HERE WeGo and
 * Google do. KompaktOS has no Google location service, so without this only the GPS is
 * left, and a GPS without help can take minutes indoors. The lookup goes to beaconDB,
 * a free, public-domain database of Wi-Fi and mast positions (no account, no tracking).
 */
object NetLocate {
    private const val URL_ = "https://api.beacondb.net/v1/geolocate"

    /** What the last attempt found, in words, for when no position comes back. */
    @Volatile var lastInfo: String = ""

    /** Returns a position and its accuracy in metres, or null. Call off the main thread. */
    @SuppressLint("MissingPermission")
    fun locate(ctx: Context): Pair<LatLng, Double>? {
        lastInfo = "checking wi-fi"
        val body = JSONObject()
        val wifi = JSONArray()
        try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION") runCatching { wm.startScan() }
            wm.scanResults.orEmpty()
                // "_nomap" networks have asked not to be used for location
                .filter { !it.SSID.orEmpty().endsWith("_nomap") }
                .sortedByDescending { it.level }.take(20)
                .forEach { r -> wifi.put(JSONObject().put("macAddress", r.BSSID).put("signalStrength", r.level)) }
        } catch (e: Exception) { }
        val cells = JSONArray()
        try {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            tm.allCellInfo.orEmpty().filter { it.isRegistered }.forEach { c ->
                when (c) {
                    is CellInfoLte -> c.cellIdentity.let { id ->
                        @Suppress("DEPRECATION")
                        if (id.ci != Int.MAX_VALUE) cells.put(JSONObject().put("radioType", "lte")
                            .put("mobileCountryCode", id.mcc).put("mobileNetworkCode", id.mnc)
                            .put("locationAreaCode", id.tac).put("cellId", id.ci).put("signalStrength", c.cellSignalStrength.dbm))
                    }
                    is CellInfoWcdma -> c.cellIdentity.let { id ->
                        @Suppress("DEPRECATION")
                        if (id.cid != Int.MAX_VALUE) cells.put(JSONObject().put("radioType", "wcdma")
                            .put("mobileCountryCode", id.mcc).put("mobileNetworkCode", id.mnc)
                            .put("locationAreaCode", id.lac).put("cellId", id.cid).put("signalStrength", c.cellSignalStrength.dbm))
                    }
                    is CellInfoGsm -> c.cellIdentity.let { id ->
                        @Suppress("DEPRECATION")
                        if (id.cid != Int.MAX_VALUE) cells.put(JSONObject().put("radioType", "gsm")
                            .put("mobileCountryCode", id.mcc).put("mobileNetworkCode", id.mnc)
                            .put("locationAreaCode", id.lac).put("cellId", id.cid).put("signalStrength", c.cellSignalStrength.dbm))
                    }
                    else -> Unit
                }
            }
        } catch (e: Exception) { }
        val seen = "wi-fi ${wifi.length()}, masts ${cells.length()}"
        if (wifi.length() == 0 && cells.length() == 0) { lastInfo = "$seen (is wi-fi on?)"; return null }
        body.put("wifiAccessPoints", wifi).put("cellTowers", cells)
        // A guess from the internet address only says which city; better none than a wrong dot.
        body.put("considerIp", false).put("fallbacks", JSONObject().put("ipf", false).put("lacf", true))

        val c = URL(URL_).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("User-Agent", Net.AGENT)
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) { lastInfo = "$seen, lookup answered ${c.responseCode}"; return null }
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val loc = o.optJSONObject("location") ?: return null
            val acc = o.optDouble("accuracy", 9999.0)
            lastInfo = "$seen, found within ${acc.toInt()} m"
            if (acc > 3000) null else LatLng(loc.getDouble("lat"), loc.getDouble("lng")) to acc
        } catch (e: Exception) { lastInfo = "$seen, lookup failed (${e.javaClass.simpleName})"; null } finally { c.disconnect() }
    }
}
