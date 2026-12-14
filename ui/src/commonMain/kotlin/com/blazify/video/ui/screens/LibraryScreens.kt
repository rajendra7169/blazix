package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.SideRow
import com.blazify.video.ui.blocks.keepsTypedKeys
import com.blazify.video.ui.play.PlayingList
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.blocks.StackedThumbnail
import com.blazify.video.ui.blocks.ShortsGrid
import com.blazify.video.ui.frame.rememberConnected
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.core.library.PlaylistLinks
import com.blazify.video.ui.blocks.ToggleRow
import com.blazify.video.core.settings.Preferences
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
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
import com.blazify.video.core.account.Account
import com.blazify.video.ui.frame.LocalWide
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
import com.blazify.video.ui.blocks.NewPlaylistAsk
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
import com.blazify.video.ui.blocks.WideShortsShelf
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
import com.blazify.video.ui.frame.rememberReminders
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.frame.watchedText
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.blazify.video.ui.blocks.Selection
import com.blazify.video.ui.blocks.SelectionBar
import com.blazify.video.ui.blocks.LocalSelection
import com.blazify.video.ui.blocks.PickedMark
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.statusBarsPadding

/**
 * Library: everything the person keeps on this device. Where they left off,
 * the channels they follow, their lists, and the ways to make the app theirs.
 */
@Composable
fun LibraryScreen(navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val account = rememberAccount()
    val list = rememberKept("list") { LazyListState() }
    var naming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    if (naming) NewPlaylistAsk(navigator, scope, onClose = { naming = false }, onProblem = { problem = it })
    var linking by remember { mutableStateOf(false) }
    if (linking) MakeFromLinksSheet(navigator, onClose = { linking = false })
    var filling by remember { mutableStateOf(false) }
    if (filling) FillTimeSheet(onPlay = { videos -> navigator.player.playList(PlayingList("Fill my time", videos)) }, onClose = { filling = false })
    if (LocalWide.current) {
        WideYou(
            navigator,
            account,
            list,
            following = { FollowingShelf(library, navigator) },
            playlists = { PlaylistsShelf(shelfPlaylists(library), navigator, onNew = { naming = true }, onLinks = { linking = true }) },
            places = {
                Group {
                    PlaceRow(icon(SavedList.Subscriptions), SavedList.Subscriptions.title, countOf(library, SavedList.Subscriptions), { navigator.open(Screen.Saved(SavedList.Subscriptions)) })
                    OtherPlaces(library, navigator, onFill = { filling = true })
                }
            },
            yours = { Group { MakeItYours(library, account, navigator) } },
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Settings at the top right, as the service's app keeps it.
        item("title") {
            Row(Modifier.padding(top = 12.dp).riseIn(0), verticalAlignment = Alignment.CenterVertically) {
                Text("Library", style = Blazix.type.display, modifier = Modifier.weight(1f))
                IconButton(BlazixIcons.Settings, "Settings", { navigator.open(Screen.Settings) })
            }
        }
        if (library.unfinished.isNotEmpty()) {
            item("continue") { ContinueRail(library.unfinished.take(12), { it.toItem()?.let(navigator::open) }, Modifier.riseIn(1)) }
        }
        if (library.subscriptions.isNotEmpty()) {
            item("following") { FollowingShelf(library, navigator, Modifier.riseIn(2)) }
        }
        item("lists") {
            Group(Modifier.riseIn(3)) {
                SavedList.entries.forEach { each ->
                    PlaceRow(icon(each), each.title, countOf(library, each), { navigator.open(Screen.Saved(each)) })
                }
                OtherPlaces(library, navigator, onFill = { filling = true })
            }
        }
        // The playlists, made or saved, as the service's app shows them: stacked cards in a row.
        item("playlists") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PlaylistsShelf(shelfPlaylists(library), navigator, onNew = { naming = true }, onLinks = { linking = true }, Modifier.padding(top = 4.dp))
                problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
            }
        }
        item("yours-title") { SectionHeader("Make it yours", Modifier.padding(top = 4.dp)) }
        item("yours") { Group { MakeItYours(library, account, navigator) } }
    }
}

