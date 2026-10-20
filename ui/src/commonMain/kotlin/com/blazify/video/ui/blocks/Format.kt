package com.blazify.video.ui.blocks

import androidx.compose.ui.graphics.Color
import com.blazify.video.core.browse.Item

/** 465 as "7:45", 3723 as "1:02:03". */
fun durationText(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}

/** The line under a video's title: channel, views and when, whichever are known. */
fun Item.Video.metaLine(withChannel: Boolean = true): String =
    listOfNotNull(channelName.takeIf { withChannel }, viewsText?.takeIf { !countsHidden.value }?.let(::viewsWords), publishedText)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

/** Some lists give a bare count such as "22M": it reads as "22M views", as the others say. */
internal fun viewsWords(text: String): String = if (BARE_COUNT.matches(text.trim())) "${text.trim()} views" else text

private val BARE_COUNT = Regex("""[\d.,]+\s*[KMB]?""")

/** The picture to show for a video, the largest one offered. */
val Item.Video.picture: String? get() = thumbnails.firstOrNull()?.url

/**
 * A soft colour for a channel with no picture yet, always the same for the
 * same name so it doesn't flicker between screens or differ between devices.
 */
fun nameColor(name: String?): Color {
    val palette = listOf(0xFF9FD3C7, 0xFFC3B6F2, 0xFFF2C9A0, 0xFFB8D99A, 0xFFF2A7B8, 0xFFA7C7F2)
    // A plain sum of the letters, which the iPhone app computes the same way,
    // so a channel has the same colour on every platform.
    val index = (name ?: "").sumOf { it.code } % palette.size
    return Color(palette[index])
}

/** No view, like or subscriber counts anywhere, as Focus in Settings asks. Kept in step by the app frame. */
val countsHidden = androidx.compose.runtime.mutableStateOf(false)
