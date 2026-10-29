package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.blazify.video.ui.blocks.ConfirmDialog
import kotlinx.coroutines.delay

/** Today's number, counted in days from the first of January 1970 in the person's own time. */
internal expect fun localDay(): Long

/** The hour of the day where the person is, from 0 to 23. */
internal expect fun localHour(): Int

/** The day [millis] fell on, counted as [localDay] counts, in the person's own time. */
internal expect fun localDayOf(millis: Long): Long

/** Why watching was paused to ask the person something. */
private enum class Pause { Break, Shorts, Bedtime }

/**
 * Counts the time spent watching, by day and by hour, whatever is playing:
 * videos, short videos, the popup player. Previews in feeds play silently and
 * don't count. Short videos are counted apart as well, for their own limit.
 *
 * Three things the person can ask for pause playing once and ask whether to go
 * on: a break after so many minutes, a daily limit on short videos, and
 * bedtime. Each asks once; going on means it won't ask again until the next
 * break, the next day, or the next night.
 */
@Composable
internal fun WatchTime(navigator: Navigator) {
    val services = services
    var sinceBreak by remember { mutableStateOf(0L) }
    var asking by remember { mutableStateOf<Pause?>(null) }
    var shortsAskedOn by remember { mutableStateOf(-1L) }
    var bedtimeAskedOn by remember { mutableStateOf(-1L) }

    fun shortPlaying(): Boolean {
        val now = services.playback.state.value
        return navigator.shortPlaying != null && navigator.shortPlaying == now.id && navigator.player.video == null
    }
    fun pauseFor(reason: Pause) {
        services.playback.pause()
        asking = reason
    }
    // Over today's limit already, a short stops as it starts, rather than half a minute in.
    fun checkShorts() {
        val limit = services.preferences.current.shortsLimitMinutes
        val today = localDay()
        if (limit > 0 && shortsAskedOn != today && shortPlaying() && services.library.current.shortsOn(today) >= limit * 60L) {
            shortsAskedOn = today
            pauseFor(Pause.Shorts)
        }
    }
    LaunchedEffect(navigator.shortPlaying) {
        // The short has to have started for its pause to stick.
        delay(SHORT_SETTLE_MS)
        checkShorts()
    }
    LaunchedEffect(services) {
        while (true) {
            delay(TICK_SECONDS * 1000)
            val now = services.playback.state.value
            if (!now.playing || now.muted) continue
            val day = localDay()
            val hour = localHour()
            services.library.countWatching(day, hour, TICK_SECONDS, short = shortPlaying())
            sinceBreak += TICK_SECONDS
            val prefs = services.preferences.current
            val night = nightOf(day, hour, prefs.bedtime)
            when {
                prefs.breakMinutes > 0 && sinceBreak >= prefs.breakMinutes * 60L -> {
                    sinceBreak = 0
                    pauseFor(Pause.Break)
                }
                night != null && bedtimeAskedOn != night -> {
                    bedtimeAskedOn = night
                    pauseFor(Pause.Bedtime)
                }
                else -> checkShorts()
            }
        }
    }
    asking?.let { reason ->
        val prefs = services.preferences.current
        val goOn = {
            asking = null
            services.playback.play()
        }
        when (reason) {
            Pause.Break -> ConfirmDialog(
                "Time for a break?",
                "You've been watching for ${prefs.breakMinutes} minutes. The video is paused for now.",
                "Keep watching",
                onConfirm = goOn,
                onDismiss = { asking = null },
                dismiss = "Take a break",
            )
            Pause.Shorts -> ConfirmDialog(
                "That's today's short videos",
                "You've watched ${watchedText(services.library.current.shortsOn(localDay()))} of short videos today, your limit of ${prefs.shortsLimitMinutes} min. " +
                    "Longer videos aren't counted.",
                "Keep watching",
                onConfirm = goOn,
                onDismiss = { asking = null },
                dismiss = "Done for today",
            )
            Pause.Bedtime -> ConfirmDialog(
                "It's bedtime",
                "It's past ${hourText(prefs.bedtime)}, the time you asked to be reminded. The video is paused, so you can get some rest.",
                "Keep watching",
                onConfirm = goOn,
                onDismiss = { asking = null },
                dismiss = "Good night",
            )
        }
    }
}

/**
 * The night that [hour] of [day] belongs to, as the day it began on, when it is
 * after [bedtime] and before morning; null outside it or with bedtime off.
 * Bedtime at 23:00 covers 23:00 to 05:00, and the hours after midnight count as
 * the night before.
 */
internal fun nightOf(day: Long, hour: Int, bedtime: Int): Long? {
    if (bedtime < 0) return null
    val evening = bedtime >= MORNING_HOUR
    return when {
        evening && hour >= bedtime -> day
        hour < MORNING_HOUR && (evening || hour >= bedtime) -> day - 1
        else -> null
    }
}

/** An hour of the day as a clock shows it, such as "22:00". */
fun hourText(hour: Int): String = "${hour.toString().padStart(2, '0')}:00"

/** How often watching is counted, in seconds. */
private const val TICK_SECONDS = 30L

/** How long a short is given to start before the daily limit pauses it. */
private const val SHORT_SETTLE_MS = 1500L

/** Bedtime lasts until this hour of the morning. */
private const val MORNING_HOUR = 5

/** A length of time watched, such as "1 h 5 min" or "40 min". */
fun watchedText(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "under a minute"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
