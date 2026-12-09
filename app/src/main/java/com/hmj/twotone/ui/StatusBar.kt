package com.hmj.twotone.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hmj.twotone.clock.AlarmStore
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the phone is doing right now, for the status bar and the status page. */
data class PhoneStatus(
    val battery: Int = -1,
    val charging: Boolean = false,
    val wifi: Boolean = false,
    val wifiLevel: Int = 0,
    val mobile: Boolean = false,
    val mobileLevel: Int = 0,
    val airplane: Boolean = false,
    val bluetooth: Boolean = false,
    val bluetoothAudio: Boolean = false,
    val ringer: Int = AudioManager.RINGER_MODE_NORMAL,
    val nextAlarm: Long? = null
)

/** The icons you can show, in the order they appear from left to right. */
val STATUS_ITEMS = listOf(
    "notifications" to "notifications (left side)",
    "popup" to "show new notifications for a moment",
    "date" to "date (left side)",
    "alarm" to "next alarm",
    "sound" to "silent / vibrate",
    "bluetooth" to "bluetooth",
    "wifi" to "wi-fi",
    "mobile" to "mobile signal",
    "battery" to "battery icon",
    "batterypercent" to "battery percentage"
)

/** Reads the phone's state. Quick enough to call every half minute. */
@SuppressLint("MissingPermission")
fun readStatus(ctx: Context, battery: Int, charging: Boolean): PhoneStatus {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    var wifi = false; var wifiLevel = 0; var mobile = false
    try {
        cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }.forEach { caps ->
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                wifi = true
                val rssi = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                wifiLevel = when {
                    rssi == Int.MIN_VALUE -> 3
                    rssi > -60 -> 3
                    rssi > -70 -> 2
                    rssi > -80 -> 1
                    else -> 0
                }
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) mobile = true
        }
    } catch (e: Exception) { }
    val mobileLevel = try {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        if (Build.VERSION.SDK_INT >= 28) tm.signalStrength?.level ?: 0 else 0
    } catch (e: Exception) { 0 }
    val bt = try {
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true
    } catch (e: Exception) { false }
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val btAudio = try {
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    } catch (e: Exception) { false }
    val airplane = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    val alarm = AlarmStore.nextRingMs()
        ?: (ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager).nextAlarmClock?.triggerTime
    return PhoneStatus(battery, charging, wifi, wifiLevel, mobile || mobileLevel > 0, mobileLevel, airplane, bt, btAudio, am.ringerMode, alarm)
}

// ---- pixel icons, 2 dp per pixel ----------------------------------------------

private val ICON_BT = listOf("  #  ", "  ## ", "# # #", " ### ", "  #  ", " ### ", "# # #", "  ## ", "  #  ")
private val ICON_BT_AUDIO = listOf("  #   #", "  ##   ", "# # #  ", " ###  #", "  #    ", " ###  #", "# # #  ", "  ##   ", "  #   #")
private val ICON_VIBRATE = listOf("  ###  ", "# # # #", "# # # #", "# # # #", "# # # #", "# # # #", "  ###  ")
private val ICON_SILENT = listOf("#       ", " #  #   ", "  #### ", "  ##### ", "  ## ## ", "  ###  #", " #######", "   ##   ")
private val ICON_ALARM = listOf("##   ##", " ##### ", "#  #  #", "#  ## #", "#     #", " ##### ", "#     #")
private val ICON_BELL = listOf("   #   ", "  ###  ", " ##### ", " ##### ", " ##### ", "#######", "       ", "  ###  ")
private val ICON_PLANE = listOf("   #   ", "   #   ", "  ###  ", "#######", "   #   ", "   #   ", "  ###  ")

private fun wifiIcon(level: Int): List<String> {
    val all = listOf("  #######  ", " #       # ", "#  #####  #", "  #     #  ", "    ###    ", "     #     ")
    // Arcs that aren't reached are drawn dotted.
    return all.mapIndexed { i, row ->
        val arc = when (i) { 0, 1 -> 3; 2, 3 -> 2; 4 -> 1; else -> 0 }
        if (arc > level) row.mapIndexed { j, c -> if (c == '#' && j % 2 == 1) ' ' else c }.joinToString("") else row
    }
}

private fun signalIcon(level: Int): List<String> = (0 until 8).map { r ->
    (0 until 4).joinToString(" ") { bar ->
        val h = 2 + bar * 2
        val filled = bar < level.coerceIn(0, 4)
        when {
            r < 8 - h -> "  "
            filled -> "##"
            r == 7 || r == 8 - h -> "##"
            else -> "# "
        }
    }
}

