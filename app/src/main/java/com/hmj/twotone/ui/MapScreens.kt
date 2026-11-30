package com.hmj.twotone.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hmj.twotone.maps.Geo
import com.hmj.twotone.maps.Guide
import com.hmj.twotone.maps.Junction
import com.hmj.twotone.maps.LatLng
import com.hmj.twotone.maps.MapFiles
import com.hmj.twotone.maps.Place
import com.hmj.twotone.maps.Places
import com.hmj.twotone.maps.Route
import com.hmj.twotone.maps.RouteLeg
import com.hmj.twotone.maps.Routing
import com.hmj.twotone.maps.TravelMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/** What the map pages are working on, shared between them (like TripDraft for trains). */
object MapDraft {
    var place by mutableStateOf<Place?>(null)
    /** null = where the phone is */
    var from by mutableStateOf<Place?>(null)
    var mode by mutableStateOf(TravelMode.BIKE)
    var route by mutableStateOf<Route?>(null)
    var junctions by mutableStateOf<List<Junction>>(emptyList())
    /** Minutes from now to leave (ov). */
    var leaveIn by mutableIntStateOf(0)
    /** The map page centres here when opened. */
    var focus by mutableStateOf<LatLng?>(null)
}

private val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

private fun label(p: Place) = p.name.lowercase()

/** Plain words for what went wrong while searching or planning. */
private fun mapError(e: Throwable?): String = when (e) {
    null -> "Something went wrong."
    is java.net.UnknownHostException -> "The phone couldn't reach the internet."
    is java.net.SocketTimeoutException -> "The route service took too long to answer. Try again."
    is javax.net.ssl.SSLException -> "A secure connection couldn't be made. Check the phone's date and time."
    is java.io.IOException -> e.message ?: "The route service couldn't be reached."
    is org.json.JSONException -> "The route service sent something unexpected."
    else -> e.message ?: e.javaClass.simpleName
}

/** Opens [p] in whatever other maps app is installed (for spoken directions, say). */
fun openInOtherMaps(ctx: Context, p: Place) {
    val uri = Uri.parse("geo:${p.at.lat},${p.at.lon}?q=${p.at.lat},${p.at.lon}(${Uri.encode(p.name)})")
    // Two Tone answers geo: links too, so leave it out of the choice.
    val chooser = Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "open in")
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(ctx, com.hmj.twotone.MainActivity::class.java)))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(chooser) }
    catch (e: Exception) { android.widget.Toast.makeText(ctx, "No other maps app is installed.", android.widget.Toast.LENGTH_SHORT).show() }
}

// ---- maps home ------------------------------------------------------------------

@Composable
fun MapsScreen(
    onSearch: () -> Unit,
    onPlace: (Place) -> Unit,
    onMap: () -> Unit,
    onSetup: () -> Unit,
    onGuide: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Places.load(ctx) }
    // A download that finished while you were elsewhere is unpacked and moved here.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { MapFiles.progress(ctx) } } }
    val hasMap = remember { MapFiles.ready(ctx) }
    var lastError by remember { mutableStateOf(com.hmj.twotone.CrashLog.read(ctx)) }
    PageColumn {
        PageHeader("maps", onBack)
        val rows = buildList<@Composable () -> Unit> {
            if (Guide.active) add { ListRow("▶ back to directions", bold = true, size = 26f, onPress = onGuide) }
            add { ListRow("search", bold = true, size = 26f, onPress = onSearch) }
            add { ListRow("map", size = 26f, onPress = onMap) }
            Places.home?.let { h -> add { ListRow("⌂ home", trailing = "▸", size = 26f, onLongPress = { Places.setHome(ctx, null) }) { onPlace(h) } } }
            Places.work?.let { w -> add { ListRow("▣ work", trailing = "▸", size = 26f, onLongPress = { Places.setWork(ctx, null) }) { onPlace(w) } } }
            if (Places.pins.isNotEmpty()) {
                add { SectionBar("pins", "hold to remove") }
                Places.pins.forEach { p -> add { ListRow("★ " + label(p), trailing = "▸", onLongPress = { Places.togglePin(ctx, p) }) { onPlace(p) } } }
            }
            if (Places.recent.isNotEmpty()) {
                add { SectionBar("recent", "hold to forget") }
                Places.recent.forEach { p -> add { ListRow(label(p), trailing = "▸", onLongPress = { Places.forget(ctx, p) }) { onPlace(p) } } }
            }
            lastError?.let { err ->
                add { SectionBar("last error", "hold to clear") }
                add {
                    ListRow(err.lines().drop(1).firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: "error", trailing = "send ▸",
                        onLongPress = { com.hmj.twotone.CrashLog.clear(ctx); lastError = null }) {
                        try {
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, err), "send the error")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) { }
                    }
                }
            }
            add { SectionBar("offline map") }
            add { ListRow("map of the netherlands", trailing = bracket(if (hasMap) "on phone" else "get it"), onPress = onSetup) }
        }
        PagedList(rows, Modifier.weight(1f), resetKey = "${Places.pins.size} ${Places.recent.size} ${lastError != null}") { it() }
        // Transitous asks apps to link to the sources of its timetable data.
        Column(Modifier.press {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://transitous.org/sources/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
        }) { FooterLine("map © openstreetmap · routes transitous (tap: sources) · pdok") }
    }
}

