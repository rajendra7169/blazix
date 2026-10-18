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

/**
 * Counts the time spent watching, by day, whatever is playing: videos, short
 * videos, the popup player. Previews in feeds play silently and don't count.
 * When the person asked for a break after so many minutes, playing pauses once
 * they are reached and asks whether to go on.
 */
@Composable
internal fun WatchTime() {
    val services = services
    var sinceBreak by remember { mutableStateOf(0L) }
    var breakDue by remember { mutableStateOf(false) }
    LaunchedEffect(services) {
        while (true) {
            delay(TICK_SECONDS * 1000)
            val now = services.playback.state.value
            if (!now.playing || now.muted) continue
            services.library.addWatchTime(localDay(), TICK_SECONDS)
            sinceBreak += TICK_SECONDS
            val limit = services.preferences.current.breakMinutes
            if (limit > 0 && sinceBreak >= limit * 60L) {
                services.playback.pause()
                breakDue = true
                sinceBreak = 0
            }
        }
    }
    if (breakDue) {
        val minutes = services.preferences.current.breakMinutes
        ConfirmDialog(
            "Time for a break?",
            "You've been watching for $minutes minutes. The video is paused for now.",
            "Keep watching",
            onConfirm = {
                breakDue = false
                services.playback.play()
            },
            onDismiss = { breakDue = false },
        )
    }
}

/** How often watching is counted, in seconds. */
private const val TICK_SECONDS = 30L

/** A length of time watched, such as "1 h 5 min" or "40 min". */
fun watchedText(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "under a minute"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