/** The channels followed, a row of round pictures with the way to all of them. */
@Composable
private fun FollowingShelf(library: LibraryState, navigator: Navigator, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShelfHeader(null, "Following", onSeeAll = { navigator.open(Screen.Saved(SavedList.Subscriptions)) })
        SideRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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

/** The library's other places: saved sounds, filling some minutes, moments, reminders, and downloads where their tab is hidden. */
@Composable
private fun OtherPlaces(library: LibraryState, navigator: Navigator, onFill: () -> Unit) {
    val services = services
    PlaceRow(
        BlazixIcons.Music,
        "Saved sounds",
        library.sounds.size.let { if (it == 0) "Sounds from short videos" else if (it == 1) "1 sound" else "$it sounds" },
        { navigator.open(Screen.SavedSounds) },
    )
    PlaceRow(BlazixIcons.Timer, "Fill my time", "A queue that fits the minutes you have", onFill)
    PlaceRow(
        BlazixIcons.Star,
        "Moments",
        if (library.moments.isEmpty()) "Seconds you mark in videos, with notes" else "${library.moments.size} marked",
        { navigator.open(Screen.Moments) },
    )
    // Premieres and live broadcasts the person asked to be told about, where the platform can tell them.
    if (services.reminders != null) {
        val coming = rememberReminders().count { it.startsAtSeconds * 1000 > kotlin.time.Clock.System.now().toEpochMilliseconds() }
        PlaceRow(
            BlazixIcons.Bell,
            "Reminders",
            if (coming == 0) "Premieres and lives you asked to be told about" else if (coming == 1) "1 coming up" else "$coming coming up",
            { navigator.open(Screen.Reminders) },
        )
    }
    // With the Offline tab taken out of the bar, downloads open from here.
    if (Tab.Offline.name in Blazix.appearance.hiddenTabs) {
        PlaceRow(BlazixIcons.Offline, "Downloads", "Videos kept to watch with no connection", { navigator.open(Screen.Root(Tab.Offline)) })
    }
}

/** The ways to make the app one's own: music, watching together, the account, the look, settings and time watched. */
@Composable
private fun MakeItYours(library: LibraryState, account: Account?, navigator: Navigator) {
    val services = services
    PlaceRow(BlazixIcons.Music, "Music", "Songs, albums, artists and the words to songs", { navigator.open(Screen.Music) })
    if (services.together != null) {
        PlaceRow(BlazixIcons.Person, "Watch together", "Watch with friends at the same moment, one choosing what plays", { navigator.togetherOpen = true })
    }
    PlaceRow(BlazixIcons.Person, "Account", account?.name ?: if (account != null) "Signed in" else "Not signed in", { navigator.open(Screen.Account) })
    PlaceRow(BlazixIcons.Palette, "Look & feel", "Theme, colours, layout and motion", { navigator.open(Screen.LookAndFeel) })
    PlaceRow(BlazixIcons.Settings, "Settings", "Playing, feeds, downloads and privacy", { navigator.open(Screen.Settings) })
    val today = localDay()
    PlaceRow(
        BlazixIcons.Later,
        "Time watched",
        "Today ${watchedText(library.watchedOn(today))} · this week ${watchedText(library.watchedInWeekTo(today))}",
        { navigator.open(Screen.SettingsPage("wellbeing")) },
    )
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
    // On a computer, history is laid out as the service's site lays it out.
    if (list == SavedList.History && LocalWide.current) return WideHistory(navigator)
    // Saved playlists are a list to look down, so they stay rows even when the feed shows large cards.
    val layout = if (list == SavedList.Playlists) CardLayout.List else Blazix.appearance.cards
    val services = services
    val library = rememberLibrary()
    val items = itemsOf(library, list)
    val state = rememberKept("list") { LazyListState() }
    // Videos in History, Liked and Watch later can be picked together with a hold, to act on at once.
    val selection = remember(list) { Selection() }
    val pickable = list == SavedList.History || list == SavedList.Liked || list == SavedList.WatchLater
    val wide = LocalWide.current
    Column(Modifier.fillMaxSize()) {
        var grouping by remember { mutableStateOf(false) }
        if (grouping) ChannelGroupsSheet(onClose = { grouping = false })
        if (selection.active) {
            SelectionBar(selection, items.filterIsInstance<Item.Video>(), navigator, removeLabel = "Take these out of ${list.title}", onRemove = { picked ->
                picked.forEach { video ->
                    when (list) {
                        SavedList.History -> services.library.removeFromHistory(video.id.value)
                        SavedList.Liked -> services.library.removeLike(video.id.value)
                        else -> services.library.removeFromWatchLater(video.id.value)
                    }
                }
            })
        } else ScreenHeader(list.title, { navigator.back() }) {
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
                    modifier = Modifier.clip(BlazixShapes.pill).clickable {
                        services.library.clearHistory()
                        services.engine.originalTitles.clear()
                    }.padding(12.dp, 8.dp),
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
        // Liked videos and Watch later play on through the list from the video tapped, as the service's own lists do;
        // History is a record, not a list to play, so a video from it plays on its own.
        val playFromList: (Item) -> Unit = { item ->
            if (list == SavedList.Liked || list == SavedList.WatchLater) navigator.openFrom(item, shown, list.title) else navigator.open(item)
        }
        CompositionLocalProvider(LocalSelection provides selection.takeIf { pickable }) {
        LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = footRoom()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
            } else if (videos && wide) {
                // On a computer, Home's grid across the window; each video's menu takes it out of the list.
                feed(shown, CardLayout.Grid, playFromList, keyPrefix = "saved:")
            } else if (videos) {
                // Each video can be taken out of the list on its own.
                items(shown.filterIsInstance<Item.Video>(), key = { it.id.value }) { video ->
                    VideoRow(video, { playFromList(video) }, Modifier.animateItem(), removeLabel = "Take out of ${list.title}", onRemove = {
                        when (list) {
                            SavedList.History -> services.library.removeFromHistory(video.id.value)
                            SavedList.Liked -> services.library.removeLike(video.id.value)
                            else -> services.library.removeFromWatchLater(video.id.value)
                        }
                    })
                }
            } else {
                feed(shown, layout, navigator::open)
            }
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
            BasicTextField(text, onChange, singleLine = true, textStyle = Blazix.type.body, cursorBrush = SolidColor(colors.accent), modifier = Modifier.keepsTypedKeys().fillMaxWidth())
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
 * Offline: videos downloaded to watch without a connection, the person's own and the ones
 * Offline picks keeps ready, in the same cards as Home's feed, each with its menu to delete it.
 * The heading's settings button sets how many videos are kept ready and at what quality.
 * They stay inside Blazix.
 */
@Composable
fun OfflineScreen(navigator: Navigator) {
    val services = services
    val downloads = services.downloads
    val items = rememberDownloads()
    val live by (downloads?.progress ?: NO_PROGRESS).collectAsState()
    val list = rememberKept("list") { LazyListState() }
    var removing by remember { mutableStateOf<DownloadItem?>(null) }
    var settings by remember { mutableStateOf(false) }
    val prefs = rememberPreferences()
    // Home's cards, or a list as the service's app keeps its downloads, as picked in Offline's settings.
    val layout = if (prefs.offlineList) CardLayout.List else Blazix.appearance.cards
    val wide = LocalWide.current
    // Everything ready, found by its words and in the order picked, newest first unless asked otherwise.
    var finding by rememberKept("finding") { mutableStateOf("") }
    var order by rememberKept("order") { mutableStateOf(OfflineOrder.Newest) }
    var clearing by remember { mutableStateOf(false) }
    val readyAll = items.filter { it.isDone }
    // Videos or Shorts, one kind at a time, as picked at the top.
    var shortsShown by rememberKept("shorts") { mutableStateOf(false) }
    val ready = readyAll
        .filter { it.isShort == shortsShown }
        .filter { item -> finding.isBlank() || listOfNotNull(item.title, item.channelName).any { it.contains(finding.trim(), ignoreCase = true) } }
        .sortedWith(order.comparator)
    // Downloads already watched to the end, as History has them, which can go together to make room.
    val library = rememberLibrary()
    val finished = library.history.filter { it.lengthSeconds != null && !it.isUnfinished && it.positionSeconds > 0 }.mapTo(HashSet()) { it.id }
    val watchedReady = readyAll.filter { it.id in finished }
    // Everything still coming shows with its progress, the picks too, so it's clear what is on its way.
    val waiting = items.filter { !it.isDone }
    val online = rememberConnected()

    // Downloads made before channels were kept get their channel's picture once, while online.
    LaunchedEffect(online, ready.size) {
        if (!online || downloads == null) return@LaunchedEffect
        ready.filter { it.channelPicture == null }.take(CHANNELS_FILLED).forEach { item ->
            val channel = offScreen { services.engine.videoPage(item.id) }?.channel ?: return@forEach
            downloads.describeChannel(item.id, channel.id, channel.thumbnails.lastOrNull()?.url)
        }
        // Their pictures are kept on the phone too, so the cards show them with no connection.
        downloads.keepAllPictures()
    }

    // Downloads can be picked together with a hold, to play, add to a playlist or delete at once.
    val selection = remember { Selection() }
    var deletingPicked by remember { mutableStateOf<List<Item.Video>>(emptyList()) }
    Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalSelection provides selection) {
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("title") {
            Column(Modifier.padding(top = 12.dp).riseIn(0), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Offline", style = Blazix.type.display, modifier = Modifier.weight(1f))
                    // Downloads can be picked together from here as well as with a hold, to delete many at once.
                    if (readyAll.isNotEmpty() && !selection.active) {
                        Text(
                            "Select",
                            style = Blazix.type.label.copy(color = Blazix.colors.accent),
                            modifier = Modifier.clip(BlazixShapes.pill).clickable { selection.begin() }.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                    IconButton(BlazixIcons.Settings, "Offline settings", { settings = true })
                }
                val size = sizeText(items.sumOf { live[it.id] ?: it.bytesDone })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${videosText(readyAll.size)} · $size", style = Blazix.type.caption, modifier = Modifier.weight(1f))
                    if (watchedReady.isNotEmpty()) {
                        Text(
                            "Remove ${watchedReady.size} watched",
                            style = Blazix.type.label.copy(color = Blazix.colors.accent),
                            modifier = Modifier.clip(BlazixShapes.pill).clickable { clearing = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        if (readyAll.isNotEmpty()) {
            item("kinds") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Videos", !shortsShown, { shortsShown = false; selection.pickNone() })
                    Chip("Shorts", shortsShown, { shortsShown = true; selection.pickNone() })
                }
            }
        }
        if (readyAll.size >= FIND_FROM) {
            item("find") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ListSearch(finding) { finding = it }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OfflineOrder.entries.forEach { way -> Chip(way.title, order == way, { order = way }) }
                    }
                }
            }
        }
        if (waiting.isNotEmpty()) {
            item("downloading") {
                // With several on their way, they pause together, or carry on together.
                val going = waiting.any { it.isRunning }
                if (waiting.size > 1) {
                    SectionHeader("Downloading", action = if (going) "Pause all" else "Resume all", onAction = { if (going) downloads?.pauseAll() else downloads?.resumeAll() })
                } else {
                    SectionHeader("Downloading")
                }
            }
            items(waiting, key = { "down:" + it.id }) { item ->
                DownloadRow(item, live[item.id] ?: item.bytesDone, onPause = { downloads?.pause(item.id) }, onResume = { downloads?.resume(item.id) }, onRemove = { removing = item })
            }
        }
        if (readyAll.isNotEmpty() && ready.isEmpty()) {
            item("no-match") {
                Text(
                    when {
                        finding.isNotBlank() -> "No downloads match \"${finding.trim()}\"."
                        shortsShown -> "No Shorts saved yet. Tap Download on any Short to keep it here."
                        else -> "No videos saved yet, only Shorts."
                    },
                    style = Blazix.type.caption,
                )
            }
        } else if (ready.isEmpty()) {
            item("empty") {
                EmptyState(
                    BlazixIcons.Offline,
                    "Nothing saved for offline yet",
                    if (prefs.offlinePicks) {
                        "Videos picked for you download the next time the phone is on Wi-Fi. Tap Download under any video to keep one too."
                    } else {
                        "Tap Download under any video, or turn on Offline picks with the settings button, to always have something ready with no internet."
                    },
                    Modifier.riseIn(2),
                )
            }
        } else {
            // The same cards as Home's feed, so what is saved feels like the rest of the app; each has
            // its three dots, where it can be deleted.
            val saved = ready.mapNotNull { it.toItem() }
            // Short videos stand two in a row, as Home shows them; the rest in Home's cards. On a computer, Home's
            // grid across the window, and the short videos in rows of upright cards, as many to a row as it holds.
            val shorts = saved.filter { it.isShort }
            feed(saved.filterNot { it.isShort }, if (wide) CardLayout.Grid else layout, navigator::open, keyPrefix = "ready:", withShorts = false)
            if (shorts.isNotEmpty()) {
                // A Short tapped plays in the Shorts player over these ones only, from its files, swiped either way.
                val ids = shorts.map { it.id.value }
                val play: (String) -> Unit = { id -> navigator.open(Screen.Shorts(id, fixed = ids, ends = true)) }
                if (wide) {
                    item("ready-shorts") { WideShortsShelf(shorts, { item -> play((item as Item.Video).id.value) }, every = true) }
                } else {
                    items(ready.chunked(2), key = { pair -> "ready-shorts:" + pair.first().id }) { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { item -> OfflineShortTile(item, { play(item.id) }, Modifier.weight(1f)) }
                            if (pair.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    }
    if (selection.active) {
        SelectionBar(selection, ready.mapNotNull { it.toItem() }, navigator, Modifier.statusBarsPadding(), canDownload = false, removeLabel = "Delete these from this device", onRemove = { picked -> deletingPicked = picked })
    }
    }
    if (deletingPicked.isNotEmpty()) {
        ConfirmDialog(
            "Delete ${videosText(deletingPicked.size)}?",
            "They go from this device. You can download them again any time.",
            "Delete",
            onConfirm = {
                deletingPicked.forEach { downloads?.remove(it.id.value) }
                deletingPicked = emptyList()
            },
            onDismiss = { deletingPicked = emptyList() },
        )
    }
    if (settings) OfflineSettingsSheet(onClose = { settings = false })
    if (clearing) {
        ConfirmDialog(
            "Remove ${watchedReady.size} watched downloads?",
            "The videos you've watched to the end go from this device, to make room. You can download them again any time.",
            "Remove",
            onConfirm = {
                watchedReady.forEach { downloads?.remove(it.id) }
                clearing = false
            },
            onDismiss = { clearing = false },
        )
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

/**
 * What Offline keeps ready by itself: Offline picks on or off, how many videos, at what quality,
 * and whether only on Wi-Fi, with Refresh to pick again now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineSettingsSheet(onClose: () -> Unit) {
    val services = services
    val prefs = rememberPreferences()
    fun update(change: (Preferences) -> Preferences) = services.preferences.update(change)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Saved for offline", style = Blazix.type.heading)
            Text("Show videos as", style = Blazix.type.label)
            ChoiceChips(listOf(false, true), prefs.offlineList, { if (it) "List" else "Cards" }) { list -> update { it.copy(offlineList = list) } }
            val picks = services.offlinePicks
            if (picks == null) {
                Text("Videos you download stay here to watch with no connection.", style = Blazix.type.caption)
                return@Column
            }
            ToggleRow(
                "Offline picks",
                "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection",
                prefs.offlinePicks,
                { on ->
                    update { it.copy(offlinePicks = on) }
                    picks(on || prefs.offlineShortPicks)
                },
                icon = BlazixIcons.Sparkle,
            )
            if (prefs.offlinePicks) {
                Text("How many videos", style = Blazix.type.label)
                ChoiceChips(listOf(5, 10, 20, 30), prefs.offlinePicksCount, { "$it" }) { n ->
                    update { it.copy(offlinePicksCount = n) }
                    services.refreshPicks?.invoke()
                }
            }
            ToggleRow(
                "Offline Shorts",
                "Shorts picked for you that you haven't watched, downloaded ahead to swipe through with no connection",
                prefs.offlineShortPicks,
                { on ->
                    update { it.copy(offlineShortPicks = on) }
                    picks(on || prefs.offlinePicks)
                },
                icon = BlazixIcons.Shorts,
            )
            if (prefs.offlineShortPicks) {
                Text("How many Shorts", style = Blazix.type.label)
                ChoiceChips(SHORT_PICK_COUNTS, prefs.offlineShortPicksCount, { "$it" }) { n ->
                    update { it.copy(offlineShortPicksCount = n) }
                    services.refreshPicks?.invoke()
                }
            }
            // Videos and Shorts come at one quality, and on the same networks.
            if (prefs.anyOfflinePicks) {
                Text("Quality", style = Blazix.type.label)
                ChoiceChips(listOf(360, 480, 720, 1080), prefs.offlinePicksHeight, { "${it}p" }) { h ->
                    update { it.copy(offlinePicksHeight = h) }
                    // Picks still on their way come at the new quality too, not only the ones picked from now on.
                    services.downloads?.retargetPicks(h)
                }
                Text(picksSizeText(prefs), style = Blazix.type.caption)
                ToggleRow("Only on Wi-Fi", "Off lets them download on mobile data too", prefs.offlinePicksWifiOnly, { on ->
                    update { it.copy(offlinePicksWifiOnly = on) }
                    picks(true)
                }, icon = BlazixIcons.Wifi)
                PrimaryButton(if (prefs.offlinePicks) "Pick new videos now" else "Pick new Shorts now", { services.refreshPicks?.invoke(); onClose() })
            }
        }
    }
}

/** A row of chips to pick one of [values], the [chosen] one lit. */
@Composable
private fun <T> ChoiceChips(values: List<T>, chosen: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value -> Chip(label(value), value == chosen, { onPick(value) }) }
    }
}

/** How many picked Shorts can be kept ready. */
private val SHORT_PICK_COUNTS = listOf(10, 20, 30, 50)

/** Roughly how much room the picks take at their quality, the videos and the Shorts as they are on. */
private fun picksSizeText(prefs: Preferences): String {
    val videos = if (prefs.offlinePicks) prefs.offlinePicksCount else 0
    val shorts = if (prefs.offlineShortPicks) prefs.offlineShortPicksCount else 0
    val bytes = videos * bytesPerPick(prefs.offlinePicksHeight) + shorts * bytesPerPick(prefs.offlinePicksHeight) / SHORT_SHARE
    val what = listOfNotNull(videos.takeIf { it > 0 }?.let { videosText(it) }, shorts.takeIf { it > 0 }?.let { "$it Shorts" }).joinToString(" and ")
    return "About ${sizeText(bytes)} for $what"
}

/** A Short of about a minute takes a tenth of the room of a ten-minute pick. */
private const val SHORT_SHARE = 10

/** Roughly how big one pick of about ten minutes is at [height]. */
private fun bytesPerPick(height: Int): Long = when {
    height <= 360 -> 60L shl 20
    height <= 480 -> 100L shl 20
    height <= 720 -> 200L shl 20
    else -> 380L shl 20
}

/** How many old downloads get their channel's picture filled in each time Offline opens online. */
private const val CHANNELS_FILLED = 20

/**
 * A Short kept for offline, small and plain, two to a row: its upright picture, and how long and how big it is in
 * the corner. A tap plays it, or picks it while picking; a hold starts picking.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OfflineShortTile(item: DownloadItem, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val selection = LocalSelection.current
    val length = item.lengthSeconds.takeIf { it > 0 }?.let(::durationText)
    val size = (item.bytesTotal.takeIf { it > 0 } ?: item.bytesDone).takeIf { it > 0 }?.let(::sizeText)
    Thumbnail(
        item.pictureFile?.let { "file://$it" } ?: item.picture ?: "https://i.ytimg.com/vi/${item.id}/hqdefault.jpg",
        modifier
            .aspectRatio(9f / 16f)
            .combinedClickable(
                onClick = { if (selection?.active == true) selection.toggle(item.id) else onOpen() },
                onLongClick = { selection?.toggle(item.id) },
                onClickLabel = "Play",
            ),
        shape = BlazixShapes.small,
        corner = listOfNotNull(length, size).joinToString(" · ").ifEmpty { null },
        fallback = item.picture,
    ) {
        PickedMark(item.id)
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
                DownloadState.Queued -> if (item.picked) "Waits for Wi-Fi or its turn" else "Waiting its turn"
                DownloadState.Paused -> "Paused at ${(fraction * 100).toInt()}%"
                DownloadState.Failed -> item.problem ?: "The download stopped"
                DownloadState.Done -> "Downloaded"
            }
            Text(if (item.picked) "Picked for you · $state" else state, style = Blazix.type.caption)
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

    // Videos known only by their links, as in a playlist made from links, get their titles while it is open.
    val unnamed = playlist?.videos.orEmpty().filter { it.title.isBlank() }.map { it.id }
    LaunchedEffect(id, unnamed.isEmpty()) {
        if (unnamed.isNotEmpty()) offScreen { services.engine.nameVideos(unnamed, services.library) }
    }

    // Its videos can be picked together with a hold, to play, download, add elsewhere or take out at once.
    val selection = remember(id) { Selection() }
    Column(Modifier.fillMaxSize()) {
        if (selection.active && playlist != null) {
            SelectionBar(selection, playlist.videos.mapNotNull { it.toItem() }, navigator, removeLabel = "Take these out of this playlist", onRemove = { picked ->
                services.library.removeVideosFromPlaylist(id, picked.mapTo(HashSet()) { it.id.value })
            })
        } else ScreenHeader(playlist?.name ?: "Playlist", { navigator.back() }) {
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
        CompositionLocalProvider(LocalSelection provides selection.takeIf { !editing }) {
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
                SideRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (playlist.videos.isNotEmpty()) {
                        item { ActionPill(BlazixIcons.Play, "Play all", { navigator.player.playList(PlayingList(playlist.name, playlist.videos.mapNotNull { it.toItem() })) }) }
                        item { ActionPill(BlazixIcons.Shuffle, "Shuffle", { navigator.player.playList(PlayingList(playlist.name, playlist.videos.shuffled().mapNotNull { it.toItem() })) }) }
                        item { ActionPill(BlazixIcons.Tune, "Sort", { sorting = true }) }
                    }
                    if (editing && finished.isNotEmpty()) {
                        item { ActionPill(BlazixIcons.Check, "Take out ${finished.size} watched", { services.library.removeVideosFromPlaylist(id, finished) }) }
                    }
                    if (playlist.videos.isNotEmpty()) {
                        // As words: its name, then a link to each video, one a line, which Make from links reads back.
                        item { ActionPill(BlazixIcons.Share, "Share as links", { services.share(PlaylistLinks.asText(playlist)) }) }
                        services.saveFile?.let { save ->
                            item {
                                ActionPill(BlazixIcons.ExportFile, "Save as a text file", {
                                    save(PlaylistLinks.fileName(playlist), PlaylistLinks.asText(playlist)) { saved ->
                                        if (saved) services.say("Saved ${playlist.name} as a text file")
                                    }
                                })
                            }
                        }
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
                else -> {
                    // A video tapped plays with the playlist after it, a short among the playlist's short videos.
                    val all = playlist.videos.mapNotNull { it.toItem() }
                    feed(all, layout, { item -> navigator.openFrom(item, all, playlist.name) })
                }
            }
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

/** Offline shows the search field and the orders once it holds this many videos. */
private const val FIND_FROM = 4

/** The orders Offline can show its videos in. */
private enum class OfflineOrder(val title: String, val comparator: Comparator<DownloadItem>) {
    Newest("Newest", compareByDescending { it.at }),
    Oldest("Oldest", compareBy { it.at }),
    Title("A–Z", compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }),
    Largest("Largest", compareByDescending { it.bytesTotal }),
    Channel("Channel", compareBy<DownloadItem, String>(String.CASE_INSENSITIVE_ORDER) { it.channelName.orEmpty() }.thenByDescending { it.at }),
}