// ---- search -------------------------------------------------------------------

/** Search for a place. [forFrom] adds "here" at the top, for choosing where a trip starts. */
@Composable
fun MapSearchScreen(forFrom: Boolean, onPick: (Place?) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val palette = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val q = query.trim()
    LaunchedEffect(Unit) { Places.load(ctx) }
    val near by produceState<LatLng?>(null) {
        value = withContext(Dispatchers.IO) { com.hmj.twotone.weather.WeatherApi.lastKnownLocation(ctx)?.let { LatLng(it.latitude, it.longitude) } }
    }
    val found by produceState<Result<List<Place>>?>(null, q) {
        if (q.length < 2) { value = null; return@produceState }
        delay(450)   // wait for typing to pause
        value = null
        value = withContext(Dispatchers.IO) { runCatching { Places.search(q, near) } }
    }
    PageColumn {
        PageHeader(if (forFrom) "from" else "search", onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("place: ", style = textStyle(18f, bold = true), maxLines = 1, softWrap = false)
            BasicTextField(
                value = query, onValueChange = { query = it.replace("\n", "") }, singleLine = true,
                textStyle = textStyle(18f), cursorBrush = SolidColor(palette.ink),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
        }
        SolidRule()
        val kept = (listOfNotNull(Places.home, Places.work) + Places.pins + Places.recent).distinct()
        val r = found
        when {
            q.length < 2 -> {
                val rows = buildList<@Composable () -> Unit> {
                    if (forFrom) add { ListRow("here", trailing = "where the phone is", bold = true) { onPick(null) } }
                    kept.forEach { p -> add { ListRow(label(p), trailing = p.detail.substringAfterLast(" · ", "")) { onPick(p) } } }
                }
                if (rows.isEmpty()) Hint("Type an address, a postcode, a station, a shop or a town.")
                else PagedList(rows, Modifier.weight(1f)) { it() }
            }
            r == null -> Hint("Searching.")
            r.isFailure -> Hint(mapError(r.exceptionOrNull()))
            r.getOrThrow().isEmpty() -> Hint("Nothing found.")
            else -> PagedList(r.getOrThrow(), Modifier.weight(1f), resetKey = q) { p ->
                val far = near?.let { " · " + Geo.distance(Geo.metres(it, p.at)) }.orEmpty()
                ListRow(label(p), trailing = p.detail.substringBefore(" · ").ifBlank { p.kind } .take(24) + far) { onPick(p) }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

// ---- one place ----------------------------------------------------------------

@Composable
fun MapPlaceScreen(onRoute: (TravelMode) -> Unit, onMap: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = MapDraft.place
    PageColumn {
        PageHeader("place", onBack)
        if (p == null) { Hint("Search for a place first."); return@PageColumn }
        val near by produceState<LatLng?>(null, p) {
            value = withContext(Dispatchers.IO) { com.hmj.twotone.weather.WeatherApi.lastKnownLocation(ctx)?.let { LatLng(it.latitude, it.longitude) } }
        }
        TextRow(label(p), bold = true, size = 24f)
        val far = near?.let { Geo.distance(Geo.metres(it, p.at)) + " away" }
        Hint(listOfNotNull(p.detail.ifBlank { null }, far).joinToString(" · "))
        val rows = buildList<@Composable () -> Unit> {
            add { SectionBar("directions") }
            add { ListRow("by bike", size = 26f) { onRoute(TravelMode.BIKE) } }
            add { ListRow("on foot", size = 26f) { onRoute(TravelMode.WALK) } }
            add { ListRow("by ov", size = 26f) { onRoute(TravelMode.TRANSIT) } }
            add { ListRow("by car", size = 26f) { onRoute(TravelMode.CAR) } }
            add { SectionBar("this place") }
            add { ListRow("show on map") { MapDraft.focus = p.at; MapDraft.route = null; onMap() } }
            add { ListRow(if (Places.isPinned(p)) "★ pinned" else "☆ pin it", trailing = "") { Places.togglePin(ctx, p) } }
            add {
                val isHome = Places.home?.let { Geo.metres(it.at, p.at) < 15 } == true
                ListRow(if (isHome) "⌂ home ✓" else "set as home", trailing = "") { Places.setHome(ctx, if (isHome) null else p) }
            }
            add {
                val isWork = Places.work?.let { Geo.metres(it.at, p.at) < 15 } == true
                ListRow(if (isWork) "▣ work ✓" else "set as work", trailing = "") { Places.setWork(ctx, if (isWork) null else p) }
            }
            add { ListRow("open in another maps app") { openInOtherMaps(ctx, p) } }
        }
        PagedList(rows, Modifier.weight(1f)) { it() }
    }
}

// ---- route --------------------------------------------------------------------

@Composable
private fun ModeTabs(mode: TravelMode, onMode: (TravelMode) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(38.dp)) {
        TravelMode.entries.forEach { m ->
            val on = m == mode
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) p.ink else p.paper).press { onMode(m) },
                contentAlignment = Alignment.Center
            ) { BasicText(m.label, style = textStyle(17f, bold = true, color = if (on) p.paper else p.ink, fixed = true)) }
        }
    }
}

private val LEAVE = listOf(0, 15, 30, 60, 120)
private fun leaveLabel(m: Int) = when (m) { 0 -> "now"; 60 -> "in 1 hour"; 120 -> "in 2 hours"; else -> "in $m min" }

/** Directions to the chosen place: bike, walk, car or ov. */
@Composable
fun MapRouteScreen(
    onPickFrom: () -> Unit,
    onTransitTrip: () -> Unit,
    onGuide: () -> Unit,
    onMap: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val gate = rememberPermissionGate(LOCATION)
    val dest = MapDraft.place
    var retry by remember { mutableIntStateOf(0) }
    PageColumn {
        PageHeader("to " + (dest?.let { label(it) } ?: "?"), onBack)
        if (dest == null) { Hint("Search for a place first."); return@PageColumn }
        ModeTabs(MapDraft.mode) { MapDraft.mode = it }
        if (MapDraft.from == null && !gate.granted) {
            AskPermission("Directions start where the phone is, so Two Tone needs your location. Or choose a starting place.", gate)
            ListRow("start somewhere else", onPress = onPickFrom)
            return@PageColumn
        }
        val mode = MapDraft.mode
        val result by produceState<Result<List<Route>>?>(null, dest, mode, MapDraft.from, MapDraft.leaveIn, retry) {
            value = null
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val from = MapDraft.from?.at ?: Geo.here(ctx) ?: throw java.io.IOException("The phone doesn't know where it is yet. Go outside or turn on location.")
                    val at = if (mode == TravelMode.TRANSIT && MapDraft.leaveIn > 0) Instant.now().plusSeconds(MapDraft.leaveIn * 60L) else null
                    Routing.plan(from, dest.at, mode, at)
                }
            }
            if (value?.isSuccess == true) Places.remember(ctx, dest)
        }
        val routes = result?.getOrNull()
        val direct = routes?.firstOrNull()?.takeIf { mode != TravelMode.TRANSIT }
        // Knooppunten, fetched once the route is in
        val junctions by produceState<List<Junction>>(emptyList(), direct) {
            value = emptyList()
            if (direct != null && (mode == TravelMode.BIKE || mode == TravelMode.WALK)) {
                value = withContext(Dispatchers.IO) { runCatching { Routing.junctions(direct) }.getOrDefault(emptyList()) }
            }
        }
        ListRow("from: " + (MapDraft.from?.let { label(it) } ?: "here"), trailing = "change", onLongPress = { MapDraft.from = null }, onPress = onPickFrom)
        if (mode == TravelMode.TRANSIT) {
            ListRow("leave: " + leaveLabel(MapDraft.leaveIn), trailing = "change") {
                MapDraft.leaveIn = LEAVE[(LEAVE.indexOf(MapDraft.leaveIn) + 1) % LEAVE.size]
            }
        }
        val r = result
        when {
            r == null -> { Hint("Planning."); Spacer(Modifier.weight(1f)) }
            r.isFailure -> {
                Hint(mapError(r.exceptionOrNull()))
                ListRow("try again", trailing = "") { retry++ }
                Spacer(Modifier.weight(1f))
            }
            direct != null -> {
                val rows = buildList<@Composable () -> Unit> {
                    val arrive = direct.end?.let { " · arrive " + Routing.clock(it) }.orEmpty()
                    add { TextRow(Geo.duration(direct.seconds) + " · " + Geo.distance(direct.metres) + arrive, bold = true, size = 20f) }
                    if (junctions.isNotEmpty()) add { JunctionLine(junctions) }
                    add {
                        ListRow("▶ start", bold = true, size = 26f, trailing = "") {
                            MapDraft.route = direct; MapDraft.junctions = junctions
                            Guide.start(ctx, direct, junctions); onGuide()
                        }
                    }
                    add { ListRow("show on map") { MapDraft.route = direct; MapDraft.junctions = junctions; MapDraft.focus = null; onMap() } }
                    add { SectionBar("directions", Geo.distance(direct.metres)) }
                    direct.steps.forEach { s ->
                        add { ListRow(s.text, trailing = if (s.metres >= 1) Geo.distance(s.metres) else "", size = 18f) { MapDraft.route = direct; MapDraft.junctions = junctions; MapDraft.focus = s.at; onMap() } }
                    }
                }
                PagedList(rows, Modifier.weight(1f), resetKey = "$mode${junctions.size}${direct.seconds}") { it() }
            }
            else -> {
                SectionBar("trips", "tap one")
                PagedList(r.getOrThrow(), Modifier.weight(1f), resetKey = "$mode${MapDraft.leaveIn}", rowSize = 31f) { t ->
                    TransitRow(t) { MapDraft.route = t; MapDraft.junctions = emptyList(); onTransitTrip() }
                }
            }
        }
        FooterLine(if (mode == TravelMode.TRANSIT) "live times via transitous · tap a step to see it" else "routes via transitous · knooppunten from openstreetmap")
    }
}

