package com.hmj.twotone.ui

import android.content.Context
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hmj.twotone.calendar.CalEvent
import com.hmj.twotone.music.Listening
import com.hmj.twotone.music.Music
import com.hmj.twotone.notes.Note
import com.hmj.twotone.weather.Forecast
import com.hmj.twotone.weather.describe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** What a home card can show. */
enum class HomeWidget(val id: String, val label: String) {
    CLOCK("clock", "clock"),
    WEATHER("weather", "weather"),
    NOTES("notes", "notes"),
    COFFEE("coffee", "coffee"),
    LISTENING("listening", "listening"),
    BATTERY("battery", "battery"),
    NONE("none", "nothing");

    companion object {
        fun of(id: String?, fallback: HomeWidget) = entries.firstOrNull { it.id == id } ?: fallback
        /** Choices for the small card on the left (it always shows something). */
        val small = listOf(CLOCK, WEATHER, NOTES, COFFEE, LISTENING, BATTERY)
        /** Choices for the wide card above the buttons. */
        val wide = listOf(NOTES, COFFEE, LISTENING, WEATHER, NONE)
    }
}

/** Where a card's tap goes. */
enum class HomeTarget { CLOCK, WEATHER, NOTES, COFFEE, LISTENING, BATTERY, CALENDAR, MUSIC }

private val CARD = RoundedCornerShape(14.dp)
private const val GAP = 8

/** A rounded, outlined card. */
@Composable
private fun Card(modifier: Modifier = Modifier, onPress: (() -> Unit)? = null, onLongPress: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    var m = modifier.clip(CARD).background(p.paper).border(2.dp, p.ink, CARD)
    if (onPress != null) m = m.press(onLongPress = onLongPress, onPress = onPress)
    Box(m) { content() }
}

/** Small capital labels, a little apart, like "MON 14 DEC". */
private fun caps(s: String) = s.uppercase()

/**
 * The "Cards" home: rounded cards. A small card you choose and today's calendar at the top,
 * then what's playing in Two Tone's music, an optional wide card, and your home list as
 * buttons at the bottom (swipe them sideways when there are more than fit).
 */
