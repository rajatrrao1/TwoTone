package com.hmj.twotone.ui

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.hmj.twotone.Prefs
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private class StatusRow(val label: String, val trailing: String, val action: () -> Unit)

private fun openFirst(ctx: Context, vararg intents: Intent) {
    for (i in intents) {
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (e: Exception) { }
    }
    Toast.makeText(ctx, "That setting can't be opened on this phone.", Toast.LENGTH_SHORT).show()
}

/** Asks Android to pull its own notification shade down. Not every phone allows it. */
@Suppress("WrongConstant")
private fun pullDownShade(ctx: Context): Boolean = try {
    val sbm = ctx.getSystemService("statusbar")
    Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbm)
    true
} catch (e: Exception) { false }

/** The torch, if the phone has one. */
private object Torch {
    var on = false
    fun toggle(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return false
        on = !on
        cm.setTorchMode(id, on)
        return true
    }
}

/** 9×9 icons for the quick-settings tiles, in the same pixel style as the rest. */
private object QsIcons {
    private fun icon(vararg rows: String) = rows.map { it.padEnd(9).take(9) }
    val WIFI = icon(" ####### ", "#       #", "  #####  ", " #     # ", "   ###   ", "  #   #  ", "    #    ", "   ###   ", "    #    ")
    val DATA = icon("  #      ", " ###     ", "# # #    ", "  #   #  ", "  #   #  ", "  #   #  ", "    # # #", "     ### ", "      #  ")
    val BT = icon("   ##    ", "   # #   ", " # #  #  ", "  ## #   ", "   ##    ", "  ## #   ", " # #  #  ", "   # #   ", "   ##    ")
    val SOUND = icon("    #    ", "   ##  # ", "#### #  #", "#  #  # #", "#  #  # #", "#  #  # #", "#### #  #", "   ##  # ", "    #    ")
    val VIBRATE = icon("  #####  ", "# #   # #", "# #   # #", "# #   # #", "# #   # #", "# #   # #", "# #   # #", "  #####  ", "         ")
    val SILENT = icon("    #   #", "   ##  # ", "#### # # ", "#  # #   ", "#  ##    ", "#  #     ", "### #    ", "# ##     ", "#   #    ")
    val DND = icon("  #####  ", " #     # ", "#       #", "# ##### #", "# ##### #", "#       #", " #     # ", "  #####  ", "         ")
    val TORCH = icon("#########", " #     # ", "  #   #  ", "  #####  ", "  #   #  ", "  # # #  ", "  #   #  ", "  #   #  ", "  #####  ")
    val PLANE = icon("    #    ", "   ###   ", "   ###   ", "#########", "#  ###  #", "   ###   ", "   ###   ", "  #####  ", "         ")
    val PIN = icon("  #####  ", " #     # ", " #  #  # ", " #     # ", "  #   #  ", "  #   #  ", "   # #   ", "    #    ", "         ")
    val BATTERY = icon("   ###   ", " ####### ", " #     # ", " # ### # ", " # ### # ", " # ### # ", " # ### # ", " ####### ", "         ")
    val SAVER = icon("   ###   ", " ####### ", " #     # ", " #  #  # ", " # ### # ", " #  #  # ", " #     # ", " ####### ", "         ")
    val HOTSPOT = icon("#       #", " # ### # ", "  #   #  ", "    #    ", "   ###   ", "    #    ", "    #    ", "    #    ", "   ###   ")
    val DARK = icon("  #####  ", " ###   # ", "####    #", "####    #", "####    #", "####    #", " ###   # ", "  #####  ", "         ")
    val GEAR = icon("   # #   ", " # ### # ", "  #   #  ", "###   ###", "  #   #  ", " # ### # ", "   # #   ", "         ", "         ")
    val ALARM = icon(" #     # ", "  #####  ", " #  #  # ", "#   #   #", "#   ### #", "#       #", " #     # ", "  #####  ", " #     # ")
    val BELL = icon("    #    ", "  #####  ", " #     # ", " #     # ", " #     # ", "#       #", "#########", "         ", "   ###   ")
    val KOMPAKT = icon(" ####### ", " #     # ", " # ### # ", " # ### # ", " #     # ", " #     # ", " #  #  # ", " ####### ", "         ")
}