@Composable
private fun JunctionLine(js: List<Junction>) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(rowHeight()).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText("knooppunten ", style = textStyle(15f, bold = true), maxLines = 1, softWrap = false)
        js.take(9).forEachIndexed { i, j ->
            if (i > 0) BasicText("›", Modifier.padding(horizontal = 2.dp), style = textStyle(15f))
            Box(Modifier.border(2.dp, p.ink).padding(horizontal = 4.dp, vertical = 1.dp)) {
                BasicText(j.ref, style = textStyle(15f, bold = true, fixed = true), maxLines = 1, softWrap = false)
            }
        }
        if (js.size > 9) BasicText(" …", style = textStyle(15f))
    }
}

private fun legShort(l: RouteLeg): String = when {
    l.isStreet -> "${l.word} ${((l.seconds + 30) / 60).coerceAtLeast(1)}"
    else -> "${l.word} ${l.line}".trim()
}

/** One ov trip: times on top, the legs underneath. */
@Composable
private fun TransitRow(t: Route, onPress: () -> Unit) {
    val dep = t.start?.let { Routing.clock(it) } ?: "?"
    val arr = t.end?.let { Routing.clock(it) } ?: "?"
    val late = t.legs.firstOrNull { !it.isStreet }?.delayMinutes ?: 0
    val changes = if (t.transfers == 0) "direct" else if (t.transfers == 1) "1 change" else "${t.transfers} changes"
    val cancelled = t.legs.any { it.cancelled }
    Column(Modifier.fillMaxWidth().press(onPress = onPress).padding(horizontal = 18.dp, vertical = 8.dp)) {
        BasicText(
            (if (cancelled) "cancelled · " else "") + "$dep → $arr · ${Geo.duration(t.seconds)} · $changes" + (if (late > 0) " · +$late" else ""),
            style = textStyle(19f, bold = true), maxLines = 1
        )
        BasicText(t.legs.joinToString(" · ") { legShort(it) }, style = textStyle(15f), maxLines = 2)
    }
    SolidRule(thickness = 1.dp)
}

