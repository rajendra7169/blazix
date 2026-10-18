package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/** A video given the whole width: big picture, then its title and details. */
@Composable
fun VideoCard(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier, why: String? = null) {
    val press = rememberPress()
    Column(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Thumbnail(
            video.picture,
            Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = BlazixShapes.card,
            corner = video.cornerLabel(),
            badge = video.badges.firstOrNull { it in HIGHLIGHT_BADGES },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Initial(video.channelName, Modifier.size(36.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.metaLine(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                why?.let {
                    Text(
                        "Why this? $it",
                        style = Blazix.type.caption.copy(color = Blazix.colors.text.copy(alpha = 0.85f)),
                        modifier = Modifier.padding(top = 4.dp)
                            .background(Blazix.colors.raised, BlazixShapes.pill)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** A video in a list: picture on the left, words on the right. */
@Composable
fun VideoRow(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Thumbnail(
            video.picture,
            Modifier.width(160.dp).aspectRatio(16f / 9f),
            shape = BlazixShapes.small,
            corner = video.cornerLabel(),
        )
        Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(video.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
            video.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(video.metaLine(withChannel = false), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A channel in a list, with its picture, handle and size. */
@Composable
fun ChannelRow(channel: Item.Channel, onClick: () -> Unit, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp)) {
            Initial(channel.name, Modifier.size(56.dp))
            AsyncImage(channel.thumbnails.firstOrNull()?.url, null, Modifier.size(56.dp).clip(CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(channel.name, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(channel.handle, channel.subscribersText).joinToString(" · "), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

/** A playlist in a list: its picture with the number of videos on it. */
@Composable
fun PlaylistRow(playlist: Item.Playlist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Thumbnail(
            playlist.thumbnails.firstOrNull()?.url,
            Modifier.width(160.dp).aspectRatio(16f / 9f),
            shape = BlazixShapes.small,
            corner = playlist.sizeText,
        )
        Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(playlist.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(playlist.channelName, "Playlist").joinToString(" · "), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A circle with the first letter of a name, standing in until a picture arrives. */
@Composable
fun Initial(name: String?, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(nameColor(name)), contentAlignment = Alignment.Center) {
        Text(
            name?.trim()?.firstOrNull()?.uppercase() ?: "",
            // The circle is a pale colour in light and dark mode alike, so its
            // letter is always dark ink.
            style = Blazix.type.heading.copy(color = INITIAL_INK, fontSize = Blazix.type.title.fontSize),
        )
    }
}

private val INITIAL_INK = Color(0xFF1A1A1C)

private val HIGHLIGHT_BADGES = setOf("4K", "8K", "HDR", "LIVE", "New")

private fun Item.Video.cornerLabel(): String? = when {
    isLive -> "LIVE"
    lengthSeconds != null -> durationText(lengthSeconds!!)
    else -> null
}

/** A video in a grid: picture on top, two lines of title under it. */
@Composable
fun VideoTile(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Column(
        modifier
            .pressScale(press, 0.97f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Thumbnail(video.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = video.cornerLabel())
        Text(video.title, style = Blazix.type.title.copy(fontSize = Blazix.type.label.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(video.metaLine(withChannel = false), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Videos laid out the way the person chose in Look & Feel: large cards, a list
 * of rows, or a two-column grid. Every screen that lists videos uses this, so
 * one choice changes them all. [startIndex] carries the rise-in order on from
 * whatever sits above.
 */
@Composable
fun VideoFeed(videos: List<Item.Video>, onOpen: (Item.Video) -> Unit, modifier: Modifier = Modifier, startIndex: Int = 0) {
    val layout = Blazix.appearance.cards
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (layout == CardLayout.Large) 22.dp else 14.dp)) {
        when (layout) {
            CardLayout.Large -> videos.forEachIndexed { i, v -> VideoCard(v, { onOpen(v) }, Modifier.riseIn(startIndex + i)) }
            CardLayout.List -> videos.forEachIndexed { i, v -> VideoRow(v, { onOpen(v) }, Modifier.riseIn(startIndex + i)) }
            CardLayout.Grid -> videos.chunked(2).forEachIndexed { i, pair ->
                Row(Modifier.riseIn(startIndex + i), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { v -> VideoTile(v, { onOpen(v) }, Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}
