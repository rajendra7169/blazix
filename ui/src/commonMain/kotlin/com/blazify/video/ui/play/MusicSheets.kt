package com.blazify.video.ui.play

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.DownloadSheet
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.songsText
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * The sleep timer as the music player shows it: a big readout of the time chosen, a slider and
 * quick chips, End of song, a count of songs to stop after, and Cancel and Start; while a timer
 * runs, the time or the songs left counting down, with End and Reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepTimerSheet(sheet: PlayerSheet, onClose: () -> Unit) {
    val colors = Blazix.colors
    val accent = colors.accent
    var minutes by remember { mutableFloatStateOf(sheet.sleep.minutes?.toFloat() ?: 30f) }
    var songs by remember { mutableIntStateOf(1) }
    // What Start sets: the minutes, or, once the count of songs is touched, that many songs.
    var bySongs by remember { mutableStateOf(false) }
    val running = sheet.sleep != SleepTimer.Off
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(BlazixIcons.Moon, null, tint = accent, modifier = Modifier.size(28.dp))
                Text("Stop the music after", style = Blazix.type.heading)
            }
            if (!running) {
                val chosen = minutes.roundToInt()
                Readout(if (bySongs) songsText(songs) else clockText(chosen * 60_000L))
                Slider(
                    value = minutes,
                    onValueChange = {
                        minutes = it
                        bySongs = false
                    },
                    valueRange = 5f..120f,
                    steps = (120 - 5) / 5 - 1,
                    modifier = Modifier.pointingHand(),
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = colors.raised, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { each ->
                        val picked = !bySongs && chosen == each
                        Text(
                            "${each}m",
                            style = Blazix.type.label.copy(fontWeight = FontWeight.Bold, color = if (picked) colors.onAccent else colors.text),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (picked) accent else colors.raised).clickable {
                                minutes = each.toFloat()
                                bySongs = false
                            }.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
                // End of song on the left; on the right, how many songs to stop after, one more or one fewer a tap.
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("End of song", filled = false, modifier = Modifier.weight(1f)) {
                        sheet.startSleep(SleepTimer(null, true))
                        onClose()
                    }
                    SongCount(songs, lit = bySongs, modifier = Modifier.weight(1f), onCount = {
                        songs = it
                        bySongs = true
                    })
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("CANCEL", filled = false, modifier = Modifier.weight(1f), onClick = onClose)
                    Pill("START", filled = true, modifier = Modifier.weight(1f)) {
                        sheet.startSleep(if (bySongs) SleepTimer(null, false, songs = songs) else SleepTimer(chosen, false))
                        onClose()
                    }
                }
            } else {
                // The time left, counting down each second.
                val left by produceState(sheet.sleepLeftMs(), sheet.sleepStarts) {
                    while (true) {
                        value = sheet.sleepLeftMs()
                        delay(1000)
                    }
                }
                Readout(
                    when {
                        sheet.sleep.atEnd -> "End of song"
                        sheet.sleep.songs != null -> songsText(sheet.sleep.songs ?: 1)
                        else -> clockText(left ?: 0)
                    },
                )
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("END", filled = false, modifier = Modifier.weight(1f)) {
                        sheet.startSleep(SleepTimer.Off)
                        onClose()
                    }
                    // Reset stops the running timer and goes back to choosing.
                    Pill("RESET", filled = true, modifier = Modifier.weight(1f)) { sheet.startSleep(SleepTimer.Off) }
                }
            }
        }
    }
}

