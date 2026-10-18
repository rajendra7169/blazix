package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.LibraryState
import com.blazify.video.ui.blocks.ContinueRail
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.PlaceRow
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.ShelfHeader
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.SavedList
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * Library: everything the person keeps on this device. Where they left off,
 * the channels they follow, their lists, and the ways to make the app theirs.
 */
@Composable
fun LibraryScreen(navigator: Navigator, devTools: (@Composable () -> Unit)?) {
    val library = rememberLibrary()
    val list = rememberKept("list") { LazyListState() }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item("title") { Text("Library", style = Blazix.type.display, modifier = Modifier.padding(top = 12.dp).riseIn(0)) }
        if (library.unfinished.isNotEmpty()) {
            item("continue") { ContinueRail(library.unfinished.take(12), { it.toItem()?.let(navigator::open) }, Modifier.riseIn(1)) }
        }
        if (library.subscriptions.isNotEmpty()) {
            item("following") {
                Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShelfHeader(null, "Following", onSeeAll = { navigator.open(Screen.Saved(SavedList.Subscriptions)) })
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(library.subscriptions, key = { it.id }) { channel ->
                            Column(
                                Modifier.width(72.dp).clickable { navigator.open(Screen.Channel(channel.id, channel.name)) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(Modifier.size(64.dp)) {
                                    Initial(channel.name, Modifier.size(64.dp))
                                    AsyncImage(channel.picture, null, Modifier.size(64.dp).clip(CircleShape))
                                }
                                Text(channel.name, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
        item("lists") {
            Group(Modifier.riseIn(3)) {
                SavedList.entries.forEach { each ->
                    PlaceRow(icon(each), each.title, countOf(library, each), { navigator.open(Screen.Saved(each)) })
                }
            }
        }
        item("yours-title") { SectionHeader("Make it yours", Modifier.padding(top = 4.dp)) }
        item("yours") {
            Group {
                PlaceRow(BlazixIcons.Palette, "Look & feel", "Theme, colours, layout and motion", { navigator.open(Screen.LookAndFeel) })
            }
        }
        item("developer-title") { SectionHeader("While Blazix is being built", Modifier.padding(top = 4.dp)) }
        item("developer") {
            Group {
                PlaceRow(BlazixIcons.Wrench, "Building blocks", "Every part of the design on one screen", { navigator.open(Screen.BuildingBlocks) })
            }
        }
        devTools?.let { tools -> item("tools") { tools() } }
    }
}

/** A rounded card holding rows. */
@Composable
private fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) { content() }
}

private fun icon(list: SavedList) = when (list) {
    SavedList.History -> BlazixIcons.History
    SavedList.Liked -> BlazixIcons.Heart
    SavedList.WatchLater -> BlazixIcons.Later
    SavedList.Subscriptions -> BlazixIcons.Check
    SavedList.Playlists -> BlazixIcons.Save
}

private fun itemsOf(library: LibraryState, list: SavedList): List<Item> = when (list) {
    SavedList.History -> library.history.mapNotNull { it.toItem() }
    SavedList.Liked -> library.liked.mapNotNull { it.toItem() }
    SavedList.WatchLater -> library.watchLater.mapNotNull { it.toItem() }
    SavedList.Subscriptions -> library.subscriptions.map { it.toItem() }
    SavedList.Playlists -> library.playlists.map { it.toItem() }
}

private fun countOf(library: LibraryState, list: SavedList): String {
    val count = itemsOf(library, list).size
    val noun = when (list) {
        SavedList.Subscriptions -> if (count == 1) "channel" else "channels"
        SavedList.Playlists -> if (count == 1) "playlist" else "playlists"
        else -> if (count == 1) "video" else "videos"
    }
    return if (count == 0) "Nothing yet" else "$count $noun"
}

/** One of the library's lists, newest first. History can be cleared from here. */
@Composable
fun SavedScreen(list: SavedList, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val services = services
    val library = rememberLibrary()
    val items = itemsOf(library, list)
    val state = rememberKept("list") { LazyListState() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(list.title, { navigator.back() }) {
            if (list == SavedList.History && items.isNotEmpty()) {
                Text(
                    "Clear",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { services.library.clearHistory() }.padding(12.dp, 8.dp),
                )
            }
        }
        LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (items.isEmpty()) {
                item("empty") { EmptyState(icon(list), emptyTitle(list), emptyHelp(list)) }
            } else {
                feed(items, layout, navigator::open)
            }
        }
    }
}

private fun emptyTitle(list: SavedList) = when (list) {
    SavedList.History -> "Nothing watched yet"
    SavedList.Liked -> "No liked videos yet"
    SavedList.WatchLater -> "Nothing saved for later"
    SavedList.Subscriptions -> "Not following anyone yet"
    SavedList.Playlists -> "No saved playlists"
}

private fun emptyHelp(list: SavedList) = when (list) {
    SavedList.History -> "Videos you watch show up here, with where you stopped. It stays on this device."
    SavedList.Liked -> "Tap Like under any video to keep it here."
    SavedList.WatchLater -> "Tap Watch later under any video to come back to it."
    SavedList.Subscriptions -> "Follow a channel from its page or a video's, and its new uploads come to Home. No account needed."
    SavedList.Playlists -> "Save any playlist from its page to find it here."
}

/**
 * Offline: videos downloaded to watch without a connection. They stay inside
 * Blazix and play at the quality chosen when downloading.
 */
@Composable
fun OfflineScreen(navigator: Navigator) {
    val list = rememberKept("list") { LazyListState() }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item("title") { Text("Offline", style = Blazix.type.display, modifier = Modifier.padding(top = 12.dp).riseIn(0)) }
        item("storage") {
            Row(
                Modifier.fillMaxWidth().riseIn(1).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("On this device", style = Blazix.type.title)
                    Text("0 videos · 0 MB", style = Blazix.type.caption)
                }
                Text("Max quality", style = Blazix.type.label.copy(color = Blazix.colors.accent))
            }
        }
        item("downloading") { SectionHeader("Downloading") }
        item("downloading-empty") { Text("Nothing downloading.", style = Blazix.type.caption) }
        item("ready") { SectionHeader("Ready to watch offline") }
        item("empty") {
            EmptyState(
                BlazixIcons.Offline,
                "Nothing saved for offline yet",
                "Download any video from its page, up to the best quality it has. It plays here with no internet, and it stays inside Blazix.",
                Modifier.riseIn(2),
            )
        }
    }
}
