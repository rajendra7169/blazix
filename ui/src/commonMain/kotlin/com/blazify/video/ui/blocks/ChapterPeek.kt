package com.blazify.video.ui.blocks

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import com.blazify.video.ui.blocks.clickable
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Set where a feed shows each video's chapters under its card, as Home does; null elsewhere. */
val LocalChapterPeek = compositionLocalOf<(@Composable (Item.Video) -> Unit)?> { null }

/** Chapters already looked up, by video id; an empty list for a video that has none. */
private val known = mutableStateMapOf<String, List<Chapter>>()

/** One page is read at a time, so the feed's pictures always have the connection first. */
private val reading = Semaphore(1)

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
        // Only a card that stays on screen is looked into: one flung past is gone before this ends,
        // so a fast scroll reads no pages at all and the pictures load first.
        delay(SETTLE_MS)
        val found = reading.withPermit { offScreen { engine.videoPage(id) }?.chapters } ?: return@produceState
        known[id] = found
        value = found
    }
    val list = chapters?.takeIf { it.size >= 2 } ?: return
    var open by remember(id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChapterStrip(list, video.picture, open, onToggle = { open = !open })
        AnimatedVisibility(open, enter = ChaptersOpen, exit = ChaptersClose) {
            SideRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = Gutter)) {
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

/**
 * The row the service's app puts under a video with chapters: how many there are, then their small
 * pictures side by side, as many as fit, and the arrow that opens all of them. [current], the chapter
 * playing on the video's page, is ringed.
 */
@Composable
fun ChapterStrip(chapters: List<Chapter>, fallback: String?, open: Boolean, onToggle: () -> Unit, current: Chapter? = null) {
    val accent = Blazix.colors.accent
    Row(
        Modifier.fillMaxWidth().clip(STRIP_SHAPE).background(Blazix.colors.surface).clickable(onClick = onToggle).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${chapters.size} chapters", style = Blazix.type.label.copy(color = Blazix.colors.text), maxLines = 1)
        LazyRow(Modifier.weight(1f), userScrollEnabled = false, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(chapters, key = { index, _ -> index }) { _, chapter ->
                val ring = if (chapter == current) Modifier.border(2.dp, accent, STRIP_PICTURE_SHAPE) else Modifier
                Thumbnail(chapter.picture ?: fallback, Modifier.width(STRIP_PICTURE).aspectRatio(16f / 9f).then(ring), shape = STRIP_PICTURE_SHAPE)
            }
        }
        Icon(BlazixIcons.Down, if (open) "Hide chapters" else "Show chapters", tint = Blazix.colors.muted, modifier = Modifier.size(22.dp).rotate(if (open) 180f else 0f))
    }
}

/** The chapters unroll down from the strip, and roll back up into it. */
val ChaptersOpen = expandVertically(tween(UNROLL_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(UNROLL_MS))
val ChaptersClose = shrinkVertically(tween(UNROLL_MS * 3 / 4, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(UNROLL_MS / 2))
private const val UNROLL_MS = 280

private val STRIP_SHAPE = RoundedCornerShape(14.dp)
private val STRIP_PICTURE_SHAPE = RoundedCornerShape(4.dp)
private val STRIP_PICTURE = 46.dp

/** How long a card stays on screen before its chapters are looked for. */
private const val SETTLE_MS = 600L

/** Videos shorter than this rarely have chapters, so their pages aren't read for them. */
private const val MIN_SECONDS = 240L
