package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

// What the music queue and the video's list panel share: rows that swipe to the right to play next and to the
// left to be taken out, and the word along the bottom that says what was done, with Undo to put it back.

/** A word along the bottom of a queue for a moment, such as a song taken out, with [undo] to put it back where there is one. */
internal class QueueWord(val text: String, val undo: (() -> Unit)? = null) {
    /** How long it stays: longer when it can be undone, so there is time to notice the swipe went too far. */
    val shownMs: Long get() = if (undo != null) UNDO_WORD_MS else WORD_MS
}

/** For a moment along the bottom of a queue: what was just done, with Undo where it can be put back. */
@Composable
internal fun WordBar(word: QueueWord, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    Row(
        modifier.padding(horizontal = 20.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(colors.raised).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(word.text, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (word.undo != null) {
            Text("Undo", style = Blazix.type.label.copy(color = colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onUndo).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/**
 * A row of a queue that swipes: to the right it plays next, to the left it is taken out. What the swipe will do
 * shows under the row as it moves, Play next on the accent and Take out on red, lighting up fully with a tap of
 * the phone's buzz once the row has gone far enough to do it; let go short of that and it springs back.
 * [content] draws the row with the modifier it is handed, which moves it and follows the finger; the row
 * should have a solid background, so what lies under it only shows where it has moved off.
 */
@Composable
internal fun QueueSwipe(
    key: Any,
    canPlayNext: Boolean,
    canTakeOut: Boolean,
    onPlayNext: () -> Unit,
    onTakeOut: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    // The swipe outlives a move of the row in the list, so it reaches for what the row says now.
    val playNext by rememberUpdatedState(onPlayNext)
    val takeOut by rememberUpdatedState(onTakeOut)
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        if (offset.value != 0f) {
            val next = offset.value > 0f
            val fill = if (next) Blazix.colors.accent else LIVE_RED
            val ink = if (next) Blazix.colors.onAccent else Color.White
            val grow by animateFloatAsState(if (armed) 1.15f else 1f, label = "swipe-icon")
            Row(
                Modifier.matchParentSize().background(fill.copy(alpha = if (armed) 1f else 0.55f)).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (next) Arrangement.Start else Arrangement.End,
            ) {
                Icon(if (next) BlazixIcons.Queue else BlazixIcons.Trash, null, tint = ink, modifier = Modifier.size(22.dp).scale(grow))
                Spacer(Modifier.width(10.dp))
                Text(if (next) "Play next" else "Take out", style = Blazix.type.label.copy(color = ink))
            }
        }
        content(
            Modifier
                .graphicsLayer { translationX = offset.value }
                .pointerInput(key, canPlayNext, canTakeOut) {
                    detectHorizontalDragGestures(
                        onDragStart = { armed = false },
                        onDragEnd = {
                            val moved = offset.value
                            armed = false
                            scope.launch {
                                when {
                                    moved > width * SWIPE_SHARE && canPlayNext -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        playNext()
                                        offset.animateTo(0f)
                                    }
                                    moved < -width * SWIPE_SHARE && canTakeOut -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        offset.animateTo(-width.toFloat(), tween(160))
                                        takeOut()
                                        offset.snapTo(0f)
                                    }
                                    else -> offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = {
                            armed = false
                            scope.launch { offset.animateTo(0f) }
                        },
                        onHorizontalDrag = { change, amount ->
                            val target = (offset.value + amount).coerceIn(if (canTakeOut) -width.toFloat() else 0f, if (canPlayNext) width.toFloat() else 0f)
                            if (target != offset.value) {
                                change.consume()
                                scope.launch { offset.snapTo(target) }
                                val far = kotlin.math.abs(target) > width * SWIPE_SHARE
                                if (far != armed) {
                                    armed = far
                                    // A buzz on going far enough, so the hand knows letting go now does it.
                                    if (far) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                }
                            }
                        },
                    )
                },
        )
    }
}

/** How long a word along the bottom of a queue stays, and one with Undo. */
private const val WORD_MS = 4000L
private const val UNDO_WORD_MS = 8000L

/** How far across a swipe goes, as a share of the row, before it plays next or takes out. */
private const val SWIPE_SHARE = 0.35f
