package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.LocalRowPictureShare
import com.blazify.video.ui.blocks.ShortTile
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.localDay
import com.blazify.video.ui.frame.localDayOf
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * History on a computer, as the service's site lays it out: "Watch history" large, the videos under it by the day
 * they were watched, Today, Yesterday, the weekday or the date, each with its menu and a cross to take it out; and
 * down the right, the search, clearing it all, pausing it, and videos or short videos.
 */
@Composable
internal fun WideHistory(navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val prefs = rememberPreferences()
    val state = rememberKept("list") { LazyListState() }
    var typed by rememberKept("typed") { mutableStateOf("") }
    var shortsShown by rememberKept("shorts") { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val all = library.history
    val shortCount = all.count { it.isShort }
    val words = typed.trim()
    val shown = all.filter { it.isShort == shortsShown }
        .filter { words.isEmpty() || it.title.contains(words, ignoreCase = true) || it.channelName?.contains(words, ignoreCase = true) == true }
    val today = localDay()
    // In the order watched, newest first, gathered by day.
    val days = shown.groupBy { localDayOf(it.at) }

    if (clearing) {
        ConfirmDialog(
            "Clear all watch history?",
            "Every video and short video you watched goes from this list. What you were recommended for them goes too.",
            "Clear watch history",
            onConfirm = {
                services.library.clearHistory()
                services.engine.originalTitles.clear()
                clearing = false
            },
            onDismiss = { clearing = false },
        )
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        CompositionLocalProvider(LocalRowPictureShare provides HISTORY_PICTURE_SHARE) {
            LazyColumn(
                Modifier.weight(1f).widthIn(max = HISTORY_LIST).fillMaxHeight(),
                state = state,
                contentPadding = PaddingValues(top = 24.dp, bottom = footRoom(40.dp)),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item("title") { Text("Watch history", style = Blazix.type.display.copy(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold)) }
                when {
                    all.isEmpty() -> item("empty") {
                        EmptyState(BlazixIcons.History, if (prefs.pauseHistory) "Watch history is paused" else "Nothing watched yet", "Videos you watch show here, newest first.")
                    }
                    shown.isEmpty() -> item("none") { EmptyState(BlazixIcons.Search, "Nothing here matches", "Try other words.") }
                    else -> days.forEach { (day, watched) ->
                        item("day:$day") { Text(dayName(day, today), style = Blazix.type.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 12.dp)) }
                        if (shortsShown) {
                            // Short videos stand upright, five to a row; each opens in the short-video player.
                            items(watched.mapNotNull { it.toItem() }.chunked(SHORTS_PER_ROW), key = { row -> "shorts:$day:" + row.first().id.value }) { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { short -> ShortTile(short, { navigator.open(short) }, Modifier.weight(1f), fill = true) }
                                    repeat(SHORTS_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
                                }
                            }
                        } else {
                            items(watched, key = { "$day:${it.id}" }) { saved -> HistoryRow(saved, navigator) }
                        }
                    }
                }
            }
        }
        Column(Modifier.width(HISTORY_SIDE).padding(top = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HistorySearch(typed) { typed = it }
            Spacer(Modifier.height(16.dp))
            if (shortCount > 0) {
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Videos · ${all.size - shortCount}", !shortsShown, { shortsShown = false })
                    Chip("Shorts · $shortCount", shortsShown, { shortsShown = true })
                }
            }
            SideAction(BlazixIcons.Trash, "Clear all watch history", enabled = all.isNotEmpty()) { clearing = true }
            SideAction(if (prefs.pauseHistory) BlazixIcons.Play else BlazixIcons.Pause, if (prefs.pauseHistory) "Turn on watch history" else "Pause watch history") {
                services.preferences.update { it.copy(pauseHistory = !it.pauseHistory) }
            }
            SideAction(BlazixIcons.Settings, "Manage all history") { navigator.open(Screen.SettingsPage("privacy")) }
        }
    }
}

@Composable
private fun HistoryRow(saved: SavedVideo, navigator: Navigator) {
    val services = services
    val video = saved.toItem() ?: return
    VideoRow(video, { navigator.open(video) }, removeLabel = "Remove from watch history", onRemove = { services.library.removeFromHistory(saved.id) })
}

/** The search down the right, a line under the words as on the service's site, lit while typed in. */
@Composable
private fun HistorySearch(text: String, onChange: (String) -> Unit) {
    val focus = remember { MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.height(40.dp)) {
            Icon(BlazixIcons.Search, null, tint = Blazix.colors.text, modifier = Modifier.size(22.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text("Search watch history", style = Blazix.type.body.copy(color = Blazix.colors.faint), maxLines = 1)
                BasicTextField(
                    text,
                    onChange,
                    singleLine = true,
                    textStyle = Blazix.type.body.copy(color = Blazix.colors.text),
                    cursorBrush = SolidColor(Blazix.colors.accent),
                    interactionSource = focus,
                    modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
                )
            }
            if (text.isNotEmpty()) {
                Icon(BlazixIcons.Close, "Clear the search", tint = Blazix.colors.text, modifier = Modifier.size(20.dp).clip(BlazixShapes.pill).clickable { onChange("") })
            }
        }
        Box(Modifier.fillMaxWidth().height(if (focused) 2.dp else 1.dp).background(if (focused) Blazix.colors.text else Blazix.colors.line))
    }
}

/** One of the actions down the right: an icon and its words, lit under the pointer. */
@Composable
private fun SideAction(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit && enabled) Blazix.colors.surface else Blazix.colors.ground, tween(120))
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(BlazixShapes.pill).background(fill).hoverable(hover)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val ink = if (enabled) Blazix.colors.text else Blazix.colors.faint
        Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))
        Text(label, style = Blazix.type.label.copy(color = ink, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** A day's heading: Today, Yesterday, the weekday within the week, then the date, with the year when it isn't this one. */
internal fun dayName(day: Long, today: Long): String = when (val ago = today - day) {
    0L -> "Today"
    1L -> "Yesterday"
    in 2L..6L -> WEEKDAYS[(day + 3).mod(7L).toInt()]
    else -> {
        val (year, month, date) = civil(day)
        val (thisYear, _, _) = civil(today)
        if (year == thisYear) "${MONTHS[month - 1]} $date" else "${MONTHS[month - 1]} $date, $year"
    }
}

/** The year, month and day of the month of a day counted from the first of January 1970. */
private fun civil(epochDay: Long): Triple<Int, Int, Int> {
    // Howard Hinnant's days-to-civil.
    val z = epochDay + 719468
    val era = z.floorDiv(146097L)
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    return Triple(y, m, d)
}

private val WEEKDAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private const val HISTORY_PICTURE_SHARE = 0.29f
private const val SHORTS_PER_ROW = 5
private val HISTORY_LIST = 856.dp
private val HISTORY_SIDE = 340.dp
