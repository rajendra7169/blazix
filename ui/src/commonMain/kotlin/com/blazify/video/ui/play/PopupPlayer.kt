package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.PopupStyle
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay

/**
 * The popup player that floats over other apps: the video, and on a tap
 * controls to close it, go back to the app, play or pause. It goes wherever it
 * is dragged and grows or shrinks with two fingers. Where the platform moves
 * the window itself, from the screen's own touch positions, [onMove] and
 * [onResize] are left out. Its [shape] is the person's choice in Look & feel;
 * as a circle the video fills it and its progress runs around the edge.
 */
@Composable
fun PopupPlayer(
    playback: Playback,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
    onMove: ((dx: Float, dy: Float) -> Unit)? = null,
    onResize: ((scale: Float) -> Unit)? = null,
    shape: PopupStyle = PopupStyle.Card,
) {
    val round = shape == PopupStyle.Circle
    val clip = when (shape) {
        PopupStyle.Card -> BlazixShapes.card
        PopupStyle.Rounded -> RoundedCornerShape(ROUNDED_CORNER)
        PopupStyle.Circle -> CircleShape
    }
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
            .clip(clip)
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { onOpenApp() }) }
            .then(
                if (onMove != null || onResize != null) {
                    Modifier.pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            onMove?.invoke(pan.x, pan.y)
                            if (zoom != 1f) onResize?.invoke(zoom)
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        playback.ShapedPicture(Modifier.fillMaxSize(), fill = round)
        AnimatedVisibility(
            visible = controls,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.QUICK_MS * 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
                // In a circle the corners are cut away, so close sits at the top and back to the app at the foot.
                RoundButton(BlazixIcons.Close, "Close", Modifier.align(if (round) Alignment.TopCenter else Alignment.TopStart).padding(if (round) 10.dp else 6.dp), 32, onClose)
                RoundButton(
                    BlazixIcons.Fullscreen,
                    "Back to the app",
                    Modifier.align(if (round) Alignment.BottomCenter else Alignment.TopEnd).padding(if (round) 10.dp else 6.dp),
                    32,
                    onOpenApp,
                )
                RoundButton(
                    if (state.playing) BlazixIcons.Pause else BlazixIcons.Play,
                    if (state.playing) "Pause" else "Play",
                    Modifier.align(Alignment.Center),
                    44,
                ) { playback.toggle() }
            }
        }
        if (state.durationMs > 0 && round) {
            val accent = Blazix.colors.accent
            val part = (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxSize()) {
                val width = RING_WIDTH.toPx()
                val inset = Offset(width / 2f, width / 2f)
                val ring = Size(size.width - width, size.height - width)
                drawArc(Color.White.copy(alpha = 0.25f), -90f, 360f, false, inset, ring, style = Stroke(width))
                drawArc(accent, -90f, 360f * part, false, inset, ring, style = Stroke(width, cap = StrokeCap.Round))
            }
        } else if (state.durationMs > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth((state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
            }
        }
    }
}

/** The corners of the Rounded popup. */
private val ROUNDED_CORNER = 32.dp

/** How thick the circle popup's progress ring is. */
private val RING_WIDTH = 4.dp
