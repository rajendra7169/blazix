package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.Moment
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.theme.Blazix

/**
 * Moments: the seconds of videos the person marked, with their notes, newest first.
 * Each opens its video at that second, can be shared as a link to it, or forgotten.
 */
@Composable
fun MomentsScreen(navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Moments", { navigator.back() })
        if (library.moments.isEmpty()) {
            EmptyState(
                BlazixIcons.Star,
                "No moments yet",
                "While a video plays, open its settings and pick Mark this moment. The second you marked, with your note, waits here and on the video's seek bar.",
            )
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(library.moments, key = { it.key }) { moment ->
                    MomentRow(
                        moment,
                        onOpen = { open(moment, navigator, services.playback) },
                        onShare = { services.share(moment.link) },
                        onForget = { services.library.forgetMoment(moment.key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MomentRow(moment: Moment, onOpen: () -> Unit, onShare: () -> Unit, onForget: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(moment.picture, Modifier.width(132.dp), corner = durationText(moment.atMs / 1000))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(moment.note.ifBlank { "At ${durationText(moment.atMs / 1000)}" }, style = Blazix.type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(moment.title, style = Blazix.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column {
            IconButton(BlazixIcons.Share, "Share this moment", onShare)
            IconButton(BlazixIcons.Trash, "Forget this moment", onForget)
        }
    }
}

/** Plays the moment's video from its second: the one open now jumps there, another opens there. */
private fun open(moment: Moment, navigator: Navigator, playback: Playback) {
    val seconds = moment.atMs / 1000
    val player = navigator.player
    if (player.video?.id?.value == moment.videoId) {
        playback.seekTo(moment.atMs)
        player.expand()
        return
    }
    val id = VideoId.of(moment.videoId) ?: return
    player.startAt = seconds
    navigator.open(
        Item.Video(
            id, moment.title, moment.channelName, null, null, null, null,
            listOfNotNull(moment.picture?.let { Image(it, null, null) }), isLive = false, isShort = false, badges = emptyList(),
        ),
    )
}
