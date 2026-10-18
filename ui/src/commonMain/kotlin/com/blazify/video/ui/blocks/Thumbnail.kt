package com.blazify.video.ui.blocks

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * A video's picture: a soft shimmer while it loads, a fade when it arrives,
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
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(shape).background(Blazix.colors.surface)) {
        if (!loaded) Shimmer(Modifier.fillMaxSize())
        AsyncImage(
            model = ImageRequest.Builder(LocalPlatformContext.current).data(url).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { loaded = true },
            modifier = Modifier.fillMaxSize(),
        )
        corner?.let { Label(it, Modifier.align(Alignment.BottomEnd).padding(8.dp, 8.dp, 8.dp, if (progress != null) 12.dp else 8.dp)) }
        badge?.let { Label(it, Modifier.align(Alignment.TopStart).padding(8.dp)) }
        if (progress != null) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.55f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Blazix.colors.accent))
            }
        }
        overlay()
    }
}

/** A small dark label over a picture, such as a duration or "4K". */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Blazix.colors.text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Blazix.type.sansFamily,
        modifier = modifier
            .background(Color(0xD90A0A0B), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** The gentle moving sheen shown while something loads. */
@Composable
fun Shimmer(modifier: Modifier = Modifier) {
    val sweep by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    val base = Blazix.colors.surface
    val shine = Blazix.colors.raised
    Box(
        modifier.background(
            Brush.linearGradient(
                colors = listOf(base, shine, base),
                start = Offset(sweep * 600f, 0f),
                end = Offset(sweep * 600f + 400f, 200f),
            ),
        ),
    )
}
