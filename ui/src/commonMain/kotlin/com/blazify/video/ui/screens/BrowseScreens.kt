package com.blazify.video.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.ChannelTab
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.home.HomeShelf
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.library.SavedPlaylist
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.FeedSkeleton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

// The pages opened from a feed: a channel, a playlist, a topic, and all of one shelf.

/** The padding every scrolling page uses, so content lines up from screen to screen. */
internal val PagePadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)

/** Tabs that hold something other than a list of videos, channels or playlists. */
private val UNLISTED_TABS = setOf("Home", "Posts", "Community", "Search", "Store", "Membership")

@Composable
fun ChannelScreen(id: String, name: String?, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val services = services
    val library = rememberLibrary()
    val page = rememberLoad("page", id) { services.engine.channels.get(id) }
    val loaded = (page.state as? Load.Ready)?.value
    var tab by rememberKept("tab") { mutableStateOf<ChannelTab?>(null) }
    val content = rememberPaged(
        "content",
        listOf(loaded?.id, tab?.title),
        first = {
            val chosen = tab
            when {
                loaded == null -> null
                chosen == null -> loaded.opening
                else -> services.engine.channels.tab(id, chosen)
            }
        },
        more = { services.engine.channels.more(it) },
    )
    val list = rememberKept("list", tab?.title) { LazyListState() }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(loaded?.name ?: name.orEmpty(), { navigator.back() })
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // The list reads where the load is itself: it can be laid out again before this screen is, so
            // what the screen read a moment earlier may still say it is loading.
            when (val state = page.state) {
                Load.Loading -> item("loading") { FeedSkeleton() }
                Load.Failed -> item("failed") { ProblemState(onRetry = page::retry) }
                is Load.Ready -> {
                    val channel = state.value
                    channel.banner.firstOrNull()?.let { banner ->
                        item("banner") { Thumbnail(banner.url, Modifier.fillMaxWidth().aspectRatio(6.2f), shape = BlazixShapes.small) }
                    }
                    item("about") {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(72.dp)) {
                                Initial(channel.name, Modifier.size(72.dp))
                                AsyncImage(channel.avatar.firstOrNull()?.url, null, Modifier.size(72.dp).clip(CircleShape))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(channel.name, style = Blazix.type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(channel.handle, channel.subscribersText, channel.videosText).joinToString(" · "),
                                    style = Blazix.type.caption,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    item("follow") {
                        val followed = library.isSubscribed(channel.id)
                        ActionPill(
                            if (followed) BlazixIcons.Check else BlazixIcons.Heart,
                            if (followed) "Following" else "Follow",
                            { services.library.toggleSubscription(SavedChannel(channel.id, channel.name, channel.avatar.firstOrNull()?.url)) },
                            on = followed,
                        )
                    }
                    channel.description?.takeIf { it.isNotBlank() }?.let { text ->
                        item("description") { Text(text, style = Blazix.type.caption, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    }
                    item("tabs") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { Chip("Home", tab == null, { tab = null }) }
                            items(channel.tabs.filter { it.title !in UNLISTED_TABS }) { each ->
                                Chip(each.title, tab == each, { tab = each })
                            }
                        }
                    }
                    pagedFeed(content, layout, navigator::open, keyPrefix = "content:")
                }
            }
        }
    }
}

@Composable
fun PlaylistScreen(id: String, title: String?, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val services = services
    val library = rememberLibrary()
    val page = rememberLoad("page", id) { services.engine.playlists.get(id) }
    val loaded = (page.state as? Load.Ready)?.value
    val videos = rememberPaged("videos", loaded?.id, first = { loaded?.items }, more = { services.engine.playlists.more(it) })
    val list = rememberKept("list") { LazyListState() }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(loaded?.title ?: title.orEmpty(), { navigator.back() })
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (val state = page.state) {
                Load.Loading -> item("loading") { FeedSkeleton() }
                Load.Failed -> item("failed") { ProblemState(onRetry = page::retry) }
                is Load.Ready -> {
                    val playlist = state.value
                    item("cover") {
                        Thumbnail(playlist.cover.firstOrNull()?.url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.card, corner = playlist.sizeText)
                    }
                    item("about") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(playlist.title, style = Blazix.type.heading)
                            Text(listOfNotNull(playlist.ownerName, playlist.viewsText).joinToString(" · "), style = Blazix.type.caption)
                            playlist.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = Blazix.type.caption, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item("actions") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (videos.items.any { it is Item.Video }) {
                                ActionPill(BlazixIcons.Play, "Play all", { navigator.player.playAll(videos.items.filterIsInstance<Item.Video>()) })
                            }
                            val saved = library.isSaved(playlist.id)
                            ActionPill(
                                if (saved) BlazixIcons.SaveFilled else BlazixIcons.Save,
                                if (saved) "Saved" else "Save",
                                { services.library.togglePlaylist(SavedPlaylist.from(playlist)) },
                                on = saved,
                            )
                        }
                    }
                    pagedFeed(videos, layout, navigator::open, keyPrefix = "videos:")
                }
            }
        }
    }
}

@Composable
fun TopicScreen(topic: Topic, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val prefs = rememberPreferences()
    val services = services
    val shelves = rememberLoad("shelves", topic) { services.engine.topics.get(topic)?.takeIf { it.isNotEmpty() } }
    val list = rememberKept("list") { LazyListState() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(topic.title, { navigator.back() })
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            when (val state = shelves.state) {
                Load.Loading -> item("loading") { FeedSkeleton() }
                Load.Failed -> item("failed") { ProblemState(onRetry = shelves::retry) }
                is Load.Ready -> shelves(
                    state.value.map { HomeShelf(topic.title, it.title, it.items) },
                    layout,
                    navigator,
                    prefs.shortsInFeeds,
                )
            }
        }
    }
}

/** Everything on one shelf. */
@Composable
fun ShelfScreen(reason: String?, title: String, items: List<Item>, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val list = rememberKept("list") { LazyListState() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, { navigator.back() })
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            reason?.let { item("reason") { Text(it, style = Blazix.type.caption) } }
            feed(items, layout, navigator::open)
        }
    }
}