/** One ov trip, leg by leg. */
@Composable
fun MapTransitTripScreen(onGuide: () -> Unit, onMap: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val t = MapDraft.route
    PageColumn {
        PageHeader("trip", onBack)
        if (t == null) { Hint("Plan the trip again."); return@PageColumn }
        TextRow((t.start?.let { Routing.clock(it) } ?: "") + " → " + (t.end?.let { Routing.clock(it) } ?: "") + " · " + Geo.duration(t.seconds), bold = true, size = 20f)
        ListRow("▶ start", bold = true, size = 26f, trailing = "") { Guide.start(ctx, t, emptyList()); onGuide() }
        ListRow("show on map") { MapDraft.focus = null; onMap() }
        SolidRule()
        PagedList(t.legs, Modifier.weight(1f), rowSize = 45f) { l -> LegRow(l) }
    }
}

@Composable
private fun LegRow(l: RouteLeg) {
    val time = l.start?.let { Routing.clock(it) }.orEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        if (l.isStreet) {
            BasicText("$time  ${l.word} ${Geo.duration(l.seconds)} · ${Geo.distance(l.metres)}", style = textStyle(17f), maxLines = 1)
            BasicText("to ${l.to.lowercase()}", style = textStyle(15f), maxLines = 1)
        } else {
            val late = if (l.delayMinutes > 0) " +${l.delayMinutes}" else ""
            BasicText(
                (if (l.cancelled) "cancelled · " else "") + "$time$late  ${l.word} ${l.line}" + (if (l.headsign.isNotBlank()) " → ${l.headsign.lowercase()}" else ""),
                style = textStyle(18f, bold = true), maxLines = 1
            )
            val track = if (l.track.isNotBlank()) " · track ${l.track}" else ""
            BasicText("from ${l.from.lowercase()}$track", style = textStyle(15f), maxLines = 1)
            val end = l.end?.let { Routing.clock(it) }.orEmpty()
            val stops = if (l.stops > 0) " · ${l.stops} stops" else ""
            BasicText("off at ${l.to.lowercase()} $end$stops", style = textStyle(15f), maxLines = 1)
        }
    }
    SolidRule(thickness = 1.dp)
}