/** One tile: what it shows, and what a tap and a hold do. */
private class Tile(
    val id: String, val label: String, val icon: List<String>, val state: String, val on: Boolean,
    val hold: (() -> Unit)? = null, val tap: () -> Unit
)

/** Every tile there is, in the order they can appear. */
private val ALL_TILES = listOf(
    "wifi" to "wi-fi", "data" to "mobile data", "bluetooth" to "bluetooth", "sound" to "sound",
    "dnd" to "do not disturb", "torch" to "torch", "brightness" to "brightness", "airplane" to "airplane",
    "location" to "location", "saver" to "battery saver", "hotspot" to "hotspot", "battery" to "battery",
    "alarm" to "next alarm", "notifications" to "notifications", "dark" to "dark mode",
    "kompakt" to "kompakt settings", "settings" to "all settings"
)

/** Brightness steps a tap goes through: low, middle, high, then automatic. */
private fun cycleBrightness(ctx: Context): Boolean {
    if (!Settings.System.canWrite(ctx)) {
        Toast.makeText(ctx, "Allow Two Tone to change brightness, then tap again.", Toast.LENGTH_LONG).show()
        openFirst(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)))
        return false
    }
    val cr = ctx.contentResolver
    val auto = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    val now = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
    val steps = listOf(10, 100, 255)
    if (auto) {
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, steps[0])
    } else {
        val next = steps.firstOrNull { it > now + 5 }
        if (next == null) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        else Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, next)
    }
    return true
}

private fun brightnessLabel(ctx: Context): String = try {
    val cr = ctx.contentResolver
    if (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) "auto"
    else when (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)) { in 0..40 -> "low"; in 41..160 -> "middle"; else -> "high" }
} catch (e: Exception) { "" }

/**
 * Quick settings, like Android's tiles but in the launcher's style: tap a tile to switch it
 * (where Android lets an app) or to open its setting, hold it for the full setting. Choose
 * the tiles with "choose tiles" at the bottom.
 */
