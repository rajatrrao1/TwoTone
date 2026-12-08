package com.hmj.twotone.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.hmj.twotone.Prefs
import com.hmj.twotone.clock.AlarmStore
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/**
 * A Time Timer: a dial of 60 minutes with the time that's left as a solid wedge from the top,
 * shrinking towards 12 as time passes. Longer times use a dial of two hours (or three).
 */
@Composable
fun TimeTimerDial(remainingMs: Long, totalMs: Long, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val ink = p.ink; val paper = p.paper
    val dialMinutes = when {
        totalMs <= 60 * 60_000L -> 60
        totalMs <= 120 * 60_000L -> 120
        else -> 180
    }
    Canvas(modifier.aspectRatio(1f)) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val face = r * 0.78f
        // The wedge: what is left, measured counter-clockwise from the top like the real one.
        val left = (remainingMs.coerceAtLeast(0) / 60_000.0) / dialMinutes
        val sweep = (left * 360.0).toFloat().coerceIn(0f, 360f)
        if (sweep > 0f) {
            drawArc(
                ink, startAngle = -90f, sweepAngle = -sweep, useCenter = true,
                topLeft = Offset(c.x - face, c.y - face), size = Size(face * 2, face * 2)
            )
        }
        drawCircle(ink, face, c, style = Stroke(r * 0.025f))
        // Ticks: every minute (every 2 or 3 on the longer dials), longer every 5 (10, 15).
        val minorStep = dialMinutes / 60
        val label = android.graphics.Paint().apply {
            color = ink.toArgb(); isAntiAlias = true; isFakeBoldText = true
            textSize = r * 0.13f; textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.MONOSPACE
        }
        for (m in 0 until dialMinutes step minorStep) {
            val major = m % (5 * minorStep) == 0
            // Counter-clockwise from the top: 5 sits up and to the left of 0.
            val a = Math.toRadians(-90.0 - m * 360.0 / dialMinutes)
            val inner = if (major) face * 1.02f else face * 1.04f
            val outer = if (major) face * 1.12f else face * 1.08f
            drawLine(
                ink,
                Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()),
                strokeWidth = if (major) r * 0.022f else r * 0.01f
            )
            if (major) {
                val t = face * 1.24f
                drawContext.canvas.nativeCanvas.drawText(
                    m.toString(), c.x + t * cos(a).toFloat(), c.y + t * sin(a).toFloat() + label.textSize * 0.36f, label
                )
            }
        }
        // The knob in the middle.
        drawCircle(paper, r * 0.07f, c)
        drawCircle(ink, r * 0.07f, c, style = Stroke(r * 0.02f))
    }
}

