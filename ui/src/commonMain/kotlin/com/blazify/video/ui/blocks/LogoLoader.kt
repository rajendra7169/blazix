package com.blazify.video.ui.blocks

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The app's loading mark: the outline of the Blazix flame and play mark, drawn as a faint line with a bright stretch
 * running round it. The stretch grows and shrinks as it goes, so it reads as the shape being drawn and let go again
 * rather than as a dot going round. With motion reduced or off the whole outline only breathes, brighter and fainter.
 * Drawn from the time alone, so nothing else is laid out again while it moves.
 *
 * [size] is the width of the mark, which is a little wider than tall: about 20 dp beside words or in a row, 40 dp for
 * a page, and 52 dp for a large wait such as a picture being cast.
 */
@Composable
fun LogoLoader(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    color: Color = Blazix.colors.accent,
    track: Color = color.copy(alpha = color.alpha * TRACK),
) {
    val still = Blazix.motion != MotionLevel.Full
    val going = rememberInfiniteTransition(label = "loader")
    val cycle = if (still) PULSE_MS else CYCLE_MS
    val running = going.animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(cycle, easing = LinearEasing)),
        label = "time",
    )
    // Drawn thirty times a second at most: smooth enough for a mark this small, and half the work of sixty, as each
    // frame strokes nine fresh pieces of the outline, which a slower phone's graphics chip takes long over. The time
    // steps on only as often, so the frames between draw nothing.
    val steps = cycle / FRAME_MS
    val time by remember(steps) { derivedStateOf { floor(running.value * steps) / steps } }
    Spacer(
        modifier.size(size).semantics { contentDescription = "Loading" }.drawWithCache {
            val mark = Outline(this.size, lineFor(this.size.width))
            onDrawBehind {
                if (still) {
                    val glow = 0.5f - 0.5f * cos(2 * PI.toFloat() * time)
                    drawPath(mark.path, color.copy(alpha = color.alpha * (PULSE_LOW + (1 - PULSE_LOW) * glow)), style = mark.stroke)
                    return@onDrawBehind
                }
                drawPath(mark.path, track, style = mark.stroke)
                // Two laps to a cycle: the head runs a little ahead and behind steady time, and the stretch behind it is
                // longest halfway through, so the end of the cycle meets its start without a jump.
                val laps = 2 * time + SWAY * sin(4 * PI.toFloat() * time)
                val reach = SHORTEST + (LONGEST - SHORTEST) * (0.5f - 0.5f * cos(2 * PI.toFloat() * time))
                // Laid over each other, each shorter and ending at the head, so the stretch brightens towards the head
                // without a seam between its parts; the last, shortest one is drawn whole with a round end.
                for (i in PIECES downTo 1) {
                    drawPath(mark.stretch(laps - reach * i / PIECES, laps), color.copy(alpha = color.alpha * LAYER), style = mark.stroke)
                }
                drawPath(mark.stretch(laps - reach / PIECES, laps), color, style = mark.headStroke)
            }
        },
    )
}

/**
 * The mark for pulling a page down to load it again: the outline draws itself from the tip of the play mark as far as
 * [pulled] says the pull has gone (1 is far enough to load), and runs as [LogoLoader] once [loading].
 */
@Composable
fun PullLoader(pulled: () -> Float, loading: Boolean, modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = Blazix.colors.accent) {
    if (loading) {
        LogoLoader(modifier, size = size, color = color)
        return
    }
    val track = color.copy(alpha = color.alpha * TRACK)
    Spacer(
        modifier.size(size).drawWithCache {
            val mark = Outline(this.size, lineFor(this.size.width))
            onDrawBehind {
                val drawn = pulled().coerceIn(0f, 1f)
                drawPath(mark.path, track, style = mark.stroke)
                if (drawn > 0f) drawPath(mark.stretch(0f, drawn), color, style = mark.headStroke)
            }
        },
    )
}

/** The mark at the foot of a list while more of it is on its way. */
@Composable
fun MoreLoader(modifier: Modifier = Modifier) {
    val wide = LocalWide.current
    Box(modifier.fillMaxWidth().padding(vertical = if (wide) 24.dp else 12.dp), contentAlignment = Alignment.Center) {
        LogoLoader(size = if (wide) 36.dp else 28.dp)
    }
}

/** The loading mark over a video: the accent colour round a faint white outline, on a soft dark circle, so it shows on a bright picture and a black one alike. */
@Composable
fun PictureLoader(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size * 1.7f).background(Color.Black.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
        LogoLoader(size = size, color = Blazix.colors.accent, track = Color.White.copy(alpha = PICTURE_TRACK))
    }
}

