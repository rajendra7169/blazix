package com.blazify.video.ui.blocks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.LocalAppearance
import kotlinx.coroutines.launch

/**
 * A row that runs sideways with [RowArrows] over it, since a mouse can't swipe one. [arrowsAt] is how far down the
 * arrows' middle comes, for cards whose words hang below their pictures; left out, it is the middle of the row.
 */
@Composable
fun SideRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    behind: Color = Blazix.colors.ground,
    arrowsAt: Dp? = null,
    content: LazyListScope.() -> Unit,
) {
    Box(modifier, propagateMinConstraints = true) {
        LazyRow(
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
            content = content,
        )
        RowArrows(state, behind, arrowsAt)
    }
}

/**
 * Arrows at the ends of a row too long for its room, each over a fade into [behind], as the service's site has them:
 * one shows only while there is more that way, and a click moves the row most of its width. A finger has no need of them.
 */
@Composable
fun BoxScope.RowArrows(row: ScrollableState, behind: Color = Blazix.colors.ground, arrowsAt: Dp? = null) {
    if (!hasMouse && !LocalWide.current) return
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(0) }
    val fading = if (LocalAppearance.current.motion == MotionLevel.Off) snap() else tween<Float>(BlazixMotion.QUICK_MS)
    val earlier by animateFloatAsState(if (row.canScrollBackward) 1f else 0f, fading)
    val later by animateFloatAsState(if (row.canScrollForward) 1f else 0f, fading)
    fun move(way: Int) {
        scope.launch { row.animateScrollBy(width * MOVES_BY * way) }
    }
    Box(
        Modifier
            .matchParentSize()
            .onSizeChanged { width = it.width }
            // Painted without touching the pointer, so a card under a fade still hears it. The strength is read only
            // as it draws, leaving the row's scrolling free of any more composing.
            .drawWithCache {
                val across = FADE.toPx()
                val gone = behind.copy(alpha = 0f)
                val strip = Size(across, size.height)
                val start = Brush.horizontalGradient(0f to behind, 0.5f to behind.copy(alpha = 0.8f), 1f to gone, endX = across)
                val end = Brush.horizontalGradient(0f to gone, 0.5f to behind.copy(alpha = 0.8f), 1f to behind, startX = size.width - across, endX = size.width)
                onDrawBehind {
                    if (earlier > 0f) drawRect(start, size = strip, alpha = earlier)
                    if (later > 0f) drawRect(end, Offset(size.width - across, 0f), strip, later)
                }
            },
    ) {
        val high = arrowsAt?.let { Modifier.offset(y = it - ARROW / 2) } ?: Modifier
        RowArrow(row.canScrollBackward, BlazixIcons.Back, "Earlier", Modifier.align(if (arrowsAt == null) Alignment.CenterStart else Alignment.TopStart).then(high)) { move(-1) }
        RowArrow(row.canScrollForward, BlazixIcons.Forward, "More", Modifier.align(if (arrowsAt == null) Alignment.CenterEnd else Alignment.TopEnd).then(high)) { move(1) }
    }
}

/**
 * One arrow, while there is [more] that way. At the row's end it stays, dimmed and doing nothing, until the pointer
 * leaves it: gone at once, a click too many would land on the card beneath and open a video.
 */
@Composable
private fun RowArrow(more: Boolean, icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    if (!more && !lit) return
    val fill by animateColorAsState(if (lit && more) Blazix.colors.raised else Blazix.colors.surface, tween(120))
    Box(
        modifier
            .padding(horizontal = 4.dp)
            .size(ARROW)
            .alpha(if (more) 1f else SPENT)
            .clip(CircleShape)
            .background(fill)
            .hoverable(hover)
            .clickable { if (more) onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) }
}

/** Whether a mouse or touchpad is what moves things here, whatever the size of the window. */
internal expect val hasMouse: Boolean

private val ARROW = 36.dp
private val FADE = 72.dp
private const val MOVES_BY = 0.8f
private const val SPENT = 0.4f
