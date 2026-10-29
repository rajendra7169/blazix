package com.blazify.video.ui.play

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.pointingHand
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/**
 * On-the-go mode, as the service's paid plan has it: for listening while walking, running or doing
 * something else, with buttons big enough to hit without looking. Only the sound plays, to save data
 * and battery; the video's picture stays faintly behind the title so it's clear what is playing.
 */
@Composable
fun OnTheGo(
    state: PlayerState,
    video: Item.Video,
    playback: Playback,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val colors = Blazix.colors
    Box(Modifier.fillMaxSize().background(colors.ground).pointerInput(Unit) { detectTapGestures { } }) {
        // The wide picture, which has no black bands above and below it as the taller sizes do.
        AsyncImage("https://i.ytimg.com/vi/${video.id.value}/mqdefault.jpg", null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.22f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, colors.ground.copy(alpha = 0.92f), colors.ground))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("On the go", style = Blazix.type.label.copy(color = colors.accent), modifier = Modifier.weight(1f))
                IconButton(BlazixIcons.Close, "Leave on-the-go mode", onClose)
            }
            Spacer(Modifier.weight(1f))
            Text(video.title, style = Blazix.type.heading.copy(fontSize = 28.sp, lineHeight = 34.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            video.channelName?.let { Text(it, style = Blazix.type.body.copy(color = colors.muted, fontSize = 18.sp), maxLines = 1, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(28.dp))
            if (state.durationMs > 0 && !state.live) {
                var dragged by remember { mutableStateOf<Float?>(null) }
                Slider(
                    value = dragged ?: (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f),
                    onValueChange = { dragged = it },
                    onValueChangeFinished = {
                        dragged?.let { playback.seekTo((it * state.durationMs).toLong()) }
                        dragged = null
                    },
                    modifier = Modifier.pointingHand(),
                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.raised),
                )
                Row {
                    Text(durationText(((dragged?.times(state.durationMs))?.toLong() ?: state.positionMs) / 1000), style = Blazix.type.label.copy(color = colors.muted), modifier = Modifier.weight(1f))
                    Text(durationText(state.durationMs / 1000), style = Blazix.type.label.copy(color = colors.muted))
                }
            }
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Jump("−10", "Back 10 seconds") { playback.seekTo((state.positionMs - JUMP_MS).coerceAtLeast(0)) }
                Box(
                    Modifier.size(PLAY_SIZE).clip(CircleShape).background(colors.accent)
                        .clickable(onClickLabel = if (state.playing) "Pause" else "Play", role = Role.Button) { playback.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(Modifier.size(52.dp), color = colors.onAccent, strokeWidth = 4.dp)
                    } else {
                        Icon(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", tint = colors.onAccent, modifier = Modifier.size(56.dp))
                    }
                }
                Jump("+10", "Forward 10 seconds") {
                    playback.seekTo((state.positionMs + JUMP_MS).let { if (state.durationMs > 0) it.coerceAtMost(state.durationMs) else it })
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Wide(BlazixIcons.Previous, "Previous", onPrevious)
                Wide(BlazixIcons.Next, "Next", onNext)
            }
            Spacer(Modifier.weight(1f))
            Text("Sound only, to save data and battery", style = Blazix.type.caption, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A big round button that jumps by ten seconds. */
@Composable
private fun Jump(words: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(JUMP_SIZE).clip(CircleShape).background(Blazix.colors.raised).semantics(mergeDescendants = true) { contentDescription = label }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(words, style = Blazix.type.title.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold))
    }
}

/** Half the width of the screen, for Previous and Next. */
@Composable
private fun RowScope.Wide(icon: ImageVector, label: String, onClick: (() -> Unit)?) {
    val on = onClick != null
    Row(
        Modifier.weight(1f).height(64.dp).clip(CircleShape).background(Blazix.colors.raised.copy(alpha = if (on) 1f else 0.4f))
            .clickable(enabled = on, role = Role.Button) { onClick?.invoke() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Blazix.colors.text.copy(alpha = if (on) 1f else 0.4f), modifier = Modifier.size(26.dp))
        Text(label, style = Blazix.type.title.copy(fontSize = 18.sp, color = Blazix.colors.text.copy(alpha = if (on) 1f else 0.4f)), modifier = Modifier.padding(start = 10.dp))
    }
}

private const val JUMP_MS = 10_000L
private val PLAY_SIZE: Dp = 120.dp
private val JUMP_SIZE: Dp = 80.dp
