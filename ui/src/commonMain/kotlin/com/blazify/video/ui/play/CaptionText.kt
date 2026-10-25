package com.blazify.video.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import com.blazify.video.core.look.CaptionEdge
import com.blazify.video.core.look.CaptionFont
import com.blazify.video.core.look.CaptionSize
import com.blazify.video.core.look.CaptionStyle
import com.blazify.video.ui.theme.Blazix

/** Light, handwritten-looking letters for captions: the system's own casual letters where it has them. */
internal expect val CasualLetters: FontFamily

/**
 * One caption line in the person's caption style: its size, its letters and their colour, the box behind
 * them and how their edges stand out from the picture.
 */
@Composable
internal fun CaptionText(
    text: String,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    size: CaptionSize = Blazix.appearance.captionSize,
    style: CaptionStyle = Blazix.appearance.captionStyle,
) {
    val base = if (fullscreen) Blazix.type.title else Blazix.type.label
    val words = base.copy(
        color = Color(style.color.argb),
        fontFamily = when (style.font) {
            CaptionFont.Serif -> FontFamily.Serif
            CaptionFont.Mono -> FontFamily.Monospace
            CaptionFont.Casual -> CasualLetters
            CaptionFont.Sans, CaptionFont.SmallCaps -> base.fontFamily
        },
        fontSize = base.fontSize * size.factor,
        lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * size.factor else base.lineHeight,
    )
    val shown = remember(text, style.font) {
        buildAnnotatedString {
            style.runs(text).forEach { run ->
                if (run.scale == 1f) append(run.text) else withStyle(SpanStyle(fontSize = run.scale.em)) { append(run.text) }
            }
        }
    }
    val box = if (style.hasBox) Modifier.background(Color(style.backgroundArgb), RoundedCornerShape(6.dp)) else Modifier
    // Faint words and their edge are made see-through together, as one picture, the room around them included
    // so a shadow isn't cut off; solid words need no such picture.
    val faint = if (style.textAlpha < 1f) Modifier.graphicsLayer { alpha = style.textAlpha; compositingStrategy = CompositingStrategy.Offscreen } else Modifier
    Box(modifier.then(box).then(faint).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Edged(shown, words, style, size.factor)
    }
}

/**
 * The words drawn with their edge. Where an edge needs more than the one shadow a line of text can have, the
 * same words are drawn twice, one exactly over the other: an outline under the letters, or the lit side under
 * the shaded one.
 */
@Composable
private fun Edged(text: AnnotatedString, words: TextStyle, style: CaptionStyle, factor: Float) {
    val density = LocalDensity.current
    val edge = Color(style.edgeArgb)
    val light = Color(style.highlightArgb)
    val step = with(density) { (1.dp * factor).toPx() }
    @Composable
    fun Line(look: TextStyle) = Text(text, style = look, textAlign = TextAlign.Center)
    when (style.edge) {
        CaptionEdge.Plain -> Line(words)
        CaptionEdge.Shadow -> Line(words.copy(shadow = Shadow(edge, Offset(0f, 2f), 8f)))
        CaptionEdge.Outline -> {
            Line(words.copy(color = edge, drawStyle = Stroke(width = step * 3f, join = StrokeJoin.Round)))
            Line(words)
        }
        CaptionEdge.Raised, CaptionEdge.Depressed -> {
            // Raised letters are lit from above, so their light side is up and their shade down; pressed-in ones the other way.
            val up = if (style.edge == CaptionEdge.Raised) -step else step
            Line(words.copy(shadow = Shadow(light, Offset(up, up), step)))
            Line(words.copy(shadow = Shadow(edge, Offset(-up, -up), step)))
        }
    }
}
