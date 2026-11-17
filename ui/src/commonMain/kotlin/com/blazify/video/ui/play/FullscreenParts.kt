package com.blazify.video.ui.play

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.SideRow
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.look.PlayerStyle
import com.blazify.video.core.look.SeekBarStyle
import com.blazify.video.core.video.Storyboard
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * What the full-screen player shows beyond playing and seeking, as the service's app has it: the
 * title and channel along the top with autoplay, the video's own buttons along the bottom, and more
 * videos to go on to.
 */
class FullscreenExtras(
    val title: String,
    val channel: String?,
    val liked: Boolean,
    val disliked: Boolean,
    val saved: Boolean,
    val autoplay: Boolean,
    val onLike: () -> Unit,
    val onDislike: () -> Unit,
    val onComments: () -> Unit,
    val onSave: () -> Unit,
    val onShare: () -> Unit,
    val onMenu: () -> Unit,
    val onAutoplay: () -> Unit,
    /** Videos to go on to: the queue, then the related ones. */
    val more: List<Item.Video>,
    val onOpen: (Item.Video) -> Unit,
    /** True when the comments button opens a broadcast's live chat instead. */
    val liveChat: Boolean = false,
    /** True while the comments are open beside the picture. */
    val commentsOpen: Boolean = false,
)

/**
 * The full-screen controls: leave full screen, the title and channel, then autoplay, cast, captions
 * and settings along the top; previous, play and next in the middle; the time and "In this video"
 * over the bar, and under it the video's buttons in one pill with "More videos" and the next video's
 * picture on the right.
 */
@Composable
internal fun FullscreenControls(
    state: PlayerState,
    actions: PlayerActions,
    extras: FullscreenExtras,
    chapters: List<Chapter>,
    segments: List<Segment>,
    replays: List<Float>,
    style: PlayerStyle,
    seekStyle: SeekBarStyle,
    storyboard: Storyboard?,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onMoreVideos: () -> Unit,
    onChapters: () -> Unit,
    onLive: () -> Unit = {},
) {
    val playIcon = if (state.playing) BlazixIcons.Pause else BlazixIcons.Play
    val playLabel = if (state.playing) "Pause" else "Play"
    val room = cutoutRoom()
    // The shade covers the whole screen, edge to edge; only the buttons keep clear of the camera.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f))) {
        Box(Modifier.fillMaxSize().padding(start = room.side, top = room.top, end = room.side, bottom = room.bottom)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                actions.onFullscreen?.let { Bare(BlazixIcons.Down, "Leave full screen", it) }
                Column(Modifier.weight(1f).padding(start = 8.dp, end = 12.dp)) {
                    Text(extras.title, style = Blazix.type.title.copy(color = INK), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    extras.channel?.let { Text(it, style = Blazix.type.caption.copy(color = INK.copy(alpha = 0.75f)), maxLines = 1) }
                }
                AutoplaySwitch(extras.autoplay, extras.onAutoplay)
                CastButton(INK)
                actions.onCaptions?.let { Bare(BlazixIcons.Captions, if (actions.captionsOn) "Captions off" else "Captions on", it, on = actions.captionsOn) }
                actions.onSettings?.let { Bare(BlazixIcons.Settings, "Settings", it) }
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
                if (style != PlayerStyle.Minimal) actions.onPrevious?.let { RoundButton(BlazixIcons.Previous, "Previous", Modifier, 52, it) }
                PlayOrWait(state.loading, playIcon, playLabel, Modifier, 72, onToggle)
                if (style != PlayerStyle.Minimal) actions.onNext?.let { RoundButton(BlazixIcons.Next, "Next video", Modifier, 52, it) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.live) {
                        // Rewound, how far behind the live edge it plays; LIVE turns grey, and a tap goes back to the edge.
                        if (state.behindLive) Chip("-${durationText(state.behindLiveMs / 1000)}")
                        LivePill(behind = state.behindLive, onClick = onLive.takeIf { state.liveWindowMs > 0 })
                    } else {
                        Chip(if (state.durationMs > 0) "${durationText(state.positionMs / 1000)} / ${durationText(state.durationMs / 1000)}" else durationText(state.positionMs / 1000))
                    }
                    if (chapters.isNotEmpty()) {
                        val now = chapters.lastOrNull { it.startMs <= state.positionMs }?.title
                        Chip("${now ?: "In this video"}  ›", Modifier.widthIn(max = CHIP_WIDTH), onChapters)
                    }
                    Spacer(Modifier.weight(1f))
                    // Paused, the picture can be moved one frame at a time, to find the exact moment.
                    actions.onStepFrame?.takeIf { !state.playing && !state.live && !state.loading }?.let { step -> FrameStep(step) }
                    actions.onFullscreen?.let { leave ->
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = leave), contentAlignment = Alignment.Center) {
                            Icon(BlazixIcons.ExitFullscreen, "Leave full screen", tint = INK, modifier = Modifier.size(22.dp))
                        }
                    }
                }
                if (state.live && state.liveWindowMs == 0L) Spacer(Modifier.height(8.dp)) else SeekBar(state.forBar(), onSeek, Modifier.padding(horizontal = 8.dp), segments = segments, chapters = chapters, replays = replays, style = seekStyle, storyboard = storyboard)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Bare(if (extras.liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (extras.liked) "Liked" else "Like", extras.onLike, on = extras.liked)
                        Bare(if (extras.disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (extras.disliked) "Disliked" else "Dislike", extras.onDislike, on = extras.disliked)
                        Bare(BlazixIcons.Comment, if (extras.liveChat) "Live chat" else "Comments", extras.onComments)
                        Bare(if (extras.saved) BlazixIcons.SaveFilled else BlazixIcons.Save, "Save", extras.onSave, on = extras.saved)
                        Bare(BlazixIcons.Share, "Share", extras.onShare)
                        Bare(BlazixIcons.Dots, "More", extras.onMenu)
                    }
                    Spacer(Modifier.weight(1f))
                    extras.more.firstOrNull()?.let { next ->
                        Row(
                            Modifier.clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.5f)).clickable(onClick = onMoreVideos).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("More videos", style = Blazix.type.label.copy(color = INK))
                            Thumbnail(next.picture, Modifier.width(64.dp).aspectRatio(16f / 9f), shape = RoundedCornerShape(8.dp))
                        }
                    }
                }
            }
        }
    }
}