@Composable
fun CardsHome(
    rows: List<HomeRow>,
    small: HomeWidget,
    wide: HomeWidget,
    forecast: Forecast?,
    hasPlace: Boolean,
    events: List<CalEvent>?,
    notes: List<Note>,
    reloadNotes: suspend () -> Unit,
    onOpen: (HomeTarget) -> Unit,
    onNote: (String) -> Unit,
    homeNote: String? = null,
    onPinNote: (String?) -> Unit = {},
    onToggleTask: (Note, Int) -> Unit = { _, _ -> },
    /** Hold a card: choose what it shows ("small" or "wide"). */
    onChoose: (String) -> Unit = {},
    /** Hold a button: move, rename or remove it. */
    onEditButton: (String) -> Unit = {},
    /** Pull the page down: search. */
    onSearch: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    // Redraw on the minute only when a clock card shows the minutes; otherwise every five
    // minutes is plenty for the calendar (fewer E-ink refreshes, less battery).
    val step = if (small == HomeWidget.CLOCK) 60_000L else 300_000L
    LaunchedEffect(tick, com.hmj.twotone.Visible.on, step) {
        while (com.hmj.twotone.Visible.on) {
            now = LocalDateTime.now()
            delay(step - System.currentTimeMillis() % step + 50L)
        }
    }
    LaunchedEffect(tick, small, wide) {
        if (small == HomeWidget.NOTES || wide == HomeWidget.NOTES) withContext(Dispatchers.IO) { try { reloadNotes() } catch (e: Exception) { } }
    }
    val data = WidgetData(ctx, tick, now, forecast, hasPlace, notes, small, wide, homeNote, onPinNote, onToggleTask)

    PageColumn {
        Column(
            Modifier.fillMaxSize().pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = { if (dy > size.height * 0.15f) onSearch() },
                    onVerticalDrag = { _, d -> dy += d }
                )
            }.padding(GAP.dp + 2.dp),
            verticalArrangement = Arrangement.spacedBy(GAP.dp)
        ) {
            // ── top: small card + today ──
            Row(Modifier.fillMaxWidth().weight(0.38f), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                Card(Modifier.weight(0.3f).fillMaxHeight(), onPress = { onOpen(targetOf(small)) }, onLongPress = { onChoose("small") }) {
                    WidgetBody(small, data, compact = true, onNote = onNote, onHold = { onChoose("small") })
                }
                Card(Modifier.weight(0.7f).fillMaxHeight(), onPress = { onOpen(HomeTarget.CALENDAR) }) {
                    TodayCard(events, now)
                }
            }
            // ── music ──
            Card(Modifier.fillMaxWidth().height(74.dp)) { MusicCard { onOpen(HomeTarget.MUSIC) } }
            // ── wide card + buttons share what's left ──
            BoxWithConstraints(Modifier.fillMaxWidth().weight(0.62f)) {
                val tileH = 62.dp
                val minWide = if (wide == HomeWidget.NONE) 0.dp else 96.dp
                val avail = maxHeight - (if (minWide > 0.dp) minWide + GAP.dp else 0.dp)
                val fitRows = ((avail.value + GAP) / (tileH.value + GAP)).toInt().coerceAtLeast(1)
                val needRows = (rows.size + 2) / 3
                val showRows = minOf(fitRows, needRows).coerceAtLeast(1)
                val perPage = showRows * 3
                val pages = ((rows.size + perPage - 1) / perPage).coerceAtLeast(1)
                var page by remember(rows.size, perPage) { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
                    if (wide != HomeWidget.NONE) {
                        Card(Modifier.fillMaxWidth().weight(1f), onPress = { onOpen(targetOf(wide)) }, onLongPress = { onChoose("wide") }) {
                            WidgetBody(wide, data, compact = false, onNote = onNote, onHold = { onChoose("wide") })
                        }
                    } else Spacer(Modifier.weight(1f))
                    val shown = rows.drop(page * perPage).take(perPage)
                    Column(
                        Modifier.fillMaxWidth().pointerInput(pages) {
                            var dx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dx = 0f },
                                onDragEnd = {
                                    if (dx < -size.width * 0.2f && page < pages - 1) page++
                                    else if (dx > size.width * 0.2f && page > 0) page--
                                },
                                onHorizontalDrag = { c, d -> dx += d; c.consume() }
                            )
                        },
                        verticalArrangement = Arrangement.spacedBy(GAP.dp)
                    ) {
                        shown.chunked(3).forEach { line ->
                            Row(Modifier.fillMaxWidth().height(tileH), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                                line.forEach { r ->
                                    Card(Modifier.weight(1f).fillMaxHeight(), onPress = r.open,
                                        onLongPress = if (r.key.startsWith("_")) null else ({ onEditButton(r.key) })) {
                                        Box(Modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                            FitText(caps(r.label), textStyle(22f, bold = true))
                                        }
                                    }
                                }
                                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (pages > 1) PageDots(page, pages)
                    }
                }
            }
        }
    }
}

private fun targetOf(w: HomeWidget) = when (w) {
    HomeWidget.CLOCK -> HomeTarget.CLOCK
    HomeWidget.WEATHER -> HomeTarget.WEATHER
    HomeWidget.NOTES -> HomeTarget.NOTES
    HomeWidget.COFFEE -> HomeTarget.COFFEE
    HomeWidget.LISTENING -> HomeTarget.LISTENING
    HomeWidget.BATTERY, HomeWidget.NONE -> HomeTarget.BATTERY
}

@Composable
private fun PageDots(page: Int, pages: Int) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.Center) {
        repeat(pages) { i ->
            Box(Modifier.padding(horizontal = 3.dp).size(if (i == page) 8.dp else 6.dp).clip(RoundedCornerShape(50))
                .background(if (i == page) p.accent else p.ink))
        }
    }
}

