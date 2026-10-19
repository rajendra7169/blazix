package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.download.DownloadState
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.MyPlaylist
import com.blazify.video.core.library.PlaylistOrder
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.ContinueRail
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.NameDialog
import com.blazify.video.ui.blocks.PlaceRow
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.ShelfHeader
import com.blazify.video.ui.blocks.ShortTile
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.blocks.videosText
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.SavedList
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.frame.localDay
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.frame.watchedText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Library: everything the person keeps on this device. Where they left off,
 * the channels they follow, their lists, and the ways to make the app theirs.
 */
@Composable
fun LibraryScreen(navigator: Navigator, devTools: (@Composable () -> Unit)?) {
    val services = services
    val library = rememberLibrary()
    val account = rememberAccount()
    val list = rememberKept("list") { LazyListState() }
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameDialog("New playlist", "", "Create", onDone = { name ->
            navigator.open(Screen.MyPlaylist(services.library.createPlaylist(name, null)))
            naming = false
        }, onDismiss = { naming = false })
    }
    var filling by remember { mutableStateOf(false) }
    if (filling) FillTimeSheet(onPlay = { videos -> navigator.player.playAll(videos) }, onClose = { filling = false })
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
                PlaceRow(BlazixIcons.Timer, "Fill my time", "A queue that fits the minutes you have", { filling = true })
                PlaceRow(
                    BlazixIcons.Star,
                    "Moments",
                    if (library.moments.isEmpty()) "Seconds you mark in videos, with notes" else "${library.moments.size} marked",
                    { navigator.open(Screen.Moments) },
                )
                // With the Offline tab taken out of the bar, downloads open from here.
                if (Tab.Offline.name in Blazix.appearance.hiddenTabs) {
                    PlaceRow(BlazixIcons.Offline, "Downloads", "Videos kept to watch with no connection", { navigator.open(Screen.Root(Tab.Offline)) })
                }
            }
        }
        item("mine-title") {
            SectionHeader("Your playlists", Modifier.padding(top = 4.dp), action = "New playlist", onAction = { naming = true })
        }
        if (library.myPlaylists.isEmpty()) {
            item("mine-empty") {
                Text("Make playlists of your own: tap Save under any video and pick New playlist.", style = Blazix.type.caption)
            }
        } else {
            items(library.myPlaylists, key = { "mine:" + it.id }) { playlist ->
                MyPlaylistRow(playlist) { navigator.open(Screen.MyPlaylist(playlist.id)) }
            }
        }
        item("yours-title") { SectionHeader("Make it yours", Modifier.padding(top = 4.dp)) }
        item("yours") {
            Group {
                PlaceRow(BlazixIcons.Music, "Music", "Songs, albums, artists and the words to songs", { navigator.open(Screen.Music) })
                PlaceRow(BlazixIcons.Person, "Account", account?.name ?: if (account != null) "Signed in" else "Not signed in", { navigator.open(Screen.Account) })
                PlaceRow(BlazixIcons.Palette, "Look & feel", "Theme, colours, layout and motion", { navigator.open(Screen.LookAndFeel) })
                PlaceRow(BlazixIcons.Settings, "Settings", "Playing, feeds, downloads and privacy", { navigator.open(Screen.Settings) })
                val today = localDay()
                PlaceRow(
                    BlazixIcons.Later,
                    "Time watched",
                    "Today ${watchedText(library.watchedOn(today))} · this week ${watchedText(library.watchedInWeekTo(today))}",
                    { navigator.open(Screen.Settings) },
                )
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
        var grouping by remember { mutableStateOf(false) }
        if (grouping) ChannelGroupsSheet(onClose = { grouping = false })
        ScreenHeader(list.title, { navigator.back() }) {
            // The channels followed can be put in groups, which show as chips over the subscriptions.
            if (list == SavedList.Subscriptions && items.isNotEmpty()) {
                Text(
                    "Groups",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { grouping = true }.padding(12.dp, 8.dp),
                )
            }
            if (list == SavedList.History && items.isNotEmpty()) {
                Text(
                    "Clear",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { services.library.clearHistory() }.padding(12.dp, 8.dp),
                )
            }
        }
        // A long list can be searched, by title or channel.
        var typed by rememberKept("typed") { mutableStateOf("") }
        val videos = list == SavedList.History || list == SavedList.Liked || list == SavedList.WatchLater
        // History keeps videos and short videos apart, with a switch between them at the top.
        val split = list == SavedList.History && items.any { it is Item.Video && it.isShort }
        var shortsShown by rememberKept("shorts") { mutableStateOf(false) }
        val part = if (!split) items else items.filter { (it is Item.Video && it.isShort) == shortsShown }
        val shown = if (typed.isBlank()) part else part.filter { item -> words(item).any { it.contains(typed.trim(), ignoreCase = true) } }
        LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (split) {
                item("switch") {
                    val shortCount = items.count { it is Item.Video && it.isShort }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Videos · ${items.size - shortCount}", !shortsShown, { shortsShown = false })
                        Chip("Shorts · $shortCount", shortsShown, { shortsShown = true })
                    }
                }
            }
            if (items.size > SEARCHABLE) {
                item("search") { ListSearch(typed, { typed = it }) }
            }
            if (items.isEmpty()) {
                item("empty") { EmptyState(icon(list), emptyTitle(list), emptyHelp(list)) }
            } else if (shown.isEmpty()) {
                item("none") { EmptyState(BlazixIcons.Search, "Nothing here matches", "Try other words.") }
            } else if (split && shortsShown) {
                // Short videos stand upright, three to a row; each opens in the short-video player.
                val shorts = shown.filterIsInstance<Item.Video>()
                items(shorts.chunked(3), key = { row -> "shorts:" + row.first().id.value }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { short -> ShortTile(short, { navigator.open(short) }, Modifier.weight(1f), fill = true) }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            } else if (videos) {
                // Each video can be taken out of the list on its own.
                items(shown.filterIsInstance<Item.Video>(), key = { it.id.value }) { video ->
                    Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                        VideoRow(video, { navigator.open(video) }, Modifier.weight(1f))
                        IconButton(BlazixIcons.Close, "Take out of ${list.title}", {
                            when (list) {
                                SavedList.History -> services.library.removeFromHistory(video.id.value)
                                SavedList.Liked -> services.library.removeLike(video.id.value)
                                else -> services.library.removeFromWatchLater(video.id.value)
                            }
                        }, tint = Blazix.colors.muted)
                    }
                }
            } else {
                feed(shown, layout, navigator::open)
            }
        }
    }
}