/** How far the full-screen buttons and panels keep from a camera cut into the screen. */
private class CutoutRoom(val side: Dp, val top: Dp, val bottom: Dp)

/**
 * The room a camera cut into the screen takes, held sideways at the left or the right: kept on both sides
 * alike, so the buttons stay centred on the screen.
 */
@Composable
private fun cutoutRoom(): CutoutRoom {
    val cutout = WindowInsets.displayCutout
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return with(density) {
        CutoutRoom(
            side = maxOf(cutout.getLeft(this, direction), cutout.getRight(this, direction)).toDp(),
            top = cutout.getTop(this).toDp(),
            bottom = cutout.getBottom(this).toDp(),
        )
    }
}

/**
 * More videos, risen from the foot of the full-screen player over a shade, as the service's app does
 * on a swipe up: one row of cards to go on to, without leaving full screen.
 */
@Composable
internal fun BoxScope.MoreVideosPanel(more: List<Item.Video>, onOpen: (Item.Video) -> Unit, onClose: () -> Unit) {
    val room = cutoutRoom()
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            // The shade reaches every edge; the row keeps clear of the camera.
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))))
            .padding(start = room.side, end = room.side, bottom = room.bottom)
            .padding(top = 48.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("More videos", style = Blazix.type.title.copy(color = INK), modifier = Modifier.weight(1f))
            Bare(BlazixIcons.Close, "Close", onClose)
        }
        SideRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), behind = Color.Black, arrowsAt = MORE_CARD * 9 / 32) {
            items(more, key = { it.id.value }) { video ->
                Column(Modifier.width(MORE_CARD).clip(BlazixShapes.small).clickable { onOpen(video) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Thumbnail(
                        video.picture,
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        shape = BlazixShapes.small,
                        corner = video.lengthSeconds?.let(::durationText),
                    )
                    Text(video.title, style = Blazix.type.label.copy(color = INK), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(video.channelName, video.viewsText).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = Blazix.type.caption.copy(color = INK.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** "In this video": the video's chapters down the right of the full-screen player, each a tap away. */
@Composable
internal fun BoxScope.ChaptersPanel(chapters: List<Chapter>, positionMs: Long, fallback: String?, onSeek: (Long) -> Unit, onClose: () -> Unit) {
    val current = chapters.lastOrNull { it.startMs <= positionMs }
    val room = cutoutRoom()
    Column(
        Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            // Its dark side reaches the screen's edge; the list keeps clear of the camera.
            .width(CHAPTERS_WIDTH + room.side)
            .background(Color.Black.copy(alpha = 0.88f))
            .padding(end = room.side, top = room.top, bottom = room.bottom)
            .padding(top = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("In this video", style = Blazix.type.title.copy(color = INK), modifier = Modifier.weight(1f))
            Bare(BlazixIcons.Close, "Close", onClose)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(chapters, key = { it.startMs }) { chapter ->
                val here = chapter == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (here) INK.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onSeek(chapter.startMs) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumbnail(chapter.picture ?: fallback, Modifier.width(112.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(chapter.title, style = Blazix.type.label.copy(color = INK), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(durationText(chapter.startMs / 1000), style = Blazix.type.caption.copy(color = Blazix.colors.accent))
                    }
                }
            }
        }
    }
}

/** A small dark pill of words over the picture, such as the time or the chapter. */
@Composable
private fun Chip(words: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(
        words,
        style = Blazix.type.label.copy(color = INK, fontSize = 13.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(BlazixShapes.pill)
            .background(Color.Black.copy(alpha = 0.5f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Autoplay on or off, as a small switch with play or pause on its knob. */
@Composable
private fun AutoplaySwitch(on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .size(width = 44.dp, height = 24.dp)
            .clip(BlazixShapes.pill)
            .background(if (on) Blazix.colors.accent.copy(alpha = 0.6f) else INK.copy(alpha = 0.3f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset(x = if (on) 22.dp else 2.dp).size(20.dp).clip(CircleShape).background(INK),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (on) BlazixIcons.Play else BlazixIcons.Pause, if (on) "Autoplay is on" else "Autoplay is off", tint = Color.Black, modifier = Modifier.size(12.dp))
        }
    }
}

/** A bare white icon on the picture, warm when on. */
@Composable
private fun Bare(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Blazix.colors.accent else INK, modifier = Modifier.size(22.dp))
    }
}

private val INK = Color(0xFFF7F4EF)
private val MORE_CARD = 240.dp
private val CHAPTERS_WIDTH = 360.dp
private val CHIP_WIDTH = 320.dp
