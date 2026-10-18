package com.blazify.video.ui.blocks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import kotlinx.coroutines.delay

/**
 * Rises into place the first time it appears: a short fade and a 14 dp lift.
 * Items in a list pass their [index], so they arrive one after another.
 */
fun Modifier.riseIn(index: Int = 0): Modifier = composed {
    val motion = Blazix.motion
    if (motion == MotionLevel.Off) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 6) * BlazixMotion.STAGGER_MS.toLong())
        progress.animateTo(1f, tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut))
    }
    // Reduced motion keeps the fade and drops the movement.
    val lift = if (motion == MotionLevel.Reduced) 0f else with(LocalDensity.current) { 14.dp.toPx() }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * lift
    }
}

/** Shrinks a little while [interaction] is pressed, so every tap feels answered. */
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    if (Blazix.motion != MotionLevel.Full) return@composed this
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, tween(BlazixMotion.QUICK_MS))
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** A remembered interaction source, for pairing a click with [pressScale]. */
@Composable
fun rememberPress() = remember { MutableInteractionSource() }