/**
 * The launcher's own status bar: optional date on the left, the time in the
 * middle, your chosen icons on the right. Tap it for the status page.
 */
@Composable
fun LauncherStatusBar(
    status: PhoneStatus,
    items: Set<String>,
    notificationCount: Int,
    onBell: () -> Unit,
    showTime: Boolean = true,
    onNote: (com.hmj.twotone.notify.Note) -> Unit = {},
    onLongPress: () -> Unit = {},
    onRightPress: (() -> Unit)? = null,
    onPress: () -> Unit
) {
    // A new notification takes over the bar for six seconds; tap it to open it.
    val arrived = com.hmj.twotone.notify.Notifications.arrived
    var popup by remember { mutableStateOf<com.hmj.twotone.notify.Note?>(null) }
    LaunchedEffect(arrived) {
        val n = com.hmj.twotone.notify.Notifications.newest
        if (arrived > 0 && n != null && "popup" in items) { popup = n; delay(6_000); popup = null }
    }
    val shown = popup
    if (shown != null) {
        Column {
            Row(
                Modifier.fillMaxWidth().height(30.dp).press { popup = null; onNote(shown) }.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelGrid(ICON_BELL, cell = 2.dp)
                BasicText(
                    "${shown.app.lowercase()} · ${shown.title}",
                    Modifier.weight(1f),
                    style = textStyle(14f, fixed = true), maxLines = 1, softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            SolidRule(thickness = 2.dp)
        }
        return
    }
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(tick, com.hmj.twotone.Visible.on) {
        while (com.hmj.twotone.Visible.on) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }
    val is24h = DateFormat.is24HourFormat(ctx)
    val small = textStyle(14f, fixed = true)
    Column {
        // Left, time and right are laid out by hand, so the bar adapts to how much is in it:
        // the time sits in the middle while there's room, moves aside when the icons need the
        // space, and only past that do the icons get a little smaller. Nothing overlaps.
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().height(30.dp).press(onLongPress = onLongPress, onPress = onPress).padding(horizontal = 12.dp),
            content = {
            Row( horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // The bell opens the notification list; it only shows when there is something.
                if ("notifications" in items && notificationCount > 0) {
                    Row(
                        Modifier.press(onPress = onBell).padding(end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelGrid(ICON_BELL, cell = 2.dp)
                        BasicText("$notificationCount", style = small, maxLines = 1)
                    }
                }
                if ("date" in items) {
                    BasicText(now.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())).lowercase(), style = small, maxLines = 1)
                }
            }
            if (showTime) {
                BasicText(
                    now.format(DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm")),
                    style = textStyle(18f, bold = true, fixed = true), maxLines = 1, softWrap = false
                )
            } else Box(Modifier)
            // The right half (the icons) has a tap of its own: quick settings, like Android's.
            Row(
                Modifier.fillMaxHeight().let { m -> if (onRightPress != null) m.press(onLongPress = onLongPress, onPress = onRightPress) else m },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (status.airplane) PixelGrid(ICON_PLANE, cell = 2.dp)
                if ("alarm" in items && status.nextAlarm != null) PixelGrid(ICON_ALARM, cell = 2.dp)
                if ("sound" in items) when (status.ringer) {
                    AudioManager.RINGER_MODE_VIBRATE -> PixelGrid(ICON_VIBRATE, cell = 2.dp)
                    AudioManager.RINGER_MODE_SILENT -> PixelGrid(ICON_SILENT, cell = 2.dp)
                    else -> Unit
                }
                if ("bluetooth" in items && status.bluetooth) PixelGrid(if (status.bluetoothAudio) ICON_BT_AUDIO else ICON_BT, cell = 2.dp)
                if ("wifi" in items && status.wifi) WifiIcon(status.wifiLevel)
                if ("mobile" in items && !status.airplane) SignalIcon(status.mobileLevel)
                if ("batterypercent" in items && status.battery >= 0) {
                    BasicText("${status.battery}%", style = small, maxLines = 1, softWrap = false)
                }
                if ("battery" in items && status.battery >= 0) BatteryIcon(status.battery, status.charging)
            }
        }
        ) { ms, c ->
            val w = c.maxWidth; val h = c.maxHeight
            val loose = androidx.compose.ui.unit.Constraints(maxWidth = w, maxHeight = h)
            val gap = 8.dp.roundToPx()
            val time = ms[1].measure(loose)
            val right = ms[2].measure(androidx.compose.ui.unit.Constraints(maxHeight = h))
            val tw = time.width
            val half = (w - tw) / 2
            // Where the time goes, and how much room is left for the icons.
            val rightRoom: Int
            val timeX: Int
            if (tw == 0) { rightRoom = w; timeX = 0 }
            else if (right.width <= half - gap) { rightRoom = half - gap; timeX = half }
            else { rightRoom = (w - tw - gap).coerceAtLeast(0); timeX = (w - minOf(right.width, rightRoom) - gap - tw).coerceAtLeast(0) }
            val rightShown = minOf(right.width, rightRoom)
            val scale = if (right.width > 0 && right.width > rightShown) rightShown.toFloat() / right.width else 1f
            val leftMax = (if (tw > 0) timeX - gap else w - rightShown - gap).coerceAtLeast(0)
            val left = ms[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = leftMax, maxHeight = h))
            layout(w, h) {
                left.place(0, (h - left.height) / 2)
                if (tw > 0) time.place(timeX, (h - time.height) / 2)
                if (scale < 1f) {
                    right.placeWithLayer(w - right.width, (h - right.height) / 2) {
                        scaleX = scale; scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                    }
                } else right.place(w - right.width, (h - right.height) / 2)
            }
        }
        SolidRule(thickness = 2.dp)
    }
}

