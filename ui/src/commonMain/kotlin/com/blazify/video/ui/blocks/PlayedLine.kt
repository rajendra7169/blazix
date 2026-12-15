package com.blazify.video.ui.blocks

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection

/**
 * How far a video has got, as a thin line [part] of the way along a [track], from the start of the line in the
 * reading direction. Drawn, not laid out: as the video plays, nothing is measured again, so the screen is only
 * drawn again and a screen reader isn't told four times a second that the page has changed. [part] is read while
 * drawing, so a line given the player's state as it changes follows it without anything being composed again.
 */
fun Modifier.playedLine(track: Color, played: Color, part: () -> Float): Modifier = drawBehind {
    drawRect(track)
    val width = size.width * part().coerceIn(0f, 1f)
    if (width <= 0f) return@drawBehind
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
    drawRect(played, topLeft = Offset(left, 0f), size = Size(width, size.height))
}