// ---- guidance -----------------------------------------------------------------

/** Following the route: one big instruction, which changes only when it needs to. */
@Composable
fun MapGuideScreen(onMap: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val gate = rememberPermissionGate(LOCATION)
    PageColumn {
        PageHeader("directions", onBack)
        if (!gate.granted) { AskPermission("Following a route needs your location.", gate); return@PageColumn }
        val r = Guide.route
        if (r == null) { Hint("No route is being followed. Pick a place and choose ▶ start."); return@PageColumn }
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val arrow = when {
                Guide.arrived -> "●"
                Guide.offRoute -> "?"
                Guide.next?.side == "L" -> "◀"
                Guide.next?.side == "R" -> "▶"
                else -> "▲"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).background(p.ink), contentAlignment = Alignment.Center) {
                    BasicText(arrow, style = textStyle(34f, bold = true, color = p.paper, fixed = true))
                }
                Spacer(Modifier.size(14.dp))
                BasicText(if (Guide.arrived || Guide.offRoute) "" else "in " + Geo.distance(Guide.toNext.toDouble()), style = textStyle(30f, bold = true))
            }
            Spacer(Modifier.height(14.dp))
            BasicText(Guide.headline(), style = textStyle(28f, bold = true), maxLines = 4)
            Spacer(Modifier.height(10.dp))
            Guide.after?.takeIf { !Guide.arrived && it.text != "arrive" }?.let {
                BasicText("then " + it.text, style = textStyle(18f), maxLines = 2)
            }
            Guide.nextJunction()?.let { (j, d) ->
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.border(3.dp, p.ink).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        BasicText(j.ref, style = textStyle(26f, bold = true, fixed = true))
                    }
                    BasicText("  next knooppunt · " + Geo.distance(d), style = textStyle(17f))
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(
                when {
                    Guide.noFix -> "waiting for GPS…"
                    Guide.rerouting -> "planning again…"
                    else -> Guide.subline()
                },
                style = textStyle(17f)
            )
        }
        SolidRule()
        if (Guide.offRoute) ListRow("plan again from here", bold = true, trailing = "") { Guide.reroute(ctx) }
        ListRow("show on map") { MapDraft.route = r; MapDraft.junctions = Guide.junctions; MapDraft.focus = null; onMap() }
        ListRow(if (Guide.arrived) "done" else "stop directions", trailing = "") { Guide.stop(ctx); onBack() }
        FooterLine("buzzes before turns: 2 = left · 3 = right · long = off route")
    }
}

// ---- the map ------------------------------------------------------------------

/** The phone's position while a page is open (GPS every couple of seconds). */
@SuppressLint("MissingPermission")
@Composable
fun rememberMyPosition(enabled: Boolean): LatLng? {
    val ctx = LocalContext.current
    var pos by remember { mutableStateOf<LatLng?>(com.hmj.twotone.weather.WeatherApi.lastKnownLocation(ctx)?.let { LatLng(it.latitude, it.longitude) }) }
    DisposableEffect(enabled) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) { pos = LatLng(location.latitude, location.longitude) }
            @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        if (enabled) {
            // Every source the phone has: GPS, network, fused. The first answer wins, better ones follow.
            lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }.forEach { prov ->
                try { lm.requestLocationUpdates(prov, 3000L, 4f, l, Looper.getMainLooper()) } catch (e: Exception) { }
            }
        }
        onDispose { try { lm.removeUpdates(l) } catch (e: Exception) { } }
    }
    return pos
}

