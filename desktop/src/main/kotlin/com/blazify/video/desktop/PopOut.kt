package com.blazify.video.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.blocks.pointingHand
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.theme.Blazix
import androidx.compose.foundation.gestures.detectTapGestures

/**
 * The video alone in a small window kept over every other, as a browser's picture in picture: under the pointer,
 * play and pause in the middle, back to Blazix and close at the top, and the way through it along the foot, which
 * a click moves along.
 */
@Composable
internal fun PopOutPlayer(playback: Playback, onBack: () -> Unit, onClose: () -> Unit) {
    val state by playback.state.collectAsState()
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val shown by animateFloatAsState(if (over || !state.playing) 1f else 0f)
    Box(Modifier.fillMaxSize().background(Color.Black).hoverable(hover).pointerInput(Unit) { detectTapGestures(onDoubleTap = { onBack() }, onTap = { playback.toggle() }) }) {
        playback.Picture(Modifier.fillMaxSize(), false)
        Box(Modifier.fillMaxSize().alpha(shown).background(Color.Black.copy(alpha = 0.35f))) {
            Round(BlazixIcons.Back, "Back to Blazix", Modifier.align(Alignment.TopStart).padding(8.dp), onBack)
            Round(BlazixIcons.Close, "Close", Modifier.align(Alignment.TopEnd).padding(8.dp), onClose)
            Round(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", Modifier.align(Alignment.Center), playback::toggle, big = true)
            if (state.durationMs > 0) {
                val share = (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp).pointingHand().pointerInput(state.durationMs) {
                        detectTapGestures { at -> playback.seekTo((at.x / size.width * state.durationMs).toLong()) }
                    },
                    contentAlignment = Alignment.BottomStart,
                ) {
                    Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f)))
                    Box(Modifier.fillMaxWidth(share).height(3.dp).background(Blazix.colors.accent))
                }
            }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit, big: Boolean = false) {
    Box(modifier.size(if (big) 52.dp else 34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(if (big) 28.dp else 18.dp))
    }
}