/** How many songs to stop after, in an outlined pill with a minus and a plus, filled faintly while it is what Start sets. */
@Composable
private fun SongCount(count: Int, lit: Boolean, modifier: Modifier = Modifier, onCount: (Int) -> Unit) {
    val accent = Blazix.colors.accent
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier.height(46.dp).clip(shape).background(if (lit) accent.copy(alpha = 0.15f) else Color.Transparent).border(2.dp, accent, shape).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onCount((count - 1).coerceAtLeast(1)) }, contentAlignment = Alignment.Center) {
            Icon(BlazixIcons.Minus, "One song fewer", tint = accent, modifier = Modifier.size(18.dp))
        }
        Text(
            songsText(count),
            style = Blazix.type.label.copy(fontWeight = FontWeight.Bold, color = accent),
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onCount(count) }.padding(vertical = 8.dp),
        )
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onCount((count + 1).coerceAtMost(MOST_SONGS)) }, contentAlignment = Alignment.Center) {
            Icon(BlazixIcons.Plus, "One song more", tint = accent, modifier = Modifier.size(18.dp))
        }
    }
}

/** The most songs the sleep timer counts. */
private const val MOST_SONGS = 50

@Composable
private fun Readout(text: String) {
    Text(text, style = Blazix.type.display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
}

/** A rounded button the height of a thumb: filled in the accent, or outlined in it. */
@Composable
private fun Pill(label: String, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = Blazix.colors.accent
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .height(46.dp)
            .clip(shape)
            .then(if (filled) Modifier.background(accent) else Modifier.border(2.dp, accent, shape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Blazix.type.label.copy(fontWeight = FontWeight.Bold, color = if (filled) Blazix.colors.onAccent else Blazix.colors.text))
    }
}

/** 1800000 as "00:30:00". */
private fun clockText(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return "${two(seconds / 3600)}:${two((seconds % 3600) / 60)}:${two(seconds % 60)}"
}

/**
 * The song's own menu, from the player's three dots: keep it in a playlist, download it,
 * go to the artist, share it, change the speed, and every other player setting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicMenuSheet(video: Item.Video, sheet: PlayerSheet, navigator: Navigator, onSettings: () -> Unit, onClose: () -> Unit) {
    val services = services
    val playback = services.playback
    val state by playback.state.collectAsState()
    var saving by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    if (saving) SaveSheet(SavedVideo.from(video), onDismiss = { saving = false; onClose() })
    if (downloading) DownloadSheet(video, onClose = { downloading = false; onClose() })
    if (saving || downloading) return
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Thumbnail(video.picture, Modifier.width(56.dp).aspectRatio(1f), shape = BlazixShapes.small)
                Column(Modifier.weight(1f)) {
                    Text(video.title, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    video.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            MenuRow(BlazixIcons.Save, "Save to a playlist") { saving = true }
            MenuRow(BlazixIcons.Offline, "Download") { downloading = true }
            video.channelId?.let { artist ->
                MenuRow(BlazixIcons.Person, "Go to the artist") {
                    onClose()
                    sheet.minimize()
                    navigator.open(Screen.MusicArtist(artist, video.channelName))
                }
            }
            MenuRow(BlazixIcons.Share, "Share") {
                services.share("https://music.youtube.com/watch?v=${video.id.value}")
                onClose()
            }
            // The speed, picked here at once.
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(BlazixIcons.Speed, null, tint = Blazix.colors.text, modifier = Modifier.size(22.dp))
                Text("Speed", style = Blazix.type.body, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(start = 58.dp, end = 20.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1f, 1.25f, 1.5f).forEach { speed ->
                    val picked = state.speed == speed
                    Text(
                        if (speed == 1f) "Normal" else "$speed×",
                        style = Blazix.type.label.copy(color = if (picked) Blazix.colors.onAccent else Blazix.colors.text),
                        modifier = Modifier.clip(BlazixShapes.pill).background(if (picked) Blazix.colors.accent else Blazix.colors.raised).clickable { playback.setSpeed(speed) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            MenuRow(BlazixIcons.Settings, "More settings", "Quality, captions, stats and more") {
                onClose()
                onSettings()
            }
            state.durationMs.takeIf { it > 0 }?.let { length ->
                Text("${durationText(state.positionMs / 1000)} of ${durationText(length / 1000)}", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, help: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = Blazix.colors.text, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Blazix.type.body)
            help?.let { Text(it, style = Blazix.type.caption) }
        }
    }
}