private enum class MapIcon { PLUS, MINUS, LOCATE }

/** A square button floating on the map: white with a black edge, its icon drawn (not a font glyph) so it sits dead centre. */
@Composable
private fun MapButton(icon: MapIcon, onPress: () -> Unit) {
    Box(
        Modifier.size(58.dp).background(Color.White).border(3.dp, Color.Black).press(onPress = onPress),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(30.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val w = 4.dp.toPx(); val half = size.width * 0.4f
            when (icon) {
                MapIcon.PLUS -> {
                    drawLine(Color.Black, Offset(c.x - half, c.y), Offset(c.x + half, c.y), w)
                    drawLine(Color.Black, Offset(c.x, c.y - half), Offset(c.x, c.y + half), w)
                }
                MapIcon.MINUS -> drawLine(Color.Black, Offset(c.x - half, c.y), Offset(c.x + half, c.y), w)
                MapIcon.LOCATE -> {
                    val r = size.width * 0.3f
                    drawCircle(Color.Black, r, c, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.Black, 3.dp.toPx(), c)
                    val t = size.width * 0.5f
                    drawLine(Color.Black, Offset(c.x, c.y - t), Offset(c.x, c.y - r), 3.dp.toPx())
                    drawLine(Color.Black, Offset(c.x, c.y + r), Offset(c.x, c.y + t), 3.dp.toPx())
                    drawLine(Color.Black, Offset(c.x - t, c.y), Offset(c.x - r, c.y), 3.dp.toPx())
                    drawLine(Color.Black, Offset(c.x + r, c.y), Offset(c.x + t, c.y), 3.dp.toPx())
                }
            }
        }
    }
}

