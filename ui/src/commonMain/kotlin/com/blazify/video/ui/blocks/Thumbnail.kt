package com.blazify.video.ui.blocks

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import com.blazify.video.ui.icons.BlazixIcons
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import androidx.compose.ui.draw.blur

/**
 * A video's picture: a quiet placeholder while it loads, a fade when it arrives,
 * and its labels on top. [progress] (0 to 1) draws how much has been watched.
 */
@Composable
fun Thumbnail(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = BlazixShapes.thumbnail,
    corner: String? = null,
    badge: String? = null,
    progress: Float? = null,
    fallback: String? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    // The picture wanted may not exist for an older video: then the one listed for it shows.
    var missing by remember(url) { mutableStateOf(false) }
    // A still placeholder while the picture loads: a feed scrolled quickly has many of them
    // at once, and a moving sheen on each would cost frames for little.
    Box(modifier.clip(shape).background(Blazix.colors.surface)) {
        AsyncImage(
            model = ImageRequest.Builder(LocalPlatformContext.current).data(if (missing) fallback else url).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { if (fallback != null) missing = true },
            // Read at the size it shows, so the plainest filter is enough: a costlier one here is paid for every
            // picture on the page each time the window is drawn.
            filterQuality = FilterQuality.Low,
            // Blurred when Focus asks, soft enough that the title is read first.
            modifier = Modifier.fillMaxSize().then(if (picturesBlurred.value) Modifier.blur(BLUR) else Modifier),
        )
        corner?.let { Label(it, Modifier.align(Alignment.BottomEnd).padding(8.dp, 8.dp, 8.dp, if (progress != null) 12.dp else 8.dp)) }
        badge?.let { Label(it, Modifier.align(Alignment.TopStart).padding(8.dp)) }
        if (progress != null) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Blazix.colors.scrim)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Blazix.colors.accent))
            }
        }
        overlay()
    }
}

/**
 * A playlist's, album's or mix's picture the way the service's apps show one: two thinner layers peek out
 * above it, like more cards stacked behind, and a corner label with a list mark and how many it holds.
 * [modifier] sets the width; the layers take a little room above the picture.
 */
@Composable
fun StackedThumbnail(url: String?, modifier: Modifier = Modifier, aspect: Float = 16f / 9f, count: String? = null, shape: Shape = BlazixShapes.small) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        StackLayer(url, 0.84f, 0.55f)
        Spacer(Modifier.height(2.dp))
        StackLayer(url, 0.92f, 0.3f)
        Spacer(Modifier.height(2.dp))
        Thumbnail(url, Modifier.fillMaxWidth().aspectRatio(aspect), shape = shape) {
            count?.let { ListLabel(it, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
        }
    }
}

/** One of the layers behind a stacked picture: a thin strip of the same picture, [shade] darker. */
@Composable
private fun StackLayer(url: String?, width: Float, shade: Float) {
    Box(Modifier.fillMaxWidth(width).height(STACK_LAYER).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(Blazix.colors.surface)) {
        AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
    }
}

/** How many a list holds, with a list mark, over its picture. */
@Composable
private fun ListLabel(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Blazix.colors.scrim, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(BlazixIcons.Queue, null, tint = Blazix.colors.onScrim, modifier = Modifier.size(14.dp))
        Text(text, color = Blazix.colors.onScrim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = Blazix.type.sansFamily)
    }
}

private val STACK_LAYER = 4.dp

/** A small dark label over a picture, such as a duration or "4K". */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Blazix.colors.onScrim,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Blazix.type.sansFamily,
        modifier = modifier
            .background(Blazix.colors.scrim, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** The gentle moving sheen shown while a screen loads. It holds still when motion is off. */
@Composable
fun Shimmer(modifier: Modifier = Modifier) {
    val base = Blazix.colors.surface
    val shine = Blazix.colors.raised
    if (Blazix.motion == MotionLevel.Off) {
        Box(modifier.background(base))
        return
    }
    val sweep = rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    // Read while drawing, not while composing, so the sheen moves without rebuilding anything.
    Box(
        modifier.drawBehind {
            val x = sweep.value * 600f
            drawRect(Brush.linearGradient(listOf(base, shine, base), start = Offset(x, 0f), end = Offset(x + 400f, 200f)))
        },
    )
}

/** Video pictures show blurred, as Focus in Settings asks. Kept in step by the app frame. */
val picturesBlurred = androidx.compose.runtime.mutableStateOf(false)

private val BLUR = 18.dp
