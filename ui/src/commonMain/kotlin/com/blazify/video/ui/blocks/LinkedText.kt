package com.blazify.video.ui.blocks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink

/**
 * [text] with its times, such as 1:23 or 1:02:03, and its web addresses made
 * into parts that can be tapped: a time calls [onTime] with where it points, in
 * milliseconds, and an address calls [onLink].
 */
fun linkedText(text: String, color: Color, onTime: (Long) -> Unit, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = color))
    var at = 0
    for (match in TAPPABLE.findAll(text)) {
        append(text.substring(at, match.range.first))
        val part = match.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':')
        val time = timeMs(part)
        if (time != null) {
            withLink(LinkAnnotation.Clickable("time:$part", style) { onTime(time) }) { append(part) }
        } else {
            withLink(LinkAnnotation.Clickable("link:$part", style) { onLink(part) }) { append(part) }
        }
        append(match.value.substring(part.length))
        at = match.range.last + 1
    }
    append(text.substring(at))
}

/** Where a time such as 1:23 or 1:02:03 points, in milliseconds, or null when it isn't one. */
fun timeMs(text: String): Long? {
    val parts = text.split(':')
    if (parts.size !in 2..3 || parts.any { it.isEmpty() || it.length > 2 || !it.all(Char::isDigit) }) return null
    val numbers = parts.map { it.toLong() }
    if (numbers.drop(1).any { it >= 60 }) return null
    return numbers.fold(0L) { total, part -> total * 60 + part } * 1000
}

private val TAPPABLE = Regex("""(?<![\w:])(?:\d{1,2}:)?\d{1,2}:\d{2}(?![\w:])|https?://\S+""")