/**
 * Wi-fi: a dot and three arcs, solid up to the signal level and thin above it. Smooth
 * curves rather than pixel steps.
 */
@Composable
fun WifiIcon(level: Int) {
    val p = LocalPalette.current
    Canvas(Modifier.width(18.dp).height(13.dp)) {
        val cx = size.width / 2f
        val bottom = size.height
        val strong = kotlin.math.max(1.5f, 1.8.dp.toPx())
        val faint = kotlin.math.max(1f, 0.8.dp.toPx())
        // The dot at the bottom always shows: wi-fi is on.
        drawCircle(p.ink, strong * 1.1f, Offset(cx, bottom - strong * 1.1f))
        for (arc in 1..3) {
            val r = size.height * (0.32f + 0.3f * (arc - 1))
            val on = arc <= level.coerceIn(0, 4).let { if (it >= 4) 3 else it }
            val w = if (on) strong else faint
            drawArc(
                p.ink, startAngle = 225f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(cx - r, bottom - r - strong), size = Size(r * 2, r * 2),
                style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
    }
}

/**
 * Mobile signal: four bars rising to the right, filled up to the signal level and outlined
 * above it. Drawn on whole screen pixels so the edges stay sharp.
 */
@Composable
fun SignalIcon(level: Int) {
    val p = LocalPalette.current
    Canvas(Modifier.width(18.dp).height(13.dp)) {
        val line = kotlin.math.max(1f, kotlin.math.round(1.2.dp.toPx()))
        val gap = kotlin.math.max(1f, kotlin.math.round(1.5.dp.toPx()))
        val barW = kotlin.math.floor((size.width - 3 * gap) / 4f)
        val bottom = kotlin.math.floor(size.height)
        for (i in 0 until 4) {
            val x = kotlin.math.round(i * (barW + gap))
            val top = kotlin.math.round(bottom - (size.height * (i + 1) / 4f))
            if (i < level.coerceIn(0, 4)) {
                drawRect(p.ink, Offset(x, top), Size(barW, bottom - top))
            } else {
                drawRect(p.ink, Offset(x + line / 2, top + line / 2), Size(barW - line, bottom - top - line), style = Stroke(line))
            }
        }
    }
}

/** A battery whose fill matches the charge, with a notch cut out while charging. */
@Composable
fun BatteryIcon(percent: Int, charging: Boolean) {
    val p = LocalPalette.current
    Canvas(Modifier.width(24.dp).height(12.dp)) {
        val w = 2.dp.toPx()
        val bodyW = size.width - 3.dp.toPx()
        drawRect(p.ink, Offset(w / 2, w / 2), Size(bodyW - w, size.height - w), style = Stroke(w))
        drawRect(p.ink, Offset(bodyW, size.height * 0.3f), Size(3.dp.toPx(), size.height * 0.4f))
        val inner = (bodyW - 3 * w) * percent.coerceIn(0, 100) / 100f
        drawRect(p.ink, Offset(w * 1.5f, w * 1.5f), Size(inner, size.height - 3 * w))
        if (charging) {
            // A small lightning cut-out in the middle
            val cx = bodyW / 2; val cy = size.height / 2; val u = 1.5.dp.toPx()
            drawRect(p.paper, Offset(cx - u, cy - 2 * u), Size(u * 1.5f, u * 2))
            drawRect(p.paper, Offset(cx - u * 0.5f, cy - u * 0.5f), Size(u * 1.5f, u))
            drawRect(p.paper, Offset(cx, cy), Size(u * 1.5f, u * 2))
        }
    }
}