/** The map: the offline map when it's on the phone, otherwise a plain sketch of the route. */
@Composable
fun MapViewScreen(onPlace: (Place) -> Unit, onSetup: () -> Unit, onSearch: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val gate = rememberPermissionGate(LOCATION)
    val mine = rememberMyPosition(gate.granted)
    var located by remember { mutableStateOf<LatLng?>(null) }
    val me = (if (Guide.active) Guide.me else null) ?: mine ?: located
    val route = MapDraft.route
    val hasFile = remember { MapFiles.ready(ctx) }
    // Open the map once to check it, so a file that can't be read shows a message instead of crashing.
    val openError = remember { if (!hasFile) null else runCatching { MapFiles.openMap(ctx).close() }.exceptionOrNull() }
    val hasMap = hasFile && openError == null
    var tapped by remember { mutableStateOf<Place?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val handle = remember { MapHandle() }

    // "me": zoom in on where the phone is, asking the GPS if it doesn't know yet.
    var settingsNote by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    // How many satellites the GPS can see, so "finding you" shows it is working.
    var sats by remember { mutableStateOf(Pair(0, 0)) }
    DisposableEffect(gate.granted, finding) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val cb = object : android.location.GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: android.location.GnssStatus) {
                var used = 0
                for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                sats = used to status.satelliteCount
            }
        }
        if (gate.granted && finding) try { lm.registerGnssStatusCallback(cb, android.os.Handler(Looper.getMainLooper())) } catch (e: Exception) { }
        onDispose { try { lm.unregisterGnssStatusCallback(cb) } catch (e: Exception) { } }
    }
    // Place you straight away: the last position any app had (HERE WeGo too), then nearby
    // Wi-Fi, while the GPS warms up.
    LaunchedEffect(gate.granted) {
        if (gate.granted && me == null && Geo.locationOn(ctx)) {
            Geo.lastKnown(ctx)?.let { l ->
                if (located == null) {
                    located = LatLng(l.latitude, l.longitude)
                    val mins = (System.currentTimeMillis() - l.time) / 60_000
                    if (mins >= 2) note = "last known position, " + (if (mins < 120) "$mins min ago" else "${mins / 60} h ago") + " · tap ◎ to update"
                }
            }
            withContext(Dispatchers.IO) { com.hmj.twotone.maps.NetLocate.locate(ctx) }?.let { located = it.first; note = null }
        }
    }
    fun locate() {
        if (!gate.granted) { gate.request(); return }
        if (!Geo.locationOn(ctx)) { note = "location is off · tap to turn it on"; settingsNote = true; return }
        settingsNote = false
        val m = me
        if (m != null) { handle.focusOn(m); note = null; return }
        finding = true; note = "finding you"
        scope.launch {
            val h = Geo.here(ctx)
            finding = false
            if (h != null) { located = h; handle.focusOn(h); note = null }
            else note = "no fix · ${Geo.sources(ctx)} · satellites ${sats.first}/${sats.second} · ${com.hmj.twotone.maps.NetLocate.lastInfo}"
        }
    }

    PageColumn {
        PageHeader("map", onBack)
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            if (hasMap) {
                OfflineMap(
                    openMap = { MapFiles.openMap(ctx) },
                    focus = MapDraft.focus,
                    route = route?.line.orEmpty(),
                    target = route?.to ?: MapDraft.place?.at,
                    me = me,
                    junctions = MapDraft.junctions,
                    handle = handle,
                    onTap = { at ->
                        tapped = Place("…", "", at, "pin")
                        scope.launch { tapped = withContext(Dispatchers.IO) { Places.nameOf(at) } }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                // search, floating at the top
                Box(
                    Modifier.align(Alignment.TopCenter).padding(10.dp).fillMaxWidth().height(50.dp)
                        .background(Color.White).border(3.dp, Color.Black).press(onPress = onSearch).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) { BasicText("search:", style = textStyle(20f, bold = true, color = Color.Black, fixed = true)) }
                // zoom and "me", floating bottom right
                Column(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                    MapButton(MapIcon.PLUS) { handle.zoom(1) }
                    Spacer(Modifier.height(8.dp))
                    MapButton(MapIcon.MINUS) { handle.zoom(-1) }
                    Spacer(Modifier.height(16.dp))
                    MapButton(MapIcon.LOCATE) { locate() }
                }
                (if (finding) "finding you · ${Geo.sources(ctx)} · satellites ${sats.first}/${sats.second}" +
                    com.hmj.twotone.maps.NetLocate.lastInfo.let { if (it.isBlank()) "" else " · $it" } else note)?.let {
                    Box(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp, end = 80.dp).background(Color.Black)
                        .press {
                            if (settingsNote) try {
                                ctx.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) { }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)) {
                        BasicText(it, style = textStyle(15f, bold = true, color = Color.White, fixed = true))
                    }
                }
            } else if (route != null) {
                RouteSketch(route, MapDraft.junctions, me, Modifier.fillMaxSize().padding(12.dp))
            } else if (openError != null) {
                Column {
                    Hint("The map file couldn't be opened where it is (${MapFiles.whereLabel(ctx)}). Move it back inside Two Tone, or pick it again.")
                    ListRow("open map settings", bold = true, onPress = onSetup)
                }
            } else {
                Column {
                    Hint("The map of the Netherlands isn't on the phone yet. It's one download (Wi-Fi is best) and then works without a connection.")
                    ListRow("get the map", bold = true, onPress = onSetup)
                }
            }
        }
        val t = tapped
        if (t != null) {
            SolidRule()
            ListRow(label(t), trailing = "directions ▸", size = 20f, onLongPress = { tapped = null }) {
                if (t.name != "…") { MapDraft.place = t; onPlace(t) }
            }
        } else if (hasMap) {
            FooterLine("tap the map to see what's there")
        } else if (route != null) {
            FooterLine("a sketch of the route · get the offline map for streets")
        }
    }
}

