package com.blazify.video.ui.blocks

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.LocalAppearance
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Rises into place the first time it appears: a short fade and a 14 dp lift.
 * Items in a list pass their [index], so they arrive one after another.
 *
 * Built as a modifier node rather than composed, so a screen of rising items
 * costs no extra composition, and the fade is applied to each drawing rather
 * than through an offscreen copy, which slower phones feel.
 */
fun Modifier.riseIn(index: Int = 0): Modifier = this then RiseInElement(index)

private data class RiseInElement(val index: Int) : ModifierNodeElement<RiseInNode>() {
    override fun create() = RiseInNode(index)

    // It rises once, when it first appears; later changes leave it in place.
    override fun update(node: RiseInNode) = Unit
}

private class RiseInNode(private val index: Int) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    private val progress = Animatable(0f)
    private var still = false
    private var lift = 0f

    override fun onAttach() {
        val motion = currentValueOf(LocalAppearance).motion
        if (motion == MotionLevel.Off) {
            still = true
            return
        }
        // Reduced motion keeps the fade and drops the movement.
        lift = if (motion == MotionLevel.Reduced) 0f else with(requireDensity()) { 14.dp.toPx() }
        coroutineScope.launch {
            delay(minOf(index, 6) * BlazixMotion.STAGGER_MS.toLong())
            progress.animateTo(1f, tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut))
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val shown = if (still) 1f else progress.value
                alpha = shown
                translationY = (1f - shown) * lift
                if (fadesEachDrawing) compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        }
    }
}

/** Whether a fade can be applied to each drawing. On a computer that left tinted icons blank, even once faded in. */
internal expect val fadesEachDrawing: Boolean

/**
 * Shrinks a little while [interaction] is pressed, so every tap feels answered.
 * Only with full motion. A modifier node, so the many cards of a feed carry no
 * composition of their own for it.
 */
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.96f): Modifier =
    this then PressScaleElement(interaction, pressed)

private data class PressScaleElement(val interaction: MutableInteractionSource, val pressed: Float) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(interaction, pressed)

    override fun update(node: PressScaleNode) = node.update(interaction, pressed)
}

private class PressScaleNode(private var interaction: MutableInteractionSource, private var pressed: Float) :
    Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    private val scale = Animatable(1f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    fun update(interaction: MutableInteractionSource, pressed: Float) {
        this.pressed = pressed
        if (interaction == this.interaction) return
        this.interaction = interaction
        if (isAttached) {
            watching?.cancel()
            watch()
        }
    }

    private fun watch() {
        watching = coroutineScope.launch {
            val presses = mutableListOf<PressInteraction.Press>()
            interaction.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> presses += event
                    is PressInteraction.Release -> presses -= event.press
                    is PressInteraction.Cancel -> presses -= event.press
                }
                val moves = currentValueOf(LocalAppearance).motion == MotionLevel.Full
                val target = if (presses.isNotEmpty() && moves) pressed else 1f
                launch { scale.animateTo(target, tween(BlazixMotion.QUICK_MS)) }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale.value
                scaleY = scale.value
            }
        }
    }
}

/** A remembered interaction source, for pairing a click with [pressScale]. */
@Composable
fun rememberPress() = remember { MutableInteractionSource() }

/**
 * Draws nothing while [hidden] says it is fully covered, keeping everything in place underneath: what is behind an
 * open video's page or full screen costs every frame of the video otherwise, however little of it shows.
 */
fun Modifier.notDrawnWhile(hidden: () -> Boolean): Modifier = drawWithContent { if (!hidden()) drawContent() }

/** A computer with little to spare, said once as the app starts, which goes without what only looks nice. */
var weakComputer = false
