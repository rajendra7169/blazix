package com.blazify.video.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.ChannelSummary
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.linkedText
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/*
 * The page under the video on a computer, placed as the service's site places it: the title on its own, then the
 * channel with Subscribe on the left and the actions on the right, like and dislike as one pill and the rest as
 * round icons named under the pointer, then the description in a box that opens where it is. The actions move
 * under the channel when the page is too narrow for both.
 */

/** The video's title, large, on up to two lines. */
@Composable
internal fun WideTitle(title: String) {
    Text(
        title,
        style = Blazix.type.title.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The channel, its subscribers and Subscribe, then [actions] at the far end, or under it when there's no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WideChannelRow(owner: ChannelSummary, followed: Boolean, hideCounts: Boolean, onChannel: () -> Unit, onSubscribe: () -> Unit, actions: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onChannel)) {
                Initial(owner.name, Modifier.size(40.dp))
                AsyncImage(owner.thumbnails.lastOrNull()?.url, owner.name, Modifier.size(40.dp).clip(CircleShape))
            }
            Spacer(Modifier.width(6.dp))
            // Room inside the rounded edge it lights with, which otherwise cut into the first letters.
            Column(Modifier.clip(BlazixShapes.small).clickable(onClick = onChannel).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text(owner.name, style = Blazix.type.title.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                owner.subscribersText?.takeIf { !hideCounts }?.let { Text(it, style = Blazix.type.caption, maxLines = 1) }
            }
            Spacer(Modifier.width(20.dp))
            WideSubscribe(followed, onSubscribe)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** Subscribe as a light pill; once subscribed, a quiet one with a bell. The change glides rather than jumps. */
@Composable
private fun WideSubscribe(followed: Boolean, onClick: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    val fill by animateColorAsState(if (followed) colors.surface else colors.text, tween(200))
    val ink by animateColorAsState(if (followed) colors.text else colors.ground, tween(200))
    Row(
        Modifier
            .height(PILL)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(fill)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .animateContentSize()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (followed) Icon(BlazixIcons.Bell, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(if (followed) "Subscribed" else "Subscribe", style = Blazix.type.label.copy(color = ink, fontWeight = FontWeight.SemiBold))
    }
}

/** Like with its count and Dislike, as two halves of one pill. A like gives the thumb a small bounce. */
@Composable
internal fun LikePill(liked: Boolean, disliked: Boolean, likes: String?, dislikes: String?, onLike: () -> Unit, onDislike: () -> Unit) {
    val colors = Blazix.colors
    val moving = Blazix.appearance.motion != MotionLevel.Off
    val bounce = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked && !seen && moving) {
            bounce.animateTo(1.35f, tween(110))
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        }
        seen = liked
    }
    Row(Modifier.height(PILL).clip(BlazixShapes.pill).background(colors.surface), verticalAlignment = Alignment.CenterVertically) {
        PillPart(onLike, Modifier.padding(start = 14.dp, end = 14.dp)) {
            Icon(
                if (liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp,
                if (liked) "Liked" else "Like",
                tint = if (liked) colors.accent else colors.text,
                modifier = Modifier.size(22.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value },
            )
            likes?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            }
        }
        Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
        PillPart(onDislike, Modifier.padding(start = 14.dp, end = 14.dp)) {
            Icon(
                if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown,
                if (disliked) "Disliked" else "Dislike",
                tint = if (disliked) colors.accent else colors.text,
                modifier = Modifier.size(22.dp),
            )
            dislikes?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            }
        }
    }
}

/** One action as a round icon, lit when [on], its [label] shown under it while the pointer rests there. */
@Composable
internal fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    val colors = Blazix.colors
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) colors.raised else colors.surface, tween(120))
    HoverTip(label, lit) {
        Box(
            Modifier.size(PILL).pressScale(press).clip(CircleShape).background(fill).hoverable(hover)
                .clickable(interactionSource = press, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (on) colors.accent else colors.text, modifier = Modifier.size(22.dp)) }
    }
}