// ── Today ────────────────────────────────────────────────────────────────

@Composable
private fun TodayCard(events: List<CalEvent>?, now: LocalDateTime) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val is24h = DateFormat.is24HourFormat(ctx)
    val nowMs = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = LocalDate.now()
    val todays = events?.filter { it.startDate() == today && (it.allDay || it.end > nowMs) }.orEmpty()
    // Nothing left today: show tomorrow instead (evenings).
    val tomorrowEvents = events?.filter { it.startDate() == today.plusDays(1) }.orEmpty()
    val showTomorrow = events != null && todays.isEmpty() && tomorrowEvents.isNotEmpty()
    val upcoming = if (showTomorrow) tomorrowEvents else todays
    val day = if (showTomorrow) now.plusDays(1) else now
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(if (showTomorrow) "TOMORROW" else "TODAY", style = textStyle(30f, bold = true), maxLines = 1, softWrap = false)
            Spacer(Modifier.width(12.dp))
            FitText(caps(day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))),
                textStyle(14f, bold = true, color = p.dark), Modifier.weight(1f).padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.width(36.dp).height(3.dp).background(p.accent))
        Spacer(Modifier.height(10.dp))
        FitColumn(Modifier.fillMaxWidth().weight(1f), gap = 4.dp) {
            when {
                events == null -> BasicText("Tap to show your calendar here.", style = textStyle(15f))
                upcoming.isEmpty() -> BasicText("Nothing else on today.", style = textStyle(15f))
                else -> upcoming.forEach { e -> EventLine(e, if (showTomorrow) 0L else nowMs, is24h, 14f, 17f, upper = true, bold = true) }
            }
        }
    }
}

// ── Music ────────────────────────────────────────────────────────────────