/** Draws a route as a plain line (used before the offline map is downloaded). */
@Composable
private fun RouteSketch(route: Route, junctions: List<Junction>, me: LatLng?, modifier: Modifier) {
    val p = LocalPalette.current
    val ink = p.ink; val paper = p.paper
    Canvas(modifier) {
        val pts = route.line + listOfNotNull(me)
        if (pts.size < 2) return@Canvas
        val minLat = pts.minOf { it.lat }; val maxLat = pts.maxOf { it.lat }
        val minLon = pts.minOf { it.lon }; val maxLon = pts.maxOf { it.lon }
        val kx = Math.cos(Math.toRadians((minLat + maxLat) / 2))
        val w = ((maxLon - minLon) * kx).coerceAtLeast(1e-6); val h = (maxLat - minLat).coerceAtLeast(1e-6)
        val scale = minOf(size.width / w, size.height / h) * 0.9
        val ox = (size.width - w * scale) / 2; val oy = (size.height - h * scale) / 2
        fun xy(l: LatLng) = Offset((ox + (l.lon - minLon) * kx * scale).toFloat(), (oy + (maxLat - l.lat) * scale).toFloat())
        val path = Path()
        route.line.forEachIndexed { i, l -> val o = xy(l); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, ink, style = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, paper, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(ink, 14f, xy(route.line.first()))
        drawCircle(ink, 18f, xy(route.line.last())); drawCircle(paper, 8f, xy(route.line.last()))
        val text = android.graphics.Paint().apply { color = ink.toArgb(); textSize = 28f; isFakeBoldText = true; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        junctions.forEach { j ->
            val o = xy(j.at)
            drawCircle(paper, 22f, o); drawCircle(ink, 22f, o, style = Stroke(4f))
            drawContext.canvas.nativeCanvas.drawText(j.ref, o.x, o.y + 10f, text)
        }
        me?.let { val o = xy(it); drawCircle(paper, 16f, o); drawCircle(ink, 16f, o, style = Stroke(5f)); drawCircle(ink, 6f, o) }
    }
}

// ---- getting the map ------------------------------------------------------------

@Composable
fun MapSetupScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(MapFiles.ready(ctx)) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var where by remember { mutableStateOf(MapFiles.whereLabel(ctx)) }
    // Watch the download while this page is open.
    LaunchedEffect(Unit) {
        while (true) {
            val s = withContext(Dispatchers.IO) { MapFiles.progress(ctx) }
            if (s != null) status = if (s == "done") "The map is ready." else s
            if (!busy) { ready = MapFiles.ready(ctx); where = MapFiles.whereLabel(ctx) }
            delay(2000)
        }
    }
    fun refresh() { ready = MapFiles.ready(ctx); where = MapFiles.whereLabel(ctx) }
    fun work(start: String, job: () -> String) {
        if (busy) return
        busy = true; status = start
        scope.launch {
            status = withContext(Dispatchers.IO) { runCatching { job() }.getOrElse { it.message ?: "That didn't work." } }
            refresh(); busy = false
        }
    }
    // A .map is used where it is; a .zip is unpacked into Two Tone.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Checking the file.") {
            if (MapFiles.isMapFile(ctx, uri)) { MapFiles.useInPlace(ctx, uri); "Using the map where it is." }
            else { MapFiles.importFrom(ctx, uri); "The map is ready." }
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) work("Moving the map. This takes a few minutes.") { MapFiles.moveTo(ctx, tree); "Moved." }
    }
    var saveTo by remember { mutableStateOf(MapFiles.folderLabel(ctx)) }
    val saveFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { MapFiles.setDownloadFolder(ctx, tree); saveTo = MapFiles.folderLabel(ctx) }
    }
    PageColumn {
        PageHeader("offline map", onBack)
        Hint(if (ready) "The map of the Netherlands is on the phone (${MapFiles.sizeMb(ctx)} MB). It works without a connection." else
            "The map is one file of OpenStreetMap data for the whole country, drawn on the phone in black and white. Download it once, ideally on Wi-Fi.")
        status?.let { TextRow(it, bold = true, size = 16f) }
        val rows = buildList<@Composable () -> Unit> {
            if (ready) {
                add { SectionBar("where it is", where.take(28)) }
                add { ListRow("move to a folder…", trailing = "sd card, downloads") { folder.launch(null) } }
                if (MapFiles.placedUri(ctx) != null) add { ListRow("move back inside two tone", trailing = "") { work("Moving the map back.") { MapFiles.moveBack(ctx); "Moved back." } } }
            }
            add { SectionBar("get a map") }
            add {
                ListRow("save to: $saveTo", trailing = "change", onLongPress = { MapFiles.setDownloadFolder(ctx, null); saveTo = MapFiles.folderLabel(ctx) }) {
                    saveFolder.launch(null)
                }
            }
            add { ListRow(if (ready) "download again" else "download the map", bold = !ready, trailing = "about 400 MB") { MapFiles.startDownload(ctx, big = false); status = "starting" } }
            add { ListRow("more detailed map", trailing = "about 850 MB") { MapFiles.startDownload(ctx, big = true); status = "starting" } }
            add { ListRow("use a map file on the phone", trailing = ".map or .zip") { if (!busy) pick.launch(arrayOf("*/*")) } }
            add { ListRow("stop the download", trailing = "") { MapFiles.cancel(ctx); status = null } }
            if (ready) add { ListRow("delete the map", trailing = "", onLongPress = { MapFiles.delete(ctx); refresh(); status = "Deleted." }) { status = "Hold to delete." } }
        }
        PagedList(rows, Modifier.weight(1f), resetKey = "$ready$where$saveTo") { it() }
        FooterLine("maps: mapsforge.org · openandromaps.org · © openstreetmap")
    }
}