/** A list longer than this gets a search field. */
private const val SEARCHABLE = 8

/** The words a saved item can be found by. */
private fun words(item: Item): List<String> = when (item) {
    is Item.Video -> listOfNotNull(item.title, item.channelName)
    is Item.Channel -> listOf(item.name)
    is Item.Playlist -> listOfNotNull(item.title, item.channelName)
}

/** A search field over a list. */
@Composable
private fun ListSearch(text: String, onChange: (String) -> Unit) {
    val colors = Blazix.colors
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(BlazixShapes.pill).background(colors.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(BlazixIcons.Search, null, tint = colors.muted, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("Search this list", style = Blazix.type.body.copy(color = colors.faint))
            BasicTextField(text, onChange, singleLine = true, textStyle = Blazix.type.body, cursorBrush = SolidColor(colors.accent), modifier = Modifier.fillMaxWidth())
        }
        if (text.isNotEmpty()) IconButton(BlazixIcons.Close, "Clear", { onChange("") }, tint = colors.muted)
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
    val services = services
    val downloads = services.downloads
    val items = rememberDownloads()
    val live by (downloads?.progress ?: NO_PROGRESS).collectAsState()
    val list = rememberKept("list") { LazyListState() }
    var removing by remember { mutableStateOf<DownloadItem?>(null) }
    val prefs = rememberPreferences()
    // The person's own downloads, and apart from them the ones Offline picks made.
    val ready = items.filter { it.isDone && !it.picked }
    val picked = items.filter { it.isDone && it.picked }
    val waiting = items.filter { !it.isDone && !it.picked }
    val picking = items.filter { !it.isDone && it.picked }

    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("title") { Text("Offline", style = Blazix.type.display, modifier = Modifier.padding(top = 12.dp).riseIn(0)) }
        item("storage") {
            Row(
                Modifier.fillMaxWidth().riseIn(1).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("On this device", style = Blazix.type.title)
                    Text("${videosText(ready.size + picked.size)} · ${sizeText(items.sumOf { live[it.id] ?: it.bytesDone })}", style = Blazix.type.caption)
                }
                Text("Inside Blazix", style = Blazix.type.label.copy(color = Blazix.colors.accent))
            }
        }
        if (waiting.isNotEmpty()) {
            item("downloading") { SectionHeader("Downloading") }
            items(waiting, key = { "down:" + it.id }) { item ->
                DownloadRow(item, live[item.id] ?: item.bytesDone, onPause = { downloads?.pause(item.id) }, onResume = { downloads?.resume(item.id) }, onRemove = { removing = item })
            }
        }
        // Offline picks: videos picked for the person, ready with no connection; or the way to turn them on.
        if (services.offlinePicks != null) {
            if (!prefs.offlinePicks) {
                item("picks-offer") {
                    Column(
                        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.accent.copy(alpha = 0.12f)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Never be without something to watch", style = Blazix.type.title)
                        Text(
                            "Offline picks downloads videos picked for you that you haven't watched yet, on Wi-Fi, so there's always something ready on a bus, a train or when the network drops. Watched ones make room for new ones.",
                            style = Blazix.type.caption,
                        )
                        PrimaryButton("Turn on Offline picks", {
                            services.preferences.update { it.copy(offlinePicks = true) }
                            services.offlinePicks?.invoke(true)
                        })
                    }
                }
            } else {
                item("picks") {
                    SectionHeader(
                        "Picked for you",
                        Modifier.padding(top = 4.dp),
                        action = "Refresh",
                        onAction = { services.refreshPicks?.invoke() },
                    )
                }
                item("picks-help") {
                    Text(
                        "${prefs.offlinePicksCount} videos you haven't watched, at ${prefs.offlinePicksHeight}p${if (prefs.offlinePicksWifiOnly) ", on Wi-Fi" else ""}. Watched ones make room for new ones.",
                        style = Blazix.type.caption,
                    )
                }
                items(picking, key = { "picking:" + it.id }) { item ->
                    DownloadRow(item, live[item.id] ?: item.bytesDone, onPause = { downloads?.pause(item.id) }, onResume = { downloads?.resume(item.id) }, onRemove = { downloads?.remove(item.id) })
                }
                items(picked, key = { "picked:" + it.id }) { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        item.toItem()?.let { video -> VideoRow(video, { navigator.open(video) }, Modifier.weight(1f)) }
                        IconButton(BlazixIcons.Close, "Let this pick go", { downloads?.remove(item.id) }, tint = Blazix.colors.muted)
                    }
                }
                if (picking.isEmpty() && picked.isEmpty()) {
                    item("picks-empty") { Text("Picks download the next time the phone is on Wi-Fi.", style = Blazix.type.caption) }
                }
            }
        }
        item("ready") { SectionHeader("Ready to watch offline") }
        if (ready.isEmpty()) {
            item("empty") {
                EmptyState(
                    BlazixIcons.Offline,
                    "Nothing saved for offline yet",
                    "Tap Download under any video or short video. It plays here with no internet, and it stays inside Blazix.",
                    Modifier.riseIn(2),
                )
            }
        } else {
            items(ready, key = { "ready:" + it.id }) { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    item.toItem()?.let { video ->
                        VideoRow(video, { navigator.open(video) }, Modifier.weight(1f))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(sizeText(item.bytesDone), style = Blazix.type.caption)
                        item.height.takeIf { it > 0 && !item.audioOnly }?.let { Text("${it}p", style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
                        if (item.audioOnly) Text("Sound", style = Blazix.type.caption.copy(color = Blazix.colors.accent))
                        IconButton(BlazixIcons.Close, "Remove download", { removing = item }, tint = Blazix.colors.muted)
                    }
                }
            }
        }
    }
    removing?.let { item ->
        ConfirmDialog(
            "Remove this download?",
            "\"${item.title}\" goes from this device. You can download it again any time.",
            "Remove",
            onConfirm = {
                downloads?.remove(item.id)
                removing = null
            },
            onDismiss = { removing = null },
        )
    }
}

