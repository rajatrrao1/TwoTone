package com.hmj.twotone.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Keeps track of what you listen to, month by month, on this phone only (nothing leaves it).
 * Every few seconds while music plays, the time goes to that song, its day and its hour; a
 * song counts as played once you've listened to 30 seconds of it, as Spotify counts.
 *
 * One small file a month: files/listening/2026-12.json
 * { "tracks": { "<id>": { "t": title, "a": artist, "al": album, "s": seconds, "p": plays } },
 *   "days": { "11": seconds }, "hours": [24 × seconds] }
 */
object Listening {
    private const val TICK_MS = 5_000L
    private const val PLAY_AFTER_S = 30

    private var started = false
    private var lastTick = 0L
    private var sessionId = -1L
    private var sessionSeconds = 0
    private var counted = false
    private var dirty = false
    private var lastSave = 0L
    private var month: YearMonth? = null
    private var data: JSONObject? = null
    private lateinit var appCtx: Context

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, TICK_MS)
        }
    }

    fun start(ctx: Context) {
        if (started) return
        started = true
        appCtx = ctx.applicationContext
        lastTick = System.currentTimeMillis()
        handler.postDelayed(ticker, TICK_MS)
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "listening").apply { mkdirs() }
    private fun file(ctx: Context, m: YearMonth) = File(dir(ctx), "$m.json")

    private fun tick() {
        val now = System.currentTimeMillis()
        val gap = ((now - lastTick) / 1000L).toInt().coerceIn(0, 10)   // never count a long sleep
        lastTick = now
        val t = Music.current
        if (!Music.isPlaying || t == null) {
            if (dirty && now - lastSave > 10_000L) save()
            return
        }
        if (t.id != sessionId) { sessionId = t.id; sessionSeconds = 0; counted = false }
        if (gap <= 0) return
        sessionSeconds += gap
        add(t, gap, countPlay = !counted && sessionSeconds >= PLAY_AFTER_S)
        if (sessionSeconds >= PLAY_AFTER_S) counted = true
        if (now - lastSave > 60_000L) save()
    }

    @Synchronized
    private fun add(t: Track, seconds: Int, countPlay: Boolean) {
        val nowDt = LocalDateTime.now()
        val m = YearMonth.from(nowDt)
        if (m != month) { if (dirty) save(); month = m; data = read(appCtx, m) }
        val d = data ?: return
        val tracks = d.optJSONObject("tracks") ?: JSONObject().also { d.put("tracks", it) }
        val e = tracks.optJSONObject(t.id.toString())
            ?: JSONObject().put("t", t.title).put("a", t.artist).put("al", t.album).put("s", 0).put("p", 0).also { tracks.put(t.id.toString(), it) }
        e.put("s", e.optInt("s") + seconds)
        if (countPlay) e.put("p", e.optInt("p") + 1)
        val days = d.optJSONObject("days") ?: JSONObject().also { d.put("days", it) }
        val day = nowDt.dayOfMonth.toString()
        days.put(day, days.optInt(day) + seconds)
        val hours = d.optJSONArray("hours") ?: JSONArray().also { a -> repeat(24) { a.put(0) }; d.put("hours", a) }
        hours.put(nowDt.hour, hours.optInt(nowDt.hour) + seconds)
        dirty = true
    }

    @Synchronized
    fun save() {
        val m = month ?: return
        val d = data ?: return
        try {
            val f = file(appCtx, m)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(d.toString())
            tmp.renameTo(f)
            dirty = false
            lastSave = System.currentTimeMillis()
        } catch (e: Exception) { }
    }

    private fun read(ctx: Context, m: YearMonth): JSONObject =
        try { JSONObject(file(ctx, m).readText()) } catch (e: Exception) { JSONObject() }

    // ---- reading it back -----------------------------------------------------------

    /** Months with any listening, newest first. */
    fun months(ctx: Context): List<YearMonth> {
        if (dirty) save()
        return dir(ctx).listFiles().orEmpty()
            .mapNotNull { f -> f.name.removeSuffix(".json").takeIf { f.name.endsWith(".json") }?.let { runCatching { YearMonth.parse(it) }.getOrNull() } }
            .sortedDescending()
    }

    class Item(val name: String, val detail: String, val seconds: Int, val plays: Int)

    class Summary(
        val title: String,
        val seconds: Int,
        val plays: Int,
        val songs: Int,
        val artists: List<Item>,
        val tracks: List<Item>,
        val albums: List<Item>,
        /** Seconds in the morning (6–12), afternoon (12–18), evening (18–24) and night (0–6). */
        val partsOfDay: List<Int>,
        val busiestDay: String?,
        val daysListened: Int,
        /** Artists heard for the first time in this period. */
        val newArtists: List<String>
    )

    private class Acc { var s = 0; var p = 0; var detail = "" }

    /** The summary for one month, a whole year (month = null, year given), or all time (both null). */
    fun summary(ctx: Context, month: YearMonth?, year: Int?): Summary {
        if (dirty) save()
        val all = months(ctx)
        val chosen = when {
            month != null -> listOf(month)
            year != null -> all.filter { it.year == year }
            else -> all
        }
        val earlier = all.filter { m -> chosen.isNotEmpty() && m < chosen.min() }
        val seenBefore = earlier.flatMap { m -> artistsIn(read(ctx, m)) }.toSet()

        val tracks = HashMap<String, Acc>(); val artists = HashMap<String, Acc>(); val albums = HashMap<String, Acc>()
        val hours = IntArray(24)
        val perDay = HashMap<LocalDate, Int>()
        var seconds = 0; var plays = 0
        for (m in chosen) {
            val d = read(ctx, m)
            d.optJSONObject("tracks")?.let { ts ->
                ts.keys().forEach { k ->
                    val e = ts.getJSONObject(k)
                    val s = e.optInt("s"); val p = e.optInt("p")
                    val title = e.optString("t"); val artist = e.optString("a"); val album = e.optString("al")
                    seconds += s; plays += p
                    tracks.getOrPut("$title\u0000$artist") { Acc().also { it.detail = artist } }.let { it.s += s; it.p += p }
                    artists.getOrPut(artist) { Acc() }.let { it.s += s; it.p += p }
                    albums.getOrPut("$album\u0000$artist") { Acc().also { it.detail = artist } }.let { it.s += s; it.p += p }
                }
            }
            d.optJSONArray("hours")?.let { h -> for (i in 0 until minOf(24, h.length())) hours[i] += h.optInt(i) }
            d.optJSONObject("days")?.let { ds -> ds.keys().forEach { k -> k.toIntOrNull()?.let { day -> runCatching { m.atDay(day) }.getOrNull()?.let { perDay[it] = (perDay[it] ?: 0) + ds.optInt(k) } } } }
        }
        fun top(map: HashMap<String, Acc>, n: Int = 10) = map.entries
            .sortedWith(compareByDescending<Map.Entry<String, Acc>> { it.value.p }.thenByDescending { it.value.s })
            .take(n).map { Item(it.key.substringBefore('\u0000'), it.value.detail, it.value.s, it.value.p) }
        val busiest = perDay.maxByOrNull { it.value }?.key
        val title = when {
            month != null -> month.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()).lowercase() + " ${month.year}"
            year != null -> "$year"
            else -> "all time"
        }
        return Summary(
            title = title, seconds = seconds, plays = plays, songs = tracks.size,
            artists = top(artists).let { list -> list.map { Item(it.name, "", it.seconds, it.plays) } },
            tracks = top(tracks), albums = top(albums),
            partsOfDay = listOf((6 until 12).sumOf { hours[it] }, (12 until 18).sumOf { hours[it] }, (18 until 24).sumOf { hours[it] }, (0 until 6).sumOf { hours[it] }),
            busiestDay = busiest?.let { it.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.getDefault())).lowercase() + " · " + duration(perDay[it] ?: 0) },
            daysListened = perDay.count { it.value > 0 },
            newArtists = if (earlier.isEmpty()) emptyList() else artists.keys.filter { it !in seenBefore }
                .sortedByDescending { artists[it]?.s ?: 0 }.take(10)
        )
    }

    private fun artistsIn(d: JSONObject): List<String> {
        val ts = d.optJSONObject("tracks") ?: return emptyList()
        return ts.keys().asSequence().map { ts.getJSONObject(it).optString("a") }.toList()
    }

    /** "38 h 12 min", "45 min". */
    fun duration(seconds: Int): String {
        val min = seconds / 60
        return if (min < 60) "$min min" else "${min / 60} h ${"%02d".format(min % 60)} min"
    }
}
