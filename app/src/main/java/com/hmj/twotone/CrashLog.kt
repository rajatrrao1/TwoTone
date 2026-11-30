package com.hmj.twotone

import android.content.Context
import android.os.Looper
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the last error, so it can be shown (and sent to whoever is fixing it) instead of
 * vanishing. An error on a background thread (the map's drawing threads, say) is kept and
 * that thread stops, but the app stays open: Two Tone is the home screen, and a home screen
 * that keeps crashing and restarting slows the whole phone down.
 */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last-error.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Keeper) return
        Thread.setDefaultUncaughtExceptionHandler(Keeper(app, previous))
    }

    private class Keeper(val app: Context, val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            record(app, t.name, e)
            if (t === Looper.getMainLooper().thread) previous?.uncaughtException(t, e)
        }
    }

    fun record(ctx: Context, where: String, e: Throwable) {
        try {
            val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
            val text = "Two Tone error, ${java.time.LocalDateTime.now().withNano(0)} (thread: $where)\n" + sw.toString().take(6000)
            file(ctx).writeText(text)
        } catch (x: Exception) { }
    }

    fun read(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()
    fun clear(ctx: Context) { file(ctx).delete() }
}
