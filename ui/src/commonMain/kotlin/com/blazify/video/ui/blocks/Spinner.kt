package com.blazify.video.ui.blocks

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.theme.Blazix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The app's spinner: a thin ring with a bright round head whose tail fades away behind it. It turns a little faster
 * and slower on each lap, so it reads as moving rather than as a wheel going round. Drawn from the turn alone, so
 * nothing else is laid out again while it spins.
 */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 40.dp, stroke: Dp = 3.dp, color: Color = Blazix.colors.accent) {
    val spinning = rememberInfiniteTransition(label = "spinner")
    val lap by spinning.animateFloat(0f, 1f, infiniteRepeatable(tween(LAP_MS, easing = LinearEasing)), label = "lap")
    Canvas(modifier.size(size).semantics { contentDescription = "Loading" }) {
        val line = stroke.toPx()
        val across = this.size.minDimension - line
        val middle = Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(color.copy(alpha = TRACK), radius = across / 2, center = middle, style = Stroke(line))
        rotate((lap + SWAY * sin(2 * PI.toFloat() * lap)) * 360f, middle) {
            drawArc(
                Brush.sweepGradient(0f to color.copy(alpha = 0f), TAIL / 360f to color, center = middle),
                startAngle = 0f,
                sweepAngle = TAIL,
                useCenter = false,
                topLeft = Offset(middle.x - across / 2, middle.y - across / 2),
                size = Size(across, across),
                style = Stroke(line),
            )
            val head = TAIL / 180f * PI.toFloat()
            drawCircle(color, radius = line / 2, center = middle + Offset(cos(head), sin(head)) * (across / 2))
        }
    }
}

/** The spinner over a video: white on a soft dark circle, so it shows on a bright picture and a black one alike. */
@Composable
fun PictureSpinner(modifier: Modifier = Modifier, size: Dp = 40.dp, stroke: Dp = 3.dp) {
    Box(modifier.size(size * 1.7f).background(Color.Black.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
        Spinner(size = size, stroke = stroke, color = Color.White)
    }
}

/** The spinner over a video for a wait that is often over at once, as a short skip: it shows only if the wait goes on a moment. */
@Composable
fun LatePictureSpinner(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LATE_MS)
        shown = true
    }
    if (shown) PictureSpinner(modifier)
}

private const val LATE_MS = 500L

/** How long a lap takes, how far along the ring the tail reaches behind the head, and how bright the ring is under it. */
private const val LAP_MS = 1000
private const val TAIL = 290f
private const val TRACK = 0.14f

/** How much of a lap the turn runs ahead and behind steady time. */
private const val SWAY = 0.045f