/** A download under way: its picture, title, how far it is, and pause or carry on. */
@Composable
private fun DownloadRow(item: DownloadItem, done: Long, onPause: () -> Unit, onResume: () -> Unit, onRemove: () -> Unit) {
    val fraction = if (item.bytesTotal > 0) (done.toFloat() / item.bytesTotal).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(item.picture ?: "https://i.ytimg.com/vi/${item.id}/hqdefault.jpg", Modifier.width(120.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(BlazixShapes.pill).background(Blazix.colors.line)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Blazix.colors.accent))
            }
            val state = when (item.state) {
                DownloadState.Downloading -> "${(fraction * 100).toInt()}% · ${sizeText(done)} of ${sizeText(item.bytesTotal)}"
                DownloadState.Queued -> "Waiting its turn"
                DownloadState.Paused -> "Paused at ${(fraction * 100).toInt()}%"
                DownloadState.Failed -> item.problem ?: "The download stopped"
                DownloadState.Done -> "Downloaded"
            }
            Text(state, style = Blazix.type.caption)
        }
        if (item.state == DownloadState.Downloading || item.state == DownloadState.Queued) {
            IconButton(BlazixIcons.Pause, "Pause", onPause)
        } else {
            IconButton(BlazixIcons.Play, "Carry on", onResume)
        }
        IconButton(BlazixIcons.Close, "Cancel", onRemove, tint = Blazix.colors.muted)
    }
}

