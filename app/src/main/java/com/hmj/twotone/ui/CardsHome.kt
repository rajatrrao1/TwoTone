package com.hmj.twotone.ui

import android.content.Context
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
private fun Card(modifier: Modifier = Modifier, onPress: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    var m = modifier.clip(CARD).background(p.paper).border(2.dp, p.ink, CARD)
    if (onPress != null) m = m.press(onPress = onPress)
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
    onNote: (String) -> Unit
) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(tick, com.hmj.twotone.Visible.on) {
        while (com.hmj.twotone.Visible.on) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }
    LaunchedEffect(tick, small, wide) {
        if (small == HomeWidget.NOTES || wide == HomeWidget.NOTES) withContext(Dispatchers.IO) { try { reloadNotes() } catch (e: Exception) { } }
    }
    val data = WidgetData(ctx, tick, now, forecast, hasPlace, notes, small, wide)

    PageColumn {
        Column(Modifier.fillMaxSize().padding(GAP.dp + 2.dp), verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
            // ── top: small card + today ──
            Row(Modifier.fillMaxWidth().weight(0.38f), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                Card(Modifier.weight(0.3f).fillMaxHeight(), onPress = { onOpen(targetOf(small)) }) {
                    WidgetBody(small, data, compact = true, onNote = onNote)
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
                        Card(Modifier.fillMaxWidth().weight(1f), onPress = { onOpen(targetOf(wide)) }) {
                            WidgetBody(wide, data, compact = false, onNote = onNote)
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
                                    Card(Modifier.weight(1f).fillMaxHeight(), onPress = r.open) {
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
    val upcoming = events?.filter { it.startDate() == today && (it.allDay || it.end > nowMs) }.orEmpty()
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText("TODAY", style = textStyle(30f, bold = true), maxLines = 1, softWrap = false)
            Spacer(Modifier.width(12.dp))
            BasicText(caps(now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))),
                Modifier.padding(bottom = 4.dp), style = textStyle(14f, bold = true, color = p.dark), maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.width(36.dp).height(3.dp).background(p.accent))
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val lineH = 30.dp
            val fit = (maxHeight / lineH).toInt().coerceAtLeast(1)
            Column {
                when {
                    events == null -> BasicText("Tap to show your calendar here.", style = textStyle(15f))
                    upcoming.isEmpty() -> BasicText("Nothing else on today.", style = textStyle(15f))
                    else -> upcoming.take(fit).forEach { e ->
                        val whenText = when {
                            e.allDay -> "ALL DAY"
                            e.begin <= nowMs -> "NOW"
                            else -> caps(e.startTime(is24h))
                        }
                        Row(Modifier.fillMaxWidth().height(lineH), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(whenText, Modifier.width(78.dp), style = textStyle(14f, color = p.dark), maxLines = 1, softWrap = false)
                            BasicText(e.title, Modifier.weight(1f), style = textStyle(17f, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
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
        while (true) { pos = Music.positionMs(); if (!Music.isPlaying || !com.hmj.twotone.Visible.on) break; delay(5_000) }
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
    val notes: List<Note>, val small: HomeWidget, val wide: HomeWidget
)

private class CoffeeNow(val bean: String, val roaster: String, val lastCup: Long?, val cupsToday: Int)
private class ListenNow(val seconds: Long, val topArtist: String?, val topSong: String?)

@Composable
private fun WidgetBody(w: HomeWidget, d: WidgetData, compact: Boolean, onNote: (String) -> Unit) {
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
                d.forecast?.let { BasicText("${it.nowTemp.roundToInt()}°", style = textStyle(16f)) }
            }
        }
        HomeWidget.WEATHER -> {
            val f = d.forecast
            Column(pad, horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.Center) {
                if (f == null) { BasicText(if (d.hasPlace) "…" else "SET\nWEATHER", style = textStyle(14f, bold = true)); return@Column }
                if (compact) {
                    PixelGrid(WeatherIcons.forSymbol(f.nowSymbol), cell = 5.dp)
                    Spacer(Modifier.height(8.dp))
                    BasicText("${f.nowTemp.roundToInt()}°", style = textStyle(34f, bold = true, fixed = true))
                    Spacer(Modifier.height(4.dp))
                    FitText(caps(describe(f.nowSymbol)), textStyle(12f, color = p.dark))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelGrid(WeatherIcons.forSymbol(f.nowSymbol), cell = 5.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            BasicText("${f.nowTemp.roundToInt()}°  ${caps(describe(f.nowSymbol))}", style = textStyle(22f, bold = true), maxLines = 1)
                            BasicText(caps(f.place.substringBefore(",")), style = textStyle(13f, color = p.dark), maxLines = 1)
                        }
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
            val list = d.notes.filterNot { it.archived }.take(if (compact) 4 else 5)
            Column(pad) {
                CardLabel("notes")
                Spacer(Modifier.height(6.dp))
                if (list.isEmpty()) BasicText("No notes yet.", style = textStyle(14f))
                list.forEach { n ->
                    val tasks = n.tasks
                    Row(Modifier.fillMaxWidth().height(if (compact) 26.dp else 28.dp).press { onNote(n.path) },
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicText(n.title, Modifier.weight(1f), style = textStyle(if (compact) 14f else 17f, bold = true),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!compact && tasks.isNotEmpty()) BasicText("${tasks.count { it }}/${tasks.size}", style = textStyle(13f, color = p.dark))
                    }
                }
            }
        }
        HomeWidget.COFFEE -> {
            val c by produceState<CoffeeNow?>(null, d.tick) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val beans = com.hmj.twotone.coffee.KohiLink.read(d.ctx)
                        val brews = (com.hmj.twotone.coffee.KohiLink.brews(d.ctx) + beans.flatMap { it.ownBrews }).sortedByDescending { it.time }
                        val last = brews.firstOrNull()
                        val bean = beans.filterNot { it.finished }.firstOrNull { it.id == last?.beanId }
                            ?: beans.filterNot { it.finished }.maxByOrNull { it.updated }
                        val today = LocalDate.now().toString()
                        bean?.let { CoffeeNow(it.name, it.roaster, last?.time, brews.count { b -> b.date == today }) }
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
                BasicText(
                    when (cn.cupsToday) { 0 -> "no cup yet today"; 1 -> "1 cup today"; else -> "${cn.cupsToday} cups today" },
                    style = textStyle(13f), maxLines = 2
                )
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
