package com.blazify.video.ui.play

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.Palettes
import com.blazify.video.core.video.Storyboard
import com.blazify.video.ui.blocks.SAMPLE_HEIGHT
import com.blazify.video.ui.blocks.SAMPLE_WIDTH
import com.blazify.video.ui.blocks.pixelsIn
import com.blazify.video.ui.blocks.pixelsOf
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Ambient mode: the video's colours glowing softly around it on the watch page, as light from a
 * screen would, behind the player and into the top of the page under it. The colours come from
 * the video's picture as it opens, then every few seconds from the small picture of the moment
 * playing, gliding from one to the next. With motion off they stay as the picture gave them.
 */
@Composable
internal fun AmbientGlow(
    id: String,
    storyboard: Storyboard?,
    state: () -> PlayerState,
    playerTop: Dp,
    playerHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalPlatformContext.current
    val dark = Blazix.colors.isDark
    val moving = Blazix.appearance.motion != MotionLevel.Off
    var colours by remember(id) { mutableStateOf<List<Int>>(emptyList()) }
    val now by rememberUpdatedState(state)

    suspend fun read(url: String, left: Float = 0f, top: Float = 0f, right: Float = 1f, bottom: Float = 1f): List<Int>? {
        val answer = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build())
        val image = (answer as? SuccessResult)?.image ?: return null
        // A whole sheet of small pictures is copied and shrunk here: done away from the screen's thread, every few seconds.
        return withContext(Dispatchers.Default) {
            val pixels = runCatching { if (left == 0f && top == 0f && right == 1f && bottom == 1f) pixelsOf(image) else pixelsIn(image, left, top, right, bottom) }.getOrNull()
            pixels?.let { Palettes.ambientFrom(it, SAMPLE_WIDTH, dark) }?.takeIf { it.size == 3 }
        }
    }

    LaunchedEffect(id, dark) {
        read("https://i.ytimg.com/vi/$id/mqdefault.jpg")?.let { colours = it }
    }
    LaunchedEffect(id, storyboard, dark, moving) {
        val board = storyboard ?: return@LaunchedEffect
        if (!moving) return@LaunchedEffect
        while (true) {
            delay(REFRESH_MS)
            val playing = now()
            if (!playing.playing || playing.durationMs <= 0 || playing.id != id) continue
            val frame = board.frameAt(playing.positionMs, playing.durationMs)
            read(
                frame.url,
                frame.x / frame.sheetWidth.toFloat(),
                frame.y / frame.sheetHeight.toFloat(),
                (frame.x + frame.width) / frame.sheetWidth.toFloat(),
                (frame.y + frame.height) / frame.sheetHeight.toFloat(),
            )?.let { colours = it }
        }
    }

    val strength = if (dark) DARK_STRENGTH else LIGHT_STRENGTH
    fun at(i: Int) = colours.getOrNull(i)?.let { Color(it).copy(alpha = strength) } ?: Color.Transparent
    val glide = tween<Color>(if (moving) GLIDE_MS else 0)
    val left by animateColorAsState(at(0), glide)
    val middle by animateColorAsState(at(1), glide)
    val right by animateColorAsState(at(2), glide)

    Canvas(modifier) {
        val centreY = (playerTop + playerHeight / 2).toPx()
        val reach = maxOf(size.width * 0.75f, playerHeight.toPx() * 0.5f + GLOW_BELOW.toPx())
        listOf(0.18f to left, 0.5f to middle, 0.82f to right).forEach { (share, colour) ->
            if (colour.alpha <= 0f) return@forEach
            drawCircle(
                Brush.radialGradient(listOf(colour, colour.copy(alpha = colour.alpha * 0.45f), Color.Transparent), Offset(size.width * share, centreY), reach),
                radius = reach,
                center = Offset(size.width * share, centreY),
            )
        }
    }
}

/** How often the glow looks at the moment playing for its colours. */
private const val REFRESH_MS = 8_000L

/** How long the glow takes to glide to new colours. */
private const val GLIDE_MS = 1_500

/** How strong the glow is on dark pages and on light ones. */
private const val DARK_STRENGTH = 0.45f
private const val LIGHT_STRENGTH = 0.25f

/** How far below the player the glow reaches. */
private val GLOW_BELOW = Dp(150f)