/** 1536 as "1.5 KB", 734003200 as "700 MB". */
fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "${((bytes * 10) shr 30) / 10.0} GB"
    bytes >= 1L shl 20 -> "${bytes shr 20} MB"
    bytes >= 1L shl 10 -> "${bytes shr 10} KB"
    else -> "$bytes B"
}

private val NO_PROGRESS = MutableStateFlow(emptyMap<String, Long>())

/** One of the person's playlists in a list: its cover, name and size. */
@Composable
private fun MyPlaylistRow(playlist: MyPlaylist, onClick: () -> Unit) {
    val press = rememberPress()
    Row(
        Modifier.fillMaxWidth().pressScale(press, 0.98f).clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(playlist.picture, Modifier.width(120.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = playlist.videos.size.toString())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(playlist.name, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(videosText(playlist.videos.size), style = Blazix.type.caption)
        }
    }
}

/** A playlist the person made: play it, rename it, take videos out, or delete it. */
@Composable
fun MyPlaylistScreen(id: String, navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val playlist = library.myPlaylist(id)
    var editing by rememberKept("editing") { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    val list = rememberKept("list") { LazyListState() }
    val layout = Blazix.appearance.cards
    // Videos in it already watched to the end, to take out in one go.
    val finished = remember(library.history, playlist) {
        val done = library.history.filter { it.lengthSeconds != null && !it.isUnfinished && it.positionSeconds > 0 }.mapTo(HashSet()) { it.id }
        playlist?.videos.orEmpty().filter { it.id in done }.mapTo(HashSet()) { it.id }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(playlist?.name ?: "Playlist", { navigator.back() }) {
            if (playlist != null && playlist.videos.isNotEmpty()) {
                Text(
                    if (editing) "Done" else "Edit",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { editing = !editing }.padding(12.dp, 8.dp),
                )
            }
        }
        if (playlist == null) {
            EmptyState(BlazixIcons.Save, "This playlist is gone", "It was deleted.")
            return@Column
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item("cover") {
                Thumbnail(playlist.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.card, corner = videosText(playlist.videos.size))
            }
            item("name") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(playlist.name, style = Blazix.type.heading)
                    // How long it all takes, from the videos whose length is known.
                    val seconds = playlist.videos.sumOf { it.lengthSeconds ?: 0 }
                    if (seconds > 0) Text("${videosText(playlist.videos.size)} · ${durationText(seconds)} in all", style = Blazix.type.caption)
                }
            }
            item("actions") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (playlist.videos.isNotEmpty()) {
                        item { ActionPill(BlazixIcons.Play, "Play all", { navigator.player.playAll(playlist.videos.mapNotNull { it.toItem() }) }) }
                        item { ActionPill(BlazixIcons.Shuffle, "Shuffle", { navigator.player.playAll(playlist.videos.shuffled().mapNotNull { it.toItem() }) }) }
                        item { ActionPill(BlazixIcons.Tune, "Sort", { sorting = true }) }
                    }
                    if (editing && finished.isNotEmpty()) {
                        item { ActionPill(BlazixIcons.Check, "Take out ${finished.size} watched", { services.library.removeVideosFromPlaylist(id, finished) }) }
                    }
                    item { ActionPill(BlazixIcons.Palette, "Rename", { renaming = true }) }
                    item { ActionPill(BlazixIcons.Close, "Delete", { deleting = true }) }
                }
            }
            when {
                playlist.videos.isEmpty() -> item("empty") {
                    EmptyState(BlazixIcons.Save, "Nothing here yet", "Tap Save under any video and pick this playlist.")
                }
                editing -> itemsIndexed(playlist.videos, key = { _, saved -> "edit:" + saved.id }) { index, saved ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        saved.toItem()?.let { VideoRow(it, {}, Modifier.weight(1f)) }
                        Column {
                            // Earlier and later move a video one place at a time.
                            if (index > 0) IconButton(BlazixIcons.Up, "Move earlier", { services.library.moveInPlaylist(id, saved.id, -1) }, tint = Blazix.colors.muted)
                            if (index < playlist.videos.lastIndex) IconButton(BlazixIcons.Down, "Move later", { services.library.moveInPlaylist(id, saved.id, 1) }, tint = Blazix.colors.muted)
                        }
                        IconButton(BlazixIcons.Close, "Take out of this playlist", { services.library.removeFromPlaylist(id, saved.id) }, tint = Blazix.colors.muted)
                    }
                }
                else -> feed(playlist.videos.mapNotNull { it.toItem() }, layout, navigator::open)
            }
        }
    }
    if (sorting) {
        SortSheet(onPick = { order ->
            services.library.sortPlaylist(id, order)
            sorting = false
        }, onClose = { sorting = false })
    }
    if (renaming) {
        NameDialog("Rename playlist", playlist?.name.orEmpty(), "Save", onDone = { name ->
            services.library.renamePlaylist(id, name)
            renaming = false
        }, onDismiss = { renaming = false })
    }
    if (deleting) {
        ConfirmDialog("Delete this playlist?", "The videos stay on the service; only this list goes.", "Delete", onConfirm = {
            deleting = false
            services.library.deletePlaylist(id)
            navigator.back()
        }, onDismiss = { deleting = false })
    }
}

/** The orders a playlist of the person's own can be put in, to pick one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(onPick: (PlaylistOrder) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Sort", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            PlaylistOrder.entries.forEach { order ->
                Text(
                    order.title,
                    style = Blazix.type.body,
                    modifier = Modifier.fillMaxWidth().clickable { onPick(order) }.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }
}
