package com.hmj.twotone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * The one clock every page reads. MainActivity moves it on, once a minute while Two Tone is on
 * screen. Clocks, the status bar and the calendar then change in the same frame, so an E-ink
 * screen updates once a minute instead of once for each of them.
 */
object Minute {
    /** The time, in whole minutes. */
    var now: LocalDateTime by mutableStateOf(read())
        private set

    /** The same, but moved on only every five minutes, for pages that don't show the time. */
    var five: LocalDateTime by mutableStateOf(now)
        private set

    private fun read() = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

    /** Reads the clock. [all] also moves [five] on (when the launcher comes back). */
    fun update(all: Boolean) {
        now = read()
        if (all || now.minute % 5 == 0) five = now
    }

    /** How long until just after the next whole minute. */
    fun untilNext(): Long = 60_000L - System.currentTimeMillis() % 60_000L + 50L
}
