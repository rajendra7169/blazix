package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Upcoming
import com.blazify.video.core.browse.countdownText
import com.blazify.video.core.browse.startLine
import com.blazify.video.core.browse.startText
import com.blazify.video.core.library.Reminder
import com.blazify.video.core.library.reminder
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberReminders
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.frame.twelveHourClock
import com.blazify.video.ui.frame.utcOffsetMinutes
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import kotlin.time.Clock

/**
 * A premiere or a live broadcast still to come, on its page: when it starts, counting down to it, and
 * Remind me, which asks for a notification at the start. Once it is time, Watch tries it again.
 */
@Composable
fun UpcomingCard(upcoming: Upcoming, onWatch: () -> Unit, modifier: Modifier = Modifier) {
    val services = services
    val store = services.reminders
    val set = rememberReminders().any { it.videoId == upcoming.videoId }
    val nowSeconds = rememberNowSeconds()
    val left = upcoming.startsAtSeconds - nowSeconds
    val colors = Blazix.colors
    Column(
        modifier.fillMaxWidth().clip(BlazixShapes.card).background(colors.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Calendar, null, tint = colors.accent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(upcoming.startLine(nowSeconds, utcOffsetMinutes(upcoming.startsAtSeconds), twelveHourClock()), style = Blazix.type.title)
                Text(if (left > 0) "Starts ${countdownText(left)}" else "Starting now", style = Blazix.type.caption)
            }
        }
        if (left > 0) {
            if (store != null) {
                ReminderButton(set) {
                    if (set) {
                        store.remove(upcoming.videoId)
                    } else {
                        services.askToNotify()
                        store.set(upcoming.reminder())
                    }
                }
            }
        } else {
            ReminderButton(set = false, label = "Watch", onClick = onWatch)
        }
    }
}

/** Remind me as a warm pill with a bell; once set, Reminder set, quieter, a tap taking it away. */
@Composable
private fun ReminderButton(set: Boolean, label: String? = null, onClick: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(if (set) colors.accent.copy(alpha = 0.16f) else colors.accent)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val ink = if (set) colors.accent else colors.onAccent
        Icon(
            when {
                label != null -> BlazixIcons.Play
                set -> BlazixIcons.Check
                else -> BlazixIcons.Bell
            },
            null,
            tint = ink,
            modifier = Modifier.size(18.dp),
        )
        Text(label ?: if (set) "Reminder set" else "Remind me", style = Blazix.type.label.copy(color = ink))
    }
}

/**
 * Reminders: the premieres and live broadcasts the person asked to be told about, soonest first, each
 * with when it starts and a countdown; a tap opens it, the cross takes the reminder away.
 */
@Composable
fun RemindersScreen(navigator: Navigator) {
    val services = services
    val store = services.reminders
    val all = rememberReminders()
    val nowSeconds = rememberNowSeconds()
    // Those started over an hour ago are gone from the list; they are let go of when the next is set.
    val shown = all.filter { it.startsAtSeconds >= nowSeconds - SHOWN_AFTER_START_S }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Reminders", { navigator.back() })
        if (shown.isEmpty()) {
            EmptyState(
                BlazixIcons.Bell,
                "No reminders",
                "Open a premiere or a live broadcast still to come and tap Remind me, to be told the moment it starts.",
            )
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(shown, key = { it.videoId }) { reminder ->
                    ReminderRow(reminder, nowSeconds, onOpen = { open(reminder, navigator) }, onRemove = { store?.remove(reminder.videoId) })
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(reminder: Reminder, nowSeconds: Long, onOpen: () -> Unit, onRemove: () -> Unit) {
    val left = reminder.startsAtSeconds - nowSeconds
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(reminder.picture, Modifier.width(132.dp), corner = if (left > 0) "UPCOMING" else "LIVE")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(reminder.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            reminder.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val start = startText(reminder.startsAtSeconds, nowSeconds, utcOffsetMinutes(reminder.startsAtSeconds), twelveHourClock())
            Text(
                "${if (reminder.premiere) "Premieres" else "Live"} $start · ${if (left > 0) countdownText(left) else "now"}",
                style = Blazix.type.caption.copy(color = Blazix.colors.accent),
                maxLines = 2,
            )
        }
        IconButton(BlazixIcons.Close, "Take this reminder away", onRemove)
    }
}

/** Opens the reminder's video, whose page says when it starts, or plays it once it has. */
private fun open(reminder: Reminder, navigator: Navigator) {
    val id = VideoId.of(reminder.videoId) ?: return
    navigator.open(
        Item.Video(
            id, reminder.title, reminder.channelName, reminder.channelId, null, null, null,
            listOfNotNull(reminder.picture?.let { Image(it, null, null) }), isLive = false, isShort = false, badges = emptyList(),
            upcomingSeconds = reminder.startsAtSeconds,
        ),
    )
}

/** The time now, in seconds since 1970, moving on every second while it is shown, for countdowns. */
@Composable
private fun rememberNowSeconds(): Long {
    var now by remember { mutableLongStateOf(nowSeconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000 - Clock.System.now().toEpochMilliseconds() % 1_000)
            now = nowSeconds()
        }
    }
    return now
}

private fun nowSeconds(): Long = Clock.System.now().epochSeconds

/** Reminders stay in the list for an hour after their start. */
private const val SHOWN_AFTER_START_S = 60 * 60L
