package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay

/**
 * The popup player that floats over other apps: the video, and on a tap
 * controls to close it, go back to the app, play or pause. It goes wherever it
 * is dragged and grows or shrinks with two fingers; the window moving and
 * resizing is the platform's, through [onMove] and [onResize].
 */
@Composable
fun PopupPlayer(
    playback: Playback,
    onMove: (dx: Float, dy: Float) -> Unit,
    onResize: (scale: Float) -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val state by playback.state.collectAsState()
    var controls by remember { mutableStateOf(false) }
    LaunchedEffect(controls, state.playing) {
        if (controls && state.playing) {
            delay(2500)
            controls = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(BlazixShapes.card)
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { onOpenApp() }) }
            .pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); onMove(drag.x, drag.y) } }
            .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) onResize(zoom) } },
    ) {
        playback.Picture(Modifier.fillMaxSize(), fill = false)
        AnimatedVisibility(
            visible = controls,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.QUICK_MS * 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
                RoundButton(BlazixIcons.Close, "Close", Modifier.align(Alignment.TopStart).padding(6.dp), 32, onClose)
                RoundButton(BlazixIcons.Fullscreen, "Back to the app", Modifier.align(Alignment.TopEnd).padding(6.dp), 32, onOpenApp)
                RoundButton(
                    if (state.playing) BlazixIcons.Pause else BlazixIcons.Play,
                    if (state.playing) "Pause" else "Play",
                    Modifier.align(Alignment.Center),
                    44,
                ) { playback.toggle() }
            }
        }
        if (state.durationMs > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth((state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
            }
        }
    }
}
