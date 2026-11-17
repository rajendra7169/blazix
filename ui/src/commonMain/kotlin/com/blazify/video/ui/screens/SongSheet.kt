package com.blazify.video.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.SearchFilter
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.music.SongAnswer
import com.blazify.video.core.music.SongOutcome
import com.blazify.video.core.music.songVideo
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/** Where the sheet behind the search field's microphone has got to. */
private sealed interface SongStage {
    data object Choosing : SongStage
    data object Listening : SongStage
    data class Answered(val answer: SongAnswer) : SongStage
}

/**
 * What the microphone in the search field offers: naming the song playing nearby, or searching by voice. A song
 * that is named can be played at once or searched for. Where the platform can't name songs, that choice shows as
 * not available here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongSheet(navigator: Navigator, onSearch: (String) -> Unit, onClose: () -> Unit) {
    val services = services
    var stage by remember { mutableStateOf<SongStage>(SongStage.Choosing) }
    // Each try counts up, so Try again listens afresh.
    var tries by remember { mutableIntStateOf(0) }
    val identify = services.identifySong
    LaunchedEffect(tries) {
        if (tries == 0 || identify == null) return@LaunchedEffect
        stage = SongStage.Listening
        stage = SongStage.Answered(identify())
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val now = stage) {
                SongStage.Choosing -> {
                    Text("Search with sound", style = Blazix.type.heading)
                    SongChoice(
                        BlazixIcons.Music,
                        "Identify a song",
                        if (identify != null) "Name the song playing around you" else "Not available on this device",
                        enabled = identify != null,
                    ) { tries++ }
                    services.listen?.let { listen ->
                        SongChoice(BlazixIcons.Mic, "Search by voice", "Say what you're looking for") {
                            onClose()
                            listen(onSearch)
                        }
                    }
                }
                SongStage.Listening -> Listening(onCancel = onClose)
                is SongStage.Answered -> Answered(now.answer, navigator, onSearch, onClose, onAgain = { tries++ })
            }
        }
    }
}

/** One of the sheet's two choices: its icon on a soft round patch, what it does, and a line about it. */
@Composable
private fun SongChoice(icon: ImageVector, title: String, help: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(colors.raised)
            .clickable(interactionSource = press, indication = null, enabled = enabled, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title)
            Text(help, style = Blazix.type.caption)
        }
    }
}

/** Listening: the note in a circle with rings going out from it, as long as the microphone is open. */
@Composable
private fun Listening(onCancel: () -> Unit) {
    val colors = Blazix.colors
    val moving = Blazix.appearance.motion != MotionLevel.Off
    val rings = rememberInfiniteTransition(label = "rings")
    val grow by rings.animateFloat(0f, 1f, infiniteRepeatable(tween(RING_MS, easing = LinearEasing), RepeatMode.Restart), label = "grow")
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(160.dp), contentAlignment = Alignment.Center) {
            if (moving) {
                // Two rings half a beat apart, each fading as it widens.
                listOf(grow, (grow + 0.5f) % 1f).forEach { ring ->
                    Box(Modifier.size(96.dp).scale(1f + ring * 0.66f).alpha(1f - ring).clip(CircleShape).background(colors.accent.copy(alpha = 0.22f)))
                }
            }
            Box(Modifier.size(96.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Music, null, tint = colors.onAccent, modifier = Modifier.size(44.dp))
            }
        }
        Text("Listening…", style = Blazix.type.heading)
        Text("Hold the phone near the music", style = Blazix.type.caption)
        TextPill("Cancel", onCancel)
    }
}

/** What the listening came to: the song, with Play and Search, or why there is none, with Try again. */
@Composable
private fun Answered(answer: SongAnswer, navigator: Navigator, onSearch: (String) -> Unit, onClose: () -> Unit, onAgain: () -> Unit) {
    val colors = Blazix.colors
    val services = services
    val scope = rememberCoroutineScope()
    var finding by remember { mutableStateOf(false) }
    val song = answer.song
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (answer.outcome == SongOutcome.Found && song != null) {
            Box(Modifier.size(160.dp).clip(RoundedCornerShape(20.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Music, null, tint = colors.faint, modifier = Modifier.size(48.dp))
                song.picture?.let { AsyncImage(it, null, Modifier.size(160.dp), contentScale = ContentScale.Crop) }
            }
            Text(song.title, style = Blazix.type.heading, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (song.artist.isNotBlank()) Text(song.artist, style = Blazix.type.body.copy(color = colors.muted), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextPill("Search", onClick = {
                    onClose()
                    onSearch(song.searchWords)
                })
                PrimaryButton(if (finding) "Finding it…" else "Play", onClick = {
                    if (finding) return@PrimaryButton
                    finding = true
                    scope.launch {
                        // The first ordinary video the search finds for it; with none, the search itself.
                        val video = runCatching { services.engine.search.first(song.searchWords, SearchFilter.Videos) }.getOrNull()?.items?.let(::songVideo)
                        onClose()
                        if (video != null) navigator.open(video) else onSearch(song.searchWords)
                    }
                })
            }
            TextPill("Try again", onAgain, quiet = true)
        } else {
            val (title, help) = when (answer.outcome) {
                SongOutcome.Unheard -> "The microphone is off" to "Allow Blazix to use the microphone in the phone's settings, then try again."
                SongOutcome.Unreachable -> "Couldn't look it up" to "Check the connection and try again."
                else -> "No match" to "Couldn't make out the song. Try again closer to the music."
            }
            Box(Modifier.size(96.dp).clip(CircleShape).background(colors.raised), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Music, null, tint = colors.muted, modifier = Modifier.size(40.dp))
            }
            Text(title, style = Blazix.type.heading, textAlign = TextAlign.Center)
            Text(help, style = Blazix.type.caption, textAlign = TextAlign.Center)
            Box(Modifier.padding(top = 6.dp)) { PrimaryButton("Try again", onAgain) }
        }
    }
}

/** A lighter pill than the main button, for the second choice: an outline, or no outline when [quiet]. */
@Composable
private fun TextPill(label: String, onClick: () -> Unit, quiet: Boolean = false) {
    val press = rememberPress()
    Box(
        Modifier
            .height(44.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .then(if (quiet) Modifier else Modifier.border(1.dp, Blazix.colors.line, BlazixShapes.pill))
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Blazix.type.label.copy(color = if (quiet) Blazix.colors.muted else Blazix.colors.text))
    }
}

/** How long one ring takes to widen and fade while listening. */
private const val RING_MS = 1600