/** The time now, moved on only when a whole minute of the timer has passed: one E-ink redraw a minute. */
@Composable
fun rememberMinuteClock(endsAt: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt, com.hmj.twotone.Visible.on) {
        now = System.currentTimeMillis()
        while (endsAt > now) {
            val left = endsAt - now
            // Wake just after the next whole minute of what's left (or at the end).
            val wait = (left % 60_000L).let { if (it == 0L) 60_000L else it } + 150L
            delay(wait)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** Keeps the screen awake while [on]: the phone doesn't go to sleep until the timer ends. */
@Composable
fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

private fun minutesLeft(ms: Long): Long = (ms + 59_999L) / 60_000L

private fun phaseName(): String = when {
    !AlarmStore.focusIsBreak -> "focus"
    AlarmStore.focusTotalMs >= AlarmStore.longBreakMinutes * 60_000L && AlarmStore.longBreakMinutes > AlarmStore.breakMinutes -> "long break"
    else -> "break"
}

/** The running timer: the dial, minutes left, and when it ends. */
@Composable
fun FocusRunning(now: Long, modifier: Modifier = Modifier) {
    val left = AlarmStore.focusEndsAt - now
    val ends = Instant.ofEpochMilli(AlarmStore.focusEndsAt).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val side = min(maxWidth, maxHeight * 0.62f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TimeTimerDial(left, AlarmStore.focusTotalMs, Modifier.size(side).padding(8.dp))
            Spacer(Modifier.height(6.dp))
            val m = minutesLeft(left)
            BasicText(
                if (m <= 1) "under a minute" else "$m min left",
                Modifier.fillMaxWidth(), style = textStyle(26f, bold = true).copy(textAlign = TextAlign.Center), maxLines = 1
            )
            BasicText(
                phaseName() + " · ends $ends" + if (!AlarmStore.focusIsBreak && AlarmStore.focusSilence) " · phone quiet" else "",
                Modifier.fillMaxWidth().padding(top = 2.dp), style = textStyle(16f).copy(textAlign = TextAlign.Center), maxLines = 1
            )
        }
    }
}

const val EXTRA_STAY = "stay"

/** Opens the full-screen timer, which also shows over the lock screen. [stay]: only the timer, until left by hand. */
fun openFullScreenTimer(ctx: Context, stay: Boolean = false) {
    ctx.startActivity(Intent(ctx, FocusActivity::class.java).putExtra(EXTRA_STAY, stay).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * The timer on its own, Time Timer style: shown over the lock screen, keeping the screen on
 * until the timer ends and redrawing once a minute. With pomodoro on, it simply carries on
 * into the break and the next focus.
 */
class FocusActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        AlarmStore.load(this)
        val prefs = Prefs(this)
        stay = intent.getBooleanExtra(EXTRA_STAY, false) || AlarmStore.focusStay
        if (stay) enterStay()
        val sp = getSharedPreferences("twotone_focus", MODE_PRIVATE)
        setContent {
            LauncherTheme(this, prefs, 0) {
                var lightOff by remember { mutableStateOf(sp.getBoolean("lightOff", false)) }
                val running = AlarmStore.focusEndsAt > System.currentTimeMillis()
                val now = rememberMinuteClock(AlarmStore.focusEndsAt)
                val stillRunning = AlarmStore.focusEndsAt > now
                // In stay mode the screen is on the whole time, until you leave by hand.
                KeepScreenOn(stillRunning || stay)
                // Back does nothing in stay mode: leaving is a deliberate hold.
                androidx.activity.compose.BackHandler(enabled = stay) { }
                // On the Kompakt the page stays readable with the front light off.
                LaunchedEffect(lightOff, stillRunning) { setLight(!(lightOff && stillRunning)) }
                if (stay) {
                    StayPage(now, stillRunning, lightOff, onLight = { lightOff = !lightOff; sp.edit().putBoolean("lightOff", lightOff).apply() })
                } else PageColumn {
                    PageHeader("focus", { finish() })
                    if (stillRunning || running) {
                        FocusRunning(now, Modifier.weight(1f))
                        SolidRule()
                        ListRow(if (lightOff) "light: off while it runs" else "light: as the phone's", trailing = "change") {
                            lightOff = !lightOff; sp.edit().putBoolean("lightOff", lightOff).apply()
                        }
                        ListRow("stop", bold = true, trailing = "") { AlarmStore.stopFocus(this@FocusActivity); finish() }
                    } else {
                        Hint("The timer has ended.")
                        ListRow("start focus", bold = true, trailing = "") { AlarmStore.startFocus(this@FocusActivity, isBreak = false) }
                        ListRow(if (AlarmStore.nextBreakIsLong()) "take a long break" else "take a break", trailing = "") {
                            AlarmStore.startFocus(this@FocusActivity, isBreak = true)
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    ListRow("stay in focus", trailing = "only the timer ▸") { stay = true; enterStay(); recreate() }
                    ListRow("close", trailing = "the timer keeps going") { finish() }
                }
            }
        }
    }

    /**
     * Stay mode: the dial and nothing else. Holding anywhere brings up leave, stop and the
     * light for a few seconds; then it's only the dial again.
     */
    @Composable
    private fun StayPage(now: Long, running: Boolean, lightOff: Boolean, onLight: () -> Unit) {
        val p = LocalPalette.current
        var controls by remember { mutableStateOf(false) }
        LaunchedEffect(controls) { if (controls) { delay(8_000); controls = false } }
        Box(
            Modifier.fillMaxSize().background(p.paper)
                .press(onLongPress = { controls = true }) { if (controls) controls = false },
            contentAlignment = Alignment.Center
        ) {
            if (running) {
                TimeTimerDial(AlarmStore.focusEndsAt - now, AlarmStore.focusTotalMs, Modifier.fillMaxWidth().padding(28.dp))
            } else {
                // Between parts (pomodoro off): an empty dial until the next one starts.
                TimeTimerDial(0, 25 * 60_000L, Modifier.fillMaxWidth().padding(28.dp))
            }
            if (controls) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.paper)) {
                    SolidRule()
                    if (!running) {
                        ListRow("start focus", trailing = "") { AlarmStore.startFocus(this@FocusActivity, isBreak = false); controls = false }
                    } else {
                        ListRow("stop the timer", trailing = "") { AlarmStore.stopFocus(this@FocusActivity); controls = false }
                    }
                    ListRow(if (lightOff) "light: off while it runs" else "light: as the phone's", trailing = "change") { onLight() }
                    ListRow("hold to leave", bold = true, trailing = "", onLongPress = { leaveStay() }) { }
                }
            }
        }
    }

    private var stay = false

    // Already open (it's a single page) and asked to stay: switch to stay mode.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_STAY, false) && !stay) { enterStay(); recreate() }
    }

    /**
     * Only the timer: the bars are hidden, the phone is quiet, the screen stays on, and the app
     * is pinned where Android allows it (so other apps and notifications can't come up).
     */
    private fun enterStay() {
        AlarmStore.focusStay = true
        com.hmj.twotone.clock.Quiet.on(this)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        try { startLockTask() } catch (e: Exception) { }
    }

    private fun leaveStay() {
        AlarmStore.focusStay = false
        try { stopLockTask() } catch (e: Exception) { }
        // The quiet stays only while a focus part is running.
        if (!(AlarmStore.focusEndsAt > System.currentTimeMillis() && !AlarmStore.focusIsBreak)) com.hmj.twotone.clock.Quiet.off(this)
        finish()
    }

    private fun setLight(on: Boolean) {
        window.attributes = window.attributes.apply {
            screenBrightness = if (on) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
        }
    }
}
