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

/** The running timer: only the dial, as large as the space allows. */
@Composable
fun FocusRunning(now: Long, modifier: Modifier = Modifier) {
    val left = AlarmStore.focusEndsAt - now
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = min(maxWidth, maxHeight)
        TimeTimerDial(left, AlarmStore.focusTotalMs, Modifier.size(side).padding(10.dp))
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
private const val HOLD_TO_LEAVE_MS = 5_000L
/** The lowest front light Android allows a window (0 can mean "off" on some phones). */
private const val MIN_LIGHT = 0.01f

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
        if (stay) enterStay() else hideBars()
        // Held until back is held for 5 seconds: home comes straight back here, and the phone is
        // pinned to this page where Android allows it (no home, no recents, no top bar).
        AlarmStore.setClockHeld(this, true)
        pin()
        // The front light at its lowest the whole time this page is up.
        window.attributes = window.attributes.apply { screenBrightness = MIN_LIGHT }
        setContent {
            LauncherTheme(this, prefs, 0) {
                val now = rememberMinuteClock(AlarmStore.focusEndsAt)
                val running = AlarmStore.focusEndsAt > now
                // The screen stays on until you leave.
                KeepScreenOn(true)
                // A short press of back does nothing: leaving takes holding it for 5 seconds.
                androidx.activity.compose.BackHandler { }
                // The dial and nothing else.
                Box(Modifier.fillMaxSize().background(LocalPalette.current.paper), contentAlignment = Alignment.Center) {
                    TimeTimerDial(
                        if (running) AlarmStore.focusEndsAt - now else 0,
                        if (running) AlarmStore.focusTotalMs else 25 * 60_000L,
                        Modifier.fillMaxWidth().padding(28.dp)
                    )
                    if (pinHint) {
                        LaunchedEffect(Unit) { delay(20_000); pinHint = false }
                        BasicText(
                            "to block home and the top bar, turn on app pinning in Android's settings (security)",
                            Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 70.dp),
                            style = textStyle(13f).copy(textAlign = TextAlign.Center)
                        )
                    }
                }
            }
        }
    }

    // Holding back for 5 seconds is the way out. A tap does nothing.
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val leave = Runnable { leaveStay() }
    private var backDown = false

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                android.view.KeyEvent.ACTION_DOWN -> if (!backDown) {
                    backDown = true
                    handler.postDelayed(leave, HOLD_TO_LEAVE_MS)
                }
                android.view.KeyEvent.ACTION_UP -> {
                    backDown = false
                    handler.removeCallbacks(leave)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        handler.removeCallbacks(leave)
        super.onDestroy()
    }

    private var stay = false
    private var pinHint by mutableStateOf(false)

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
        hideBars()
    }

    private fun pin() {
        try { startLockTask() } catch (e: Exception) { }
        // If the phone didn't pin the page, say once how to let it (Android asks for this).
        handler.postDelayed({
            val am = getSystemService(android.app.ActivityManager::class.java)
            if (am != null && am.lockTaskModeState == android.app.ActivityManager.LOCK_TASK_MODE_NONE && !isFinishing) {
                pinHint = true
            }
        }, 1500)
    }

    /** Android's status and navigation bars out of the way: only the dial shows. */
    private fun hideBars() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            // The status bar goes; the navigation bar stays, since its back button is the way out.
            hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun leaveStay() {
        if (isFinishing) return
        AlarmStore.setClockHeld(this, false)
        AlarmStore.focusStay = false
        try { stopLockTask() } catch (e: Exception) { }
        // The quiet stays only while a focus part is running.
        if (!(AlarmStore.focusEndsAt > System.currentTimeMillis() && !AlarmStore.focusIsBreak)) com.hmj.twotone.clock.Quiet.off(this)
        finish()
    }

}