@Composable
fun StatusPanelScreen(prefs: Prefs, status: PhoneStatus, onClock: () -> Unit, onNotifications: () -> Unit, onKompakt: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var refresh by remember { mutableStateOf(0) }
    var torchOn by remember { mutableStateOf(Torch.on) }
    var choosing by remember { mutableStateOf(false) }
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
    val panel = Build.VERSION.SDK_INT >= 29
    // Read again on coming back from a setting, and after each tap.
    val ringer = remember(tick, refresh) { am.ringerMode }
    val dndOn = remember(tick, refresh) { nm.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL }
    val saver = remember(tick, refresh) { pm.isPowerSaveMode }
    val locationOn = remember(tick, refresh) { androidx.core.location.LocationManagerCompat.isLocationEnabled(lm) }
    val bright = remember(tick, refresh) { brightnessLabel(ctx) }

    fun tile(id: String): Tile? = when (id) {
        "wifi" -> Tile(id, "wi-fi", QsIcons.WIFI, if (status.wifi) "on" else "off", status.wifi, { openFirst(ctx, Intent(Settings.ACTION_WIFI_SETTINGS)) }) {
            openFirst(ctx, *listOfNotNull(if (panel) Intent(Settings.Panel.ACTION_WIFI) else null, Intent(Settings.ACTION_WIFI_SETTINGS)).toTypedArray())
        }
        "data" -> Tile(id, "mobile data", QsIcons.DATA, if (status.airplane) "airplane" else if (status.mobile) "${status.mobileLevel} of 4" else "none", status.mobile && !status.airplane,
            { openFirst(ctx, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS)) }) {
            openFirst(ctx, *listOfNotNull(if (panel) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) else null, Intent(Settings.ACTION_WIRELESS_SETTINGS)).toTypedArray())
        }
        "bluetooth" -> Tile(id, "bluetooth", QsIcons.BT, when { status.bluetoothAudio -> "connected"; status.bluetooth -> "on"; else -> "off" }, status.bluetooth) {
            openFirst(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
        "sound" -> Tile(id, "sound", when (ringer) { AudioManager.RINGER_MODE_VIBRATE -> QsIcons.VIBRATE; AudioManager.RINGER_MODE_SILENT -> QsIcons.SILENT; else -> QsIcons.SOUND },
            when (ringer) { AudioManager.RINGER_MODE_VIBRATE -> "vibrate"; AudioManager.RINGER_MODE_SILENT -> "silent"; else -> "on" }, ringer != AudioManager.RINGER_MODE_NORMAL,
            { openFirst(ctx, Intent(Settings.ACTION_SOUND_SETTINGS)) }) {
            // on → vibrate → silent → on. Silent needs "Do not disturb" access on newer Android.
            val next = when (ringer) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            try { am.ringerMode = next } catch (e: SecurityException) {
                Toast.makeText(ctx, "Allow Two Tone “Do not disturb” access to switch to silent.", Toast.LENGTH_LONG).show()
                openFirst(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            refresh++
        }
        "dnd" -> Tile(id, "do not disturb", QsIcons.DND, if (dndOn) "on" else "off", dndOn,
            { openFirst(ctx, Intent("android.settings.ZEN_MODE_SETTINGS"), Intent(Settings.ACTION_SOUND_SETTINGS)) }) {
            if (!nm.isNotificationPolicyAccessGranted) {
                Toast.makeText(ctx, "Allow Two Tone “Do not disturb” access, then tap again.", Toast.LENGTH_LONG).show()
                openFirst(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } else {
                nm.setInterruptionFilter(if (dndOn) android.app.NotificationManager.INTERRUPTION_FILTER_ALL else android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                refresh++
            }
        }
        "torch" -> Tile(id, "torch", QsIcons.TORCH, if (torchOn) "on" else "off", torchOn) {
            try { if (Torch.toggle(ctx)) torchOn = Torch.on else Toast.makeText(ctx, "This phone has no torch.", Toast.LENGTH_SHORT).show() }
            catch (e: Exception) { Toast.makeText(ctx, "The torch couldn't be switched.", Toast.LENGTH_SHORT).show() }
        }
        "brightness" -> Tile(id, "brightness", WeatherIcons.SUN, bright, bright == "high", { openFirst(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS)) }) {
            if (cycleBrightness(ctx)) refresh++
        }
        "airplane" -> Tile(id, "airplane", QsIcons.PLANE, if (status.airplane) "on" else "off", status.airplane) {
            openFirst(ctx, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        }
        "location" -> Tile(id, "location", QsIcons.PIN, if (locationOn) "on" else "off", locationOn) {
            openFirst(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
        "saver" -> Tile(id, "battery saver", QsIcons.SAVER, if (saver) "on" else "off", saver) {
            openFirst(ctx, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        "hotspot" -> Tile(id, "hotspot", QsIcons.HOTSPOT, "settings", false) {
            openFirst(ctx, Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        "battery" -> Tile(id, "battery", QsIcons.BATTERY, if (status.battery >= 0) "${status.battery}%" + if (status.charging) " +" else "" else "?", status.charging) {
            openFirst(ctx, Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        "alarm" -> Tile(id, "next alarm", QsIcons.ALARM, status.nextAlarm?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault())).lowercase()
        } ?: "none", status.nextAlarm != null, tap = onClock)
        "notifications" -> Tile(id, "notifications", QsIcons.BELL, "${com.hmj.twotone.notify.Notifications.list.size}", false, tap = onNotifications)
        "dark" -> Tile(id, "dark mode", QsIcons.DARK, listOf("light", "dark", "like phone")[prefs.colours.coerceIn(0, 2)], prefs.colours == 1) {
            prefs.setColours(if (prefs.colours == 1) 0 else 1)
        }
        "kompakt" -> Tile(id, "kompakt", QsIcons.KOMPAKT, "settings", false, tap = onKompakt)
        "settings" -> Tile(id, "settings", QsIcons.GEAR, "all", false) { openFirst(ctx, Intent(Settings.ACTION_SETTINGS)) }
        else -> null
    }

    val shown: List<Tile> = if (choosing) ALL_TILES.mapNotNull { tile(it.first) } else prefs.qsTiles.mapNotNull { tile(it) }
    PageColumn {
        PageHeader(if (choosing) "choose tiles" else "quick settings", onBack)
        PagedList(shown.chunked(3), Modifier.weight(1f), resetKey = "$choosing ${shown.size}", rowSize = 46f) { row ->
            Row(Modifier.fillMaxWidth().height(rowHeight(46f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                row.forEach { t ->
                    val chosen = t.id in prefs.qsTiles
                    QsTile(
                        t, Modifier.weight(1f).fillMaxHeight().padding(4.dp),
                        dim = choosing && !chosen,
                        choosing = choosing,
                        onTap = { if (choosing) prefs.toggleQsTile(t.id) else t.tap() },
                        onHold = if (choosing) null else t.hold
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        SolidRule()
        if (choosing) {
            ListRow("done", bold = true, trailing = "${prefs.qsTiles.size} chosen") { choosing = false }
        } else {
            ListRow("choose tiles", trailing = "▸") { choosing = true }
        }
    }
}

/** A tile: icon, name and state. Solid when on (in 8-bit, in the selection colour). */
@Composable
private fun QsTile(t: Tile, modifier: Modifier, dim: Boolean, choosing: Boolean, onTap: () -> Unit, onHold: (() -> Unit)?) {
    val p = LocalPalette.current
    val solid = t.on && !dim
    val fill = if (solid) p.accent else p.paper
    val content = if (solid) p.copy(ink = p.paper, paper = fill) else p
    Box(
        modifier.background(fill)
            .border(if (dim) 1.dp else 2.dp, if (dim) p.light.takeIf { p.hasGreys } ?: p.ink else p.ink)
            .press(onLongPress = onHold, onPress = onTap),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalPalette provides content) {
            // Icons only, like Android's tiles. The name shows only while choosing tiles.
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(4.dp)) {
                PixelGrid(t.icon, cell = 4.dp)
                if (choosing) {
                    Spacer(Modifier.height(6.dp))
                    FitText(t.label, textStyle(12f).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Use the launcher's bar or Android's, and pick what the launcher's bar shows. */
@Composable
fun StatusBarSettingsScreen(prefs: Prefs, onBack: () -> Unit) {
    val rows: List<Pair<String, String>?> = listOf<Pair<String, String>?>(null) + STATUS_ITEMS
    PageColumn {
        PageHeader("status bar", onBack)
        PagedList(rows, Modifier.weight(1f)) { item ->
            if (item == null) {
                ListRow("bar at the top", trailing = bracket(if (prefs.ownStatusBar) "launcher's" else "android's")) {
                    prefs.setOwnStatusBar(!prefs.ownStatusBar)
                }
            } else {
                ListRow(item.second, trailing = bracket(if (item.first in prefs.statusItems) "on" else "off")) {
                    prefs.toggleStatusItem(item.first)
                }
            }
        }
        FooterLine(if (prefs.ownStatusBar) "the time is always in the middle" else "android's bar is shown")
    }
}

/**
 * E-ink: what KompaktOS does (it owns the screen modes) and what the launcher adds
 * (clean refreshes that wipe ghosting).
 */
@Composable
fun EinkScreen(prefs: Prefs, onKompakt: () -> Unit, onBack: () -> Unit) {
    val modes = listOf("off", "after other apps", "+ every 10 page turns", "+ every 5 page turns")
    PageColumn {
        PageHeader("e-ink", onBack)
        ListRow("clean refresh", trailing = bracket(modes[prefs.refreshMode.coerceIn(0, 3)])) {
            prefs.setRefreshMode((prefs.refreshMode + 1) % modes.size)
        }
        ListRow("kompakt display settings", onPress = onKompakt)
        SectionBar("which kompakt mode")
        Hint(
            "The screen modes belong to KompaktOS, so set them there: Display > Per-app e-ink modes > Two Tone " +
                "(from 1.4 also in Kompakt Control, in Android's quick settings). " +
                "Fast suits this launcher best, since it only uses black and white. " +
                "Auto is a good choice if you read books in it. Text or Quality give cleaner pages but blink."
        )
        Hint("Hold the clock on the home page for a clean refresh at any time. KompaktOS has its own: hold the home button.")
    }
}
