package com.blazify.video.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.ChannelRow
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.metaLine
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.PlayerBox
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlin.math.abs

/**
 * A video's page: the player, what the video is, the person's own actions on
 * it, its channel, its description and what to watch next. It picks up where
 * the person stopped last time, and remembers where they are as they watch.
 */
@Composable
fun WatchScreen(video: Item.Video, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val services = services
    val id = video.id.value
    val library = rememberLibrary()
    val playback = services.playback
    val player by playback.state.collectAsState()
    val page = rememberLoad("page", id) { services.engine.videoPage(id) }
    val loaded = (page.state as? Load.Ready)?.value

    LaunchedEffect(id) {
        val before = services.library.current.history.firstOrNull { it.id == id }
        services.library.watched(SavedVideo.from(video))
        playback.load(id, before?.takeIf { it.isUnfinished }?.positionSeconds ?: 0, loop = false)
    }
    // Notes where the person is every few seconds, and once more when they leave.
    LaunchedEffect(id) {
        var noted = -1L
        playback.state.collect { now ->
            if (now.id == id && now.durationMs > 0) {
                val seconds = now.positionMs / 1000
                if (abs(seconds - noted) >= 5) {
                    noted = seconds
                    services.library.progress(id, seconds, now.durationMs / 1000)
                }
            }
        }
    }
    DisposableEffect(id) {
        onDispose {
            val now = playback.state.value
            if (now.id == id) {
                services.library.progress(id, now.positionMs / 1000, now.durationMs / 1000)
                playback.pause()
            }
        }
    }

    val related = rememberPaged(
        "related",
        loaded?.id,
        first = { loaded?.related ?: Page(emptyList(), null) },
        more = { services.engine.videos.moreRelated(it) },
    )
    val saved = SavedVideo.from(video)
    val list = rememberKept("list") { LazyListState() }
    var saving by remember { mutableStateOf(false) }
    if (saving) SaveSheet(saved, onDismiss = { saving = false })

    Column(Modifier.fillMaxSize()) {
        PlayerBox(player.takeIf { it.id == id } ?: player.copy(loading = true), playback, Modifier.fillMaxWidth().aspectRatio(16f / 9f), onBack = { navigator.back() })
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("title") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(loaded?.title ?: video.title, style = Blazix.type.heading, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val meta = loaded?.let { listOfNotNull(it.viewsText, it.relativeDateText).joinToString(" · ") } ?: video.metaLine(withChannel = false)
                    Text(meta, style = Blazix.type.caption)
                }
            }
            item("actions") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        val liked = library.isLiked(id)
                        ActionPill(
                            if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart,
                            loaded?.likesText?.takeIf { !liked } ?: if (liked) "Liked" else "Like",
                            { services.library.toggleLike(saved) },
                            on = liked,
                        )
                    }
                    item {
                        val kept = library.isInWatchLater(id) || library.myPlaylists.any { it.has(id) }
                        ActionPill(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Saved" else "Save", { saving = true }, on = kept)
                    }
                    item { ActionPill(BlazixIcons.Offline, "Download soon", {}, enabled = false) }
                }
            }
            item("channel") {
                val channel = loaded?.channel
                if (channel == null) {
                    Shimmer(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(BlazixShapes.card).aspectRatio(5.5f))
                } else {
                    val followed = library.isSubscribed(channel.id)
                    ChannelRow(
                        Item.Channel(channel.id, channel.name, null, channel.subscribersText, null, channel.thumbnails),
                        { navigator.open(Screen.Channel(channel.id, channel.name)) },
                    ) {
                        Chip(if (followed) "Following" else "Follow", followed, { services.library.toggleSubscription(SavedChannel.from(channel)) })
                    }
                }
            }
            loaded?.description?.takeIf { it.isNotBlank() }?.let { text ->
                item("description") { Description(text) }
            }
            item("next") { SectionHeader("Up next") }
            pagedFeed(related, layout, navigator::open, keyPrefix = "related:")
        }
    }
}

/** The description, three lines until tapped, then all of it. */
@Composable
private fun Description(text: String) {
    var open by rememberKept("description") { mutableStateOf(false) }
    Text(
        text,
        style = Blazix.type.body.copy(color = Blazix.colors.muted),
        maxLines = if (open) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable { open = !open }
            .padding(14.dp)
            .animateContentSize(),
    )
}
