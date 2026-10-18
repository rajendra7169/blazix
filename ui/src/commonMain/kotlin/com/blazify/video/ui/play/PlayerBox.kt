package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import kotlinx.coroutines.delay

/**
 * The player on a video's page: the picture, and controls that appear on a
 * tap and fade away again while it plays. A double tap on the right half jumps
 * ten seconds on, on the left half ten seconds back. Shown on black in every
 * theme, as films are.
 */
@Composable
fun PlayerBox(state: PlayerState, playback: Playback, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    var controls by remember { mutableStateOf(true) }
    // The last jump, and a count that changes on every one so the marker shows again.
    var jump by remember { mutableStateOf(0L to 0) }
    LaunchedEffect(jump) {
        if (jump.first != 0L) {
            delay(JUMP_SHOWN_MS)
            jump = 0L to jump.second
        }
    }
    LaunchedEffect(controls, state.playing) {
        if (controls && state.playing) {
            delay(CONTROLS_SHOWN_MS)
            controls = false
        }
    }
    Box(
        modifier
            .background(Color.Black)
            .pointerInput(state.durationMs) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { at ->
                        if (state.durationMs > 0) {
                            val seconds = if (at.x < size.width / 2) -JUMP_SECONDS else JUMP_SECONDS
                            playback.seekTo((playback.state.value.positionMs + seconds * 1000).coerceIn(0, state.durationMs))
                            jump = seconds to jump.second + 1
                        }
                    },
                )
            },
    ) {
        playback.Picture(Modifier.fillMaxSize(), fill = false)
        if (state.problem != null) {
            Problem(state.problem, playback::retry)
        } else if (state.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Blazix.colors.accent, strokeWidth = 3.dp)
        }
        AnimatedVisibility(
            visible = jump.first != 0L,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.ENTER_MS / 2)),
            modifier = Modifier.align(if (jump.first < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 32.dp),
        ) {
            Text(
                if (jump.first < 0) "« ${-jump.first} s" else "${jump.first} s »",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        AnimatedVisibility(
            visible = controls && state.problem == null,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.ENTER_MS / 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f))) {
                onBack?.let { RoundButton(BlazixIcons.Back, "Back", Modifier.align(Alignment.TopStart).padding(8.dp), 40, it) }
                if (!state.loading) {
                    RoundButton(
                        if (state.playing) BlazixIcons.Pause else BlazixIcons.Play,
                        if (state.playing) "Pause" else "Play",
                        Modifier.align(Alignment.Center),
                        64,
                    ) { playback.toggle() }
                }
                SeekBar(state, playback::seekTo, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/**
 * Where the video is: a slim bar that thickens under the finger, with how much
 * has loaded behind it. Tap anywhere on it to jump there, or drag the dot.
 */
@Composable
fun SeekBar(state: PlayerState, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val shown = (dragging ?: (state.positionMs.toFloat() / duration)).coerceIn(0f, 1f)
    val loaded = (state.bufferedMs.toFloat() / duration).coerceIn(0f, 1f)
    val accent = Blazix.colors.accent
    val active = dragging != null
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        val now = durationText((shown * duration / 1000).toLong())
        Text(
            if (state.durationMs > 0) "$now / ${durationText(state.durationMs / 1000)}" else now,
            style = Blazix.type.label.copy(color = WHITE),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { at -> onSeek((at.x / size.width * duration).toLong().coerceIn(0, duration)) }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { at -> dragging = (at.x / size.width).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragging?.let { onSeek((it * duration).toLong()) }
                            dragging = null
                        },
                        onDragCancel = { dragging = null },
                    )
                }
                .drawBehind {
                    val thickness = (if (active) 6.dp else 4.dp).toPx()
                    val top = (size.height - thickness) / 2
                    val corner = CornerRadius(thickness / 2)
                    drawRoundRect(WHITE.copy(alpha = 0.25f), Offset(0f, top), Size(size.width, thickness), corner)
                    drawRoundRect(WHITE.copy(alpha = 0.45f), Offset(0f, top), Size(size.width * loaded, thickness), corner)
                    drawRoundRect(accent, Offset(0f, top), Size(size.width * shown, thickness), corner)
                    drawCircle(accent, (if (active) 9.dp else 6.dp).toPx(), Offset(size.width * shown, size.height / 2))
                },
        )
    }
}

/** A round control on the picture. */
@Composable
fun RoundButton(icon: ImageVector, label: String, modifier: Modifier, size: Int, onClick: () -> Unit) {
    Box(
        modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = WHITE, modifier = Modifier.size((size * 0.45f).dp))
    }
}

@Composable
private fun BoxScope.Problem(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, style = Blazix.type.body.copy(color = WHITE), textAlign = TextAlign.Center)
        PrimaryButton("Try again", onClick = onRetry)
    }
}

private val WHITE = Color(0xFFF7F4EF)
private const val JUMP_SECONDS = 10L
private const val JUMP_SHOWN_MS = 650L
private const val CONTROLS_SHOWN_MS = 3000L
