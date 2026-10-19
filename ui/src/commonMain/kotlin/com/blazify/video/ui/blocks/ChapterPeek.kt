package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Set where a feed shows each video's chapters under its card, as Home does; null elsewhere. */
val LocalChapterPeek = compositionLocalOf<(@Composable (Item.Video) -> Unit)?> { null }

/** Chapters already looked up, by video id; an empty list for a video that has none. */
private val known = mutableStateMapOf<String, List<Chapter>>()

/** Only a couple of pages are read at a time, so a long feed doesn't crowd the connection. */
private val reading = Semaphore(2)

/**
 * A video's chapters under its card, as the service's app shows them in its feed: one line with
 * the first chapter and how many there are, which opens into the chapters' pictures side by side.
 * A chapter tapped plays the video from there. Nothing shows for a video without chapters.
 */
@Composable
fun ChapterPeek(video: Item.Video, onChapter: (Chapter) -> Unit) {
    if (video.isShort || video.isLive || (video.lengthSeconds ?: 0) < MIN_SECONDS) return
    val id = video.id.value
    val engine = services.engine
    val chapters by produceState(known[id], id) {
        if (value != null) return@produceState
        val found = reading.withPermit { offScreen { engine.videoPage(id) }?.chapters } ?: return@produceState
        known[id] = found
        value = found
    }
    val list = chapters?.takeIf { it.size >= 2 } ?: return
    var open by remember(id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // One row: a small picture of the first chapter, its name and how many there are, opening the rest.
        Row(
            Modifier.fillMaxWidth().clip(BlazixShapes.small).background(Blazix.colors.surface).clickable { open = !open }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Thumbnail(list.first().picture ?: video.picture, Modifier.width(PREVIEW_WIDTH).aspectRatio(16f / 9f), shape = BlazixShapes.small)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(list.first().title, style = Blazix.type.label.copy(color = Blazix.colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${list.size} chapters", style = Blazix.type.caption, maxLines = 1)
            }
            Icon(BlazixIcons.Down, if (open) "Hide chapters" else "Show chapters", tint = Blazix.colors.muted, modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = Gutter)) {
                itemsIndexed(list, key = { index, _ -> index }) { _, chapter ->
                    Column(Modifier.width(150.dp).clip(BlazixShapes.small).clickable { onChapter(chapter) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Thumbnail(chapter.picture ?: video.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = durationText(chapter.startMs / 1000))
                        Text(chapter.title, style = Blazix.type.caption.copy(color = Blazix.colors.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** How wide the first chapter's picture is in the row. */
private val PREVIEW_WIDTH = 72.dp

/** Videos shorter than this rarely have chapters, so their pages aren't read for them. */
private const val MIN_SECONDS = 240L
