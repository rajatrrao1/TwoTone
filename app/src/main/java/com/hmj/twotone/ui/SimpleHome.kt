package com.hmj.twotone.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hmj.twotone.Minute
import com.hmj.twotone.calendar.CalEvent
import com.hmj.twotone.media.OtherPlayers
import com.hmj.twotone.music.Music
import com.hmj.twotone.notify.Notifications
import com.hmj.twotone.weather.Forecast
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The "simple" home: the time, one line about today, and your list, with nothing drawn between
 * them. What is playing is a line of words without a time or a bar, so apart from the clock
 * nothing on this page moves by itself: the lightest home for an E-ink screen.
 */
@Composable
fun SimpleHome(
    rows: List<HomeRow>,
    clockStyle: ClockStyle,
    battery: Int,
    forecast: Forecast?,
    events: List<CalEvent>?,
    onClockTap: () -> Unit,
    onClockLongPress: () -> Unit,
    onCalendar: () -> Unit,
    onMusic: () -> Unit,
    onSearch: () -> Unit
) {
    PageColumn {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 18.dp)) {
            Column(Modifier.fillMaxWidth().press(onLongPress = onClockLongPress, onPress = onClockTap)) {
                SimpleClock(clockStyle, battery, forecast)
            }
            NextEvent(events, onCalendar)
        }
        PagedList(rows, Modifier.weight(1f), resetKey = rows.size, rowSize = HOME_ROW_SIZE, indicator = PageIndicator.DOTS, onPullDown = onSearch) { r ->
            ListRow(r.label, trailing = "", size = HOME_ROW_SIZE, onPress = r.open)
        }
        PlayingLine(onMusic)
    }
}

/** The time, and under it "fri 19 dec · 80% · 7° · 2 new". */
@Composable
private fun SimpleClock(style: ClockStyle, battery: Int, forecast: Forecast?) {
    val now = Minute.now
    val is24h = DateFormat.is24HourFormat(LocalContext.current)
    ClockFace(style, now.format(DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm")))
    val waiting = Notifications.list.size
    val line = listOfNotNull(
        now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())).lowercase(),
        if (battery in 0..100) "$battery%" else null,
        forecast?.let { "${it.nowTemp.roundToInt()}°" },
        if (waiting > 0) "$waiting new" else null
    ).joinToString(" · ")
    FitText(line, textStyle(18f), Modifier.padding(top = 8.dp))
}

/** The next thing in today's calendar, or nothing at all. */
@Composable
private fun NextEvent(events: List<CalEvent>?, onOpen: () -> Unit) {
    val nowMs = Minute.now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = LocalDate.now()
    val next = events?.filter { it.startDate() == today && (it.allDay || it.end > nowMs) }?.minByOrNull { if (it.allDay) Long.MAX_VALUE else it.begin } ?: return
    Box(Modifier.fillMaxWidth().press(onPress = onOpen).padding(top = 6.dp)) {
        EventLine(next, nowMs, DateFormat.is24HourFormat(LocalContext.current), 15f, 15f, upper = false)
    }
}

/** What is playing, in words; the mark on the right pauses it or carries on. */
@Composable
private fun PlayingLine(onMusic: () -> Unit) {
    val ctx = LocalContext.current
    val own = if (Music.showOnHome) Music.current else null
    val other = if (own == null) OtherPlayers.now?.takeIf { OtherPlayers.showOnHome(it) } else null
    if (own == null && other == null) return
    val words = if (own != null) "${own.title} · ${own.artist}" else "${other!!.title} · ${other.artist}"
    val playing = if (own != null) Music.isPlaying else other!!.playing
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            words, Modifier.weight(1f).press { if (own != null) onMusic() else OtherPlayers.open(ctx) }.padding(vertical = 12.dp),
            style = textStyle(17f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
        )
        Box(Modifier.press { if (own != null) Music.toggle(ctx) else OtherPlayers.toggle() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
            BasicText(if (playing) "‖" else "▸", style = textStyle(20f, bold = true, fixed = true))
        }
    }
}