/** Two Tone's own music: cover, title, progress, and back / play / next. */
@Composable
private fun MusicCard(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val t = Music.current
    var pos by remember { mutableStateOf(0L) }
    LaunchedEffect(t, Music.isPlaying, com.hmj.twotone.Visible.on) {
        // Paused: one update and stop. Playing: the bar moves every 15 seconds.
        while (true) { pos = Music.positionMs(); if (!Music.isPlaying || !com.hmj.twotone.Visible.on) break; delay(15_000) }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(6.dp)).border(2.dp, p.ink, RoundedCornerShape(6.dp)).press(onPress = onOpen),
            contentAlignment = Alignment.Center) { AlbumArtImage(t, 54.dp, dots = 54) }
        Column(Modifier.weight(1f).press(onPress = onOpen).padding(horizontal = 10.dp)) {
            BasicText(caps(t?.title ?: "music"), style = textStyle(16f, bold = true), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            BasicText(caps(t?.artist ?: "nothing playing · tap to open"), style = textStyle(12f, color = p.dark),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            val frac = if (t != null && t.durationMs > 0) (pos.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val y = size.height / 2
                drawRect(p.ink, Offset(0f, y - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
                drawCircle(p.accent, 4.dp.toPx(), Offset((size.width * frac).coerceAtLeast(4.dp.toPx()), y))
            }
        }
        MusicKey(Glyph.PREV, 40.dp) { if (t == null) onOpen() else Music.previous(ctx) }
        MusicKey(if (Music.isPlaying) Glyph.PAUSE else Glyph.PLAY, 52.dp, ring = true) { if (t == null) onOpen() else Music.toggle(ctx) }
        MusicKey(Glyph.NEXT, 40.dp) { if (t == null) onOpen() else Music.next(ctx) }
    }
}

private enum class Glyph { PREV, PLAY, PAUSE, NEXT }

@Composable
private fun MusicKey(g: Glyph, size: Dp, ring: Boolean = false, onPress: () -> Unit) {
    val p = LocalPalette.current
    Canvas(Modifier.size(size).press(onPress = onPress)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val s = this.size.minDimension
        val colour = if (ring) p.accent else p.ink
        if (ring) drawCircle(p.accent, s / 2 - 2.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        val h = s * (if (ring) 0.32f else 0.38f)
        fun tri(left: Float, pointRight: Boolean) = Path().apply {
            if (pointRight) { moveTo(left, c.y - h / 2); lineTo(left + h * 0.8f, c.y); lineTo(left, c.y + h / 2) }
            else { moveTo(left + h * 0.8f, c.y - h / 2); lineTo(left, c.y); lineTo(left + h * 0.8f, c.y + h / 2) }
            close()
        }
        val bar = 3.dp.toPx()
        when (g) {
            Glyph.PLAY -> drawPath(tri(c.x - h * 0.3f, true), colour)
            Glyph.PAUSE -> {
                drawRect(colour, Offset(c.x - h * 0.35f, c.y - h / 2), Size(h * 0.25f, h))
                drawRect(colour, Offset(c.x + h * 0.1f, c.y - h / 2), Size(h * 0.25f, h))
            }
            Glyph.PREV -> { drawRect(colour, Offset(c.x - h * 0.5f, c.y - h / 2), Size(bar, h)); drawPath(tri(c.x - h * 0.5f + bar, false), colour) }
            Glyph.NEXT -> { drawPath(tri(c.x - h * 0.4f, true), colour); drawRect(colour, Offset(c.x + h * 0.4f, c.y - h / 2), Size(bar, h)) }
        }
    }
}

// ── The choosable cards ──────────────────────────────────────────────────

private class WidgetData(
    val ctx: Context, val tick: Int, val now: LocalDateTime, val forecast: Forecast?, val hasPlace: Boolean,
    val notes: List<Note>, val small: HomeWidget, val wide: HomeWidget,
    val homeNote: String?, val onPinNote: (String?) -> Unit, val onToggleTask: (Note, Int) -> Unit
)

private class CoffeeNow(val bean: String, val roaster: String, val lastCup: Long?, val cupsToday: Int, val kb: com.hmj.twotone.coffee.KohiBean)
private class ListenNow(val seconds: Int, val topArtist: String?, val topSong: String?)

@Composable
private fun WidgetBody(w: HomeWidget, d: WidgetData, compact: Boolean, onNote: (String) -> Unit, onHold: () -> Unit) {
    val p = LocalPalette.current
    val pad = Modifier.fillMaxSize().padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 10.dp)
    when (w) {
        HomeWidget.CLOCK -> {
            val is24 = DateFormat.is24HourFormat(d.ctx)
            Column(pad, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                BasicText(d.now.format(DateTimeFormatter.ofPattern(if (is24) "HH" else "h")), style = textStyle(40f, bold = true, fixed = true))
                BasicText(d.now.format(DateTimeFormatter.ofPattern("mm")), style = textStyle(40f, bold = true, fixed = true))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(24.dp).height(3.dp).background(p.accent))
                Spacer(Modifier.height(6.dp))
                val alarm = remember(d.now) {
                    (d.ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager).nextAlarmClock?.triggerTime
                }
                if (alarm != null) {
                    val at = java.time.Instant.ofEpochMilli(alarm).atZone(ZoneId.systemDefault())
                    val soon = at.toLocalDate() == LocalDate.now() || at.toLocalDate() == LocalDate.now().plusDays(1)
                    val pattern = (if (soon) "" else "EEE ") + if (is24) "HH:mm" else "h:mm"
                    BasicText("ALARM", style = textStyle(11f, bold = true, color = p.dark), maxLines = 1)
                    FitText(caps(at.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))), textStyle(15f, bold = true))
                } else d.forecast?.let { BasicText("${it.nowTemp.roundToInt()}°", style = textStyle(16f)) }
            }
        }
        HomeWidget.WEATHER -> {
            val f = d.forecast
            Column(pad, horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.Center) {
                if (f == null) { BasicText(if (d.hasPlace) "…" else "SET\nWEATHER", style = textStyle(14f, bold = true)); return@Column }
                if (compact) {
                    // The right-hand part of the street scene: sky, windmill and a gable, moving gently
                    WeatherScene(f.nowSymbol, f.isDay, 70.dp, animate = false, fromX = 58, cols = 38)
                    Spacer(Modifier.height(6.dp))
                    BasicText("${f.nowTemp.roundToInt()}°", style = textStyle(30f, bold = true, fixed = true))
                    FitText(caps(describe(f.nowSymbol)), textStyle(12f, color = p.dark))
                } else {
                    WeatherScene(f.nowSymbol, f.isDay, 64.dp, animate = false)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText("${f.nowTemp.roundToInt()}°", style = textStyle(24f, bold = true, fixed = true), maxLines = 1)
                        Spacer(Modifier.width(10.dp))
                        FitText(caps(describe(f.nowSymbol) + " · " + f.place.substringBefore(",")), textStyle(14f, color = p.dark), Modifier.weight(1f))
                    }
                }
            }
        }
        HomeWidget.BATTERY -> {
            val pct = remember(d.now) {
                (d.ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            }
            Column(pad, horizontalAlignment = Alignment.CenterHorizontally) {
                CardLabel("battery")
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BasicText("$pct%", style = textStyle(30f, bold = true, fixed = true))
                }
                Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                    drawRect(p.ink, Offset.Zero, size, style = Stroke(2.dp.toPx()))
                    drawRect(if (pct <= 15) p.accent else p.ink, Offset.Zero, Size(size.width * pct / 100f, size.height))
                }
            }
        }
        HomeWidget.NOTES -> {
            val pinned = d.homeNote?.let { path -> d.notes.firstOrNull { it.path == path } }
            if (pinned != null) {
                // One note on home (a to-do or groceries list): tap a line to tick it,
                // hold the title to go back to the list of notes.
                Column(pad) {
                    Row(Modifier.fillMaxWidth().press(onLongPress = onHold, onPress = { onNote(pinned.path) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { CardLabel(pinned.title) }
                        if (!compact && pinned.tasks.isNotEmpty()) BasicText("${pinned.tasks.count { it }}/${pinned.tasks.size}", style = textStyle(13f, color = p.dark))
                    }
                    Spacer(Modifier.height(6.dp))
                    val lines = pinned.text.lines().withIndex()
                        .filter { (_, l) -> l.isNotBlank() && !l.trimStart().startsWith("#") && !l.startsWith("![[") }
                        // in the note's own order, ticked-off items moved to the end
                        .partition { (_, l) -> Note.TASK.find(l)?.groupValues?.get(2).let { it == null || it == " " } }
                        .let { (open, done) -> open + done }
                    FitColumn(Modifier.fillMaxWidth().weight(1f)) {
                        if (lines.isEmpty()) BasicText("Empty note.", style = textStyle(14f))
                        lines.forEach { (i, l) ->
                            val m = Note.TASK.find(l)
                            val size = if (compact) 13f else 16f
                            if (m != null) {
                                val done = m.groupValues[2] != " "
                                Row(Modifier.fillMaxWidth().press(onLongPress = onHold) { d.onToggleTask(pinned, i) }.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    TickBox(done)
                                    Spacer(Modifier.width(8.dp))
                                    BasicText(m.groupValues[3], Modifier.weight(1f), style = textStyle(size, color = if (done) p.dark else null),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                BasicText(l.trim().removePrefix("- ").removePrefix("* "), Modifier.padding(vertical = 3.dp), style = textStyle(size),
                                    maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                val list = d.notes.filterNot { it.archived }
                Column(pad) {
                    CardLabel("notes")
                    Spacer(Modifier.height(6.dp))
                    if (list.isEmpty()) BasicText("No notes yet.", style = textStyle(14f))
                    FitColumn(Modifier.fillMaxWidth().weight(1f)) {
                        list.take(8).forEach { n ->
                            val tasks = n.tasks
                            Row(Modifier.fillMaxWidth().press(onLongPress = onHold, onPress = { onNote(n.path) }).padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                BasicText(n.title, Modifier.weight(1f), style = textStyle(if (compact) 14f else 17f, bold = true),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!compact && tasks.isNotEmpty()) BasicText("${tasks.count { it }}/${tasks.size}", style = textStyle(13f, color = p.dark))
                            }
                        }
                    }
                    if (!compact && list.isNotEmpty()) BasicText("hold to keep one note here", style = textStyle(11f, color = p.dark), maxLines = 1)
                }
            }
        }
        HomeWidget.COFFEE -> {
            var saved by remember { mutableIntStateOf(0) }
            var note by remember { mutableStateOf<String?>(null) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val c by produceState<CoffeeNow?>(null, d.tick, saved) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val beans = com.hmj.twotone.coffee.KohiLink.read(d.ctx)
                        val brews = (com.hmj.twotone.coffee.KohiLink.brews(d.ctx) + beans.flatMap { it.ownBrews }).sortedByDescending { it.time }
                        val last = brews.firstOrNull()
                        val bean = beans.filterNot { it.finished }.firstOrNull { it.id == last?.beanId }
                            ?: beans.filterNot { it.finished }.maxByOrNull { it.updated }
                        val today = LocalDate.now().toString()
                        bean?.let { CoffeeNow(it.name, it.roaster, last?.time, brews.count { b -> b.date == today }, it) }
                    } catch (e: Exception) { null }
                }
            }
            Column(pad) {
                CardLabel("coffee")
                Spacer(Modifier.height(6.dp))
                val cn = c
                if (cn == null) { BasicText("No beans open.", style = textStyle(14f)); return@Column }
                BasicText(cn.bean, style = textStyle(if (compact) 15f else 20f, bold = true), maxLines = if (compact) 3 else 1, overflow = TextOverflow.Ellipsis)
                if (cn.roaster.isNotBlank()) BasicText(caps(cn.roaster), style = textStyle(12f, color = p.dark), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                note?.let { BasicText(it, style = textStyle(11f), maxLines = 2) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        when (cn.cupsToday) { 0 -> "no cup yet"; 1 -> "1 cup today"; else -> "${cn.cupsToday} cups today" },
                        Modifier.weight(1f), style = textStyle(13f), maxLines = 2
                    )
                    // One tap logs a cup with these beans' usual recipe
                    Box(Modifier.clip(RoundedCornerShape(50)).border(2.dp, p.accent, RoundedCornerShape(50))
                        .press(onLongPress = onHold) {
                            scope.launch {
                                note = withContext(Dispatchers.IO) { quickCup(d.ctx, cn.kb) }
                                saved++
                            }
                        }.padding(horizontal = 8.dp, vertical = 3.dp)) {
                        BasicText("+ CUP", style = textStyle(12f, bold = true, color = p.accent), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        HomeWidget.LISTENING -> {
            val l by produceState<ListenNow?>(null, d.tick) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val s = Listening.summary(d.ctx, YearMonth.now(), null)
                        ListenNow(s.seconds, s.artists.firstOrNull()?.name, s.tracks.firstOrNull()?.name)
                    } catch (e: Exception) { null }
                }
            }
            Column(pad) {
                CardLabel(if (compact) "this month" else "listening this month")
                Spacer(Modifier.height(6.dp))
                val ln = l
                BasicText(Listening.duration(ln?.seconds ?: 0), style = textStyle(if (compact) 18f else 26f, bold = true), maxLines = 2)
                Spacer(Modifier.height(6.dp))
                ln?.topArtist?.let { BasicText(caps("top · $it"), style = textStyle(12f, color = p.dark), maxLines = if (compact) 3 else 1, overflow = TextOverflow.Ellipsis) }
                if (!compact) ln?.topSong?.let { BasicText(caps("song · $it"), style = textStyle(12f, color = p.dark), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        HomeWidget.NONE -> {}
    }
}

@Composable
private fun CardLabel(text: String) {
    val p = LocalPalette.current
    Box(Modifier.border(2.dp, p.ink, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        BasicText(caps(text), style = textStyle(11f, bold = true), maxLines = 1, softWrap = false)
    }
}

/** A checkbox: an empty square, or a filled one with a tick cut out. */
@Composable
private fun TickBox(done: Boolean) {
    val p = LocalPalette.current
    Canvas(Modifier.size(14.dp)) {
        val w = 2.dp.toPx()
        if (done) {
            drawRect(p.ink)
            val path = Path().apply {
                moveTo(size.width * 0.22f, size.height * 0.52f); lineTo(size.width * 0.42f, size.height * 0.72f); lineTo(size.width * 0.8f, size.height * 0.28f)
            }
            drawPath(path, p.paper, style = Stroke(w))
        } else drawRect(p.ink, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
    }
}

/**
 * Hold a card on the cards home to get here: what the card shows, and for notes, whether it
 * lists your latest notes or keeps one note (a to-do or groceries list) on home.
 */
@Composable
fun CardChooserScreen(
    slot: String,
    current: HomeWidget,
    notes: List<Note>,
    homeNote: String?,
    onWidget: (HomeWidget) -> Unit,
    onNote: (String?) -> Unit,
    onBack: () -> Unit
) {
    val choices = if (slot == "small") HomeWidget.small else HomeWidget.wide
    val rows = buildList<@Composable () -> Unit> {
        add { SectionBar("this card shows") }
        choices.forEach { w -> add { ListRow(w.label, trailing = if (w == current) "●" else "", onPress = { onWidget(w) }) } }
        if (current == HomeWidget.NOTES) {
            add { SectionBar("notes card") }
            add { ListRow("latest notes", trailing = if (homeNote == null) "●" else "", onPress = { onNote(null) }) }
            notes.filterNot { it.archived }.forEach { n ->
                add { ListRow(n.title.lowercase(), trailing = if (n.path == homeNote) "●" else "", onPress = { onNote(n.path) }) }
            }
        }
    }
    PageColumn {
        PageHeader(if (slot == "small") "small card" else "wide card", onBack)
        PagedList(rows, Modifier.weight(1f), resetKey = current) { it() }
    }
}

/** Hold a home button to get here: move it, rename it (apps) or take it off home. */
@Composable
fun ButtonEditScreen(
    label: String,
    canRename: Boolean,
    canEarlier: Boolean,
    canLater: Boolean,
    onEarlier: () -> Unit,
    onLater: () -> Unit,
    onRename: (String?) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalPalette.current
    var renaming by remember { mutableStateOf(false) }
    var name by remember(label) { mutableStateOf(label) }
    PageColumn {
        PageHeader(label, onBack)
        if (renaming) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("name: ", style = textStyle(18f, bold = true), maxLines = 1, softWrap = false)
                androidx.compose.foundation.text.BasicTextField(
                    value = name, onValueChange = { name = it.replace("\n", "") }, singleLine = true,
                    textStyle = textStyle(18f), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.ink), modifier = Modifier.weight(1f)
                )
            }
            SolidRule()
            ListRow("save", bold = true, trailing = "") { onRename(name.trim().ifEmpty { null }); renaming = false }
            ListRow("use its own name", trailing = "") { onRename(null); renaming = false }
            return@PageColumn
        }
        if (canEarlier) ListRow("move earlier", trailing = "◂") { onEarlier() }
        if (canLater) ListRow("move later", trailing = "▸") { onLater() }
        if (canRename) ListRow("rename", trailing = "▸") { renaming = true }
        ListRow("take off home", trailing = "") { onRemove() }
        Hint("Buttons go left to right, top to bottom. Add more in settings › home list.")
    }
}