/** [content] with [label] in a dark tag under it while [shown], after the pointer has rested a moment, as the site's tips. */
@Composable
internal fun HoverTip(label: String, shown: Boolean, content: @Composable () -> Unit) {
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        if (shown) delay(TIP_DELAY_MS)
        showing = shown
    }
    Box {
        content()
        if (showing) {
            // Its top level with the button's, then moved down past it.
            val below = with(LocalDensity.current) { (PILL + 8.dp).roundToPx() }
            Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, below), properties = PopupProperties(focusable = false)) {
                Box(Modifier.clip(BlazixShapes.small).background(Color(0xE6616161)).padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text(label, style = Blazix.type.caption.copy(color = Color.White, fontSize = 12.sp), maxLines = 1)
                }
            }
        }
    }
}

/** The dots, a round button, for what the pills leave out. */
@Composable
internal fun MorePill(onClick: () -> Unit) {
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) Blazix.colors.raised else Blazix.colors.surface, tween(120))
    Box(
        Modifier.size(PILL).pressScale(press).clip(CircleShape).background(fill).hoverable(hover).clickable(interactionSource = press, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(BlazixIcons.Dots, "More", tint = Blazix.colors.text, modifier = Modifier.size(20.dp))
    }
}

/** A part of a pill that lightens under the pointer and gives a little as it is pressed. */
@Composable
private fun PillPart(onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) Blazix.colors.raised else Blazix.colors.surface, tween(120))
    Row(
        Modifier
            .height(PILL)
            .background(fill)
            .hoverable(hover)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .pressScale(press, pressed = 0.94f)
            .then(modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/**
 * The description in a box: views and when first, as the service's site has them, then three lines of the words;
 * a click opens it all where it is, with the full count and date, times that jump the video and links that open.
 */
@Composable
internal fun DescriptionBox(page: VideoPage, shortViews: String?, hideCounts: Boolean, onTime: (Long) -> Unit, onLink: (String) -> Unit) {
    var open by remember(page.id) { mutableStateOf(false) }
    val colors = Blazix.colors
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit && !open) colors.raised else colors.surface, tween(150))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(BlazixShapes.card)
            .background(fill)
            .hoverable(hover)
            .clickable(enabled = !open, interactionSource = press, indication = null) { open = true }
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val stats = listOfNotNull(
            (if (open) page.viewsText else shortViews ?: page.viewsText)?.takeIf { !hideCounts },
            if (open) page.dateText ?: page.relativeDateText else page.relativeDateText ?: page.dateText,
        )
        if (stats.isNotEmpty()) Text(stats.joinToString("   "), style = Blazix.type.label.copy(fontWeight = FontWeight.Bold))
        AnimatedContent(open, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "description") { whole ->
            if (whole) {
                SelectionContainer {
                    val accent = colors.accent
                    Text(remember(page.description, accent) { linkedText(page.description, accent, onTime, onLink) }, style = Blazix.type.body)
                }
            } else if (page.description.isNotBlank()) {
                Text(page.description.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"), style = Blazix.type.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            if (open) "Show less" else "…more",
            style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.clip(BlazixShapes.small).clickable { open = !open }.padding(vertical = 2.dp),
        )
    }
}

/**
 * Arrows at the ends of a row of chips too long for its room, each over a fade, as the service's site has them:
 * one shows only while there is more that way, and a click moves the row most of its width.
 */
@Composable
internal fun BoxScope.RowArrows(state: LazyListState) {
    val scope = rememberCoroutineScope()
    val ground = Blazix.colors.ground
    fun move(way: Int) {
        scope.launch { state.animateScrollBy(state.layoutInfo.viewportSize.width * 0.7f * way) }
    }
    if (state.canScrollBackward) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            RowArrow(BlazixIcons.Back, "Earlier chips") { move(-1) }
            Box(Modifier.width(ARROW_FADE).height(36.dp).background(Brush.horizontalGradient(listOf(ground, Color.Transparent))))
        }
    }
    if (state.canScrollForward) {
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(ARROW_FADE).height(36.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, ground))))
            RowArrow(BlazixIcons.Forward, "More chips") { move(1) }
        }
    }
}

@Composable
private fun RowArrow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) Blazix.colors.raised else Blazix.colors.ground, tween(120))
    Box(Modifier.background(Blazix.colors.ground)) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(fill).hoverable(hover).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) }
    }
}

private val ARROW_FADE = 40.dp

/** How tall the pills and round buttons under a video are, as on the service's site. */
private val PILL = 40.dp
private const val TIP_DELAY_MS = 500L