/** The loading mark over a video for a wait that is often over at once, as a short skip: it shows only if the wait goes on a moment. */
@Composable
fun LatePictureLoader(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LATE_MS)
        shown = true
    }
    if (shown) PictureLoader(modifier)
}

/**
 * The outer outline of the Blazix mark, traced from the app icon: from the tip of the play mark round the bottom, along
 * each tongue of the flame and back over the top. Pairs of numbers on a 1000-wide square, the mark centred in it.
 */
internal const val LOGO_OUTLINE =
    "1000 554 996 584 987 611 979 626 968 640 959 651 947 660 904 690 793 763 737 799 663 844 643 854 618 862 596 " +
        "865 568 865 546 862 516 851 491 837 466 816 439 782 409 730 382 689 365 668 342 647 321 633 297 621 268 610 " +
        "240 603 242 601 284 596 314 598 338 602 358 607 399 622 400 621 398 617 380 598 353 577 334 566 311 557 287 " +
        "550 261 546 231 546 133 557 93 557 58 553 39 548 18 542 0 534 31 531 46 528 71 520 109 503 159 475 193 462 " +
        "212 456 233 452 247 451 271 451 306 456 343 467 380 484 440 518 469 530 505 539 524 542 530 541 532 534 527 " +
        "517 520 499 510 482 495 460 477 439 460 425 425 402 390 386 350 377 318 373 261 368 215 360 192 353 165 342 " +
        "142 329 135 323 137 321 164 321 172 320 208 312 247 296 294 271 316 261 346 252 377 246 402 246 427 250 441 " +
        "254 474 267 503 281 522 293 526 293 526 289 514 264 496 238 484 223 469 208 456 197 419 174 394 163 368 155 " +
        "341 149 369 142 394 138 424 135 455 135 505 141 534 149 563 161 582 170 606 183 665 225 778 314 954 457 970 " +
        "473 987 501 996 527"

private val logoPoints: FloatArray by lazy { LOGO_OUTLINE.split(' ').map { it.toFloat() / 1000f }.toFloatArray() }

/** The outline fitted into [box], kept [inset] in from its edges so the line is not cut off. */
private fun logoOutline(box: Size, inset: Float): Path {
    val side = minOf(box.width, box.height) - 2 * inset
    val left = (box.width - side) / 2
    val top = (box.height - side) / 2
    val points = logoPoints
    return Path().apply {
        moveTo(left + points[0] * side, top + points[1] * side)
        for (i in 2 until points.size step 2) lineTo(left + points[i] * side, top + points[i + 1] * side)
        close()
    }
}

/** The outline fitted into a box, with a way to take out any stretch of it, as parts of the way round from the tip of the play mark. */
private class Outline(box: Size, line: Float) {
    val path = logoOutline(box, line / 2)
    val stroke = Stroke(line, cap = StrokeCap.Butt, join = StrokeJoin.Round)
    val headStroke = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val measure = PathMeasure().apply { setPath(path, false) }
    private val length = measure.length
    private val piece = Path()

    /** The stretch from [from] to [to], which may start before 0 or end after 1 and is taken round past the start. */
    fun stretch(from: Float, to: Float): Path {
        piece.reset()
        val start = from - floor(from)
        val end = start + (to - from)
        if (end <= 1f) {
            measure.getSegment(start * length, end * length, piece, true)
        } else {
            measure.getSegment(start * length, length, piece, true)
            measure.getSegment(0f, (end - 1f) * length, piece, true)
        }
        return piece
    }
}

/** How thick the line is for a mark [width] wide. */
private fun androidx.compose.ui.unit.Density.lineFor(width: Float): Float = (width * LINE).coerceIn(MIN_LINE.toPx(), MAX_LINE.toPx())

/** How long two laps take, and how long one breath takes when the mark only breathes. */
private const val CYCLE_MS = 3200
private const val PULSE_MS = 1600

/** The shortest time between two of its frames, about a thirtieth of a second. */
private const val FRAME_MS = 33

/** How faint the breathing outline gets, and how faint the outline under the running stretch is. */
private const val PULSE_LOW = 0.3f
private const val TRACK = 0.22f
private const val PICTURE_TRACK = 0.3f

/**
 * How much of the way round the stretch reaches at its shortest and longest, how many layers it is drawn in and how
 * strong each one is, and how far ahead and behind steady time it runs.
 */
private const val SHORTEST = 0.18f
private const val LONGEST = 0.5f
private const val PIECES = 8
private const val LAYER = 0.3f
private const val SWAY = 0.03f

/** The line's width as a part of the mark's width, and the thinnest and thickest it gets. */
private const val LINE = 0.065f
private val MIN_LINE = 1.5.dp
private val MAX_LINE = 3.5.dp

private const val LATE_MS = 500L
