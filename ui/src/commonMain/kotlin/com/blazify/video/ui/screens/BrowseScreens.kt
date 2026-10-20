package com.blazify.video.ui.screens

import androidx.compose.runtime.LaunchedEffect
import com.blazify.video.ui.play.PlayingList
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
import com.blazify.video.ui.blocks.DownloadManySheet
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import com.blazify.video.core.account.PlaylistPrivacy
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.ItemMenu
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.NameDialog
import com.blazify.video.ui.blocks.PrivacySheet
import com.blazify.video.ui.blocks.icon
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.sent
import com.blazify.video.ui.frame.rememberAccount
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The pages opened from a feed: a channel, a playlist, a topic, and all of one shelf.

/** The padding every scrolling page uses, so content lines up from screen to screen. */
internal val PagePadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)

/** The most videos downloaded from one playlist at once. */
private const val MANY_AT_MOST = 300

/**
 * A playlist's page: its cover, name, owner and videos, to play, shuffle, download or keep. The person's
 * own playlist on their account can be renamed, made public, unlisted or private, and deleted here, and a
 * video's menu takes it out of the playlist.
 */
@Composable
fun PlaylistScreen(id: String, title: String?, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val services = services
    val library = rememberLibrary()
    val account = rememberAccount()
    val scope = rememberCoroutineScope()
    val page = rememberLoad("page", id) { services.engine.playlists.get(id) }
    val loaded = (page.state as? Load.Ready)?.value
    val videos = rememberPaged("videos", loaded?.id, first = { loaded?.items }, more = { services.engine.playlists.more(it) })
    val list = rememberKept("list") { LazyListState() }
    var downloadingAll by remember { mutableStateOf(false) }
    // The person's own playlist: its page says so, or the account's list of playlists does, asked once when
    // the page doesn't, as an empty one's can't. Asked with a video of its own, or one the person watched.
    var ownSeen by remember { mutableStateOf(false) }
    LaunchedEffect(loaded?.id, account != null) {
        val playlist = loaded ?: return@LaunchedEffect
        if (account == null || !id.startsWith("PL") || playlist.editable || services.engine.accountPlaylists.isOwn(id)) return@LaunchedEffect
        val probe = videos.items.firstNotNullOfOrNull { (it as? Item.Video)?.id?.value }
            ?: library.history.firstOrNull()?.id ?: library.liked.firstOrNull()?.id ?: return@LaunchedEffect
        offScreen { services.engine.accountPlaylists.forVideo(probe) }
        ownSeen = services.engine.accountPlaylists.isOwn(id)
    }
    val own = account != null && loaded != null && (loaded.editable || ownSeen || services.engine.accountPlaylists.isOwn(id))
    // A new name or privacy shows at once, before the page is read again.
    var renamed by rememberKept("renamed") { mutableStateOf<String?>(null) }
    var privacy by rememberKept("privacy") { mutableStateOf<PlaylistPrivacy?>(null) }
    val shownPrivacy = privacy ?: loaded?.privacy ?: services.engine.accountPlaylists.known(id)?.privacy
    var renaming by remember { mutableStateOf(false) }
    var choosingPrivacy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(problem) {
        if (problem != null) {
            delay(OWN_PROBLEM_MS)
            problem = null
        }
    }
    var menuFor by remember { mutableStateOf<Item.Video?>(null) }
    val openOwnMenu = remember { { video: Item.Video -> menuFor = video } }
    menuFor?.let { video ->
        ItemMenu(video, navigator, onClose = { menuFor = null }, onRemove = {
            // Out of the list at once, and back in its place should the account not take it.
            val at = videos.take(video)
            scope.launch {
                if (!sent { services.engine.accountPlaylists.remove(id, video.id.value) }) {
                    videos.putBack(video, at)
                    problem = "\"${video.title}\" couldn't be taken out. Try again."
                }
            }
        })
    }
    if (renaming) {
        NameDialog("Rename playlist", renamed ?: loaded?.title.orEmpty(), "Save", onDone = { name ->
            renaming = false
            val before = renamed
            renamed = name.trim().ifEmpty { return@NameDialog }
            scope.launch {
                if (sent { services.engine.accountPlaylists.rename(id, name) }) {
                    val kept = library.playlists.firstOrNull { it.id == id } ?: loaded?.let(SavedPlaylist::from)
                    kept?.let { services.library.keepPlaylist(it.copy(title = name.trim())) }
                } else {
                    renamed = before
                    problem = "It couldn't be renamed on your account. Try again."
                }
            }
        }, onDismiss = { renaming = false })
    }
    if (choosingPrivacy) {
        PrivacySheet(shownPrivacy, onPick = { chosen ->
            choosingPrivacy = false
            val before = privacy
            privacy = chosen
            scope.launch {
                if (!sent { services.engine.accountPlaylists.changePrivacy(id, chosen) }) {
                    privacy = before
                    problem = "Who can see it couldn't be changed. Try again."
                }
            }
        }, onClose = { choosingPrivacy = false })
    }
    if (deleting) {
        ConfirmDialog("Delete this playlist?", "It goes from your account, on every device. The videos in it stay on the service.", "Delete", onConfirm = {
            deleting = false
            scope.launch {
                if (sent { services.engine.accountPlaylists.delete(id) }) {
                    services.library.forgetPlaylist(id)
                    navigator.back()
                } else {
                    problem = "It couldn't be deleted from your account. Try again."
                }
            }
        }, onDismiss = { deleting = false })
    }
    if (downloadingAll) {
        // The whole playlist: its later pages are read first, up to a few hundred videos.
        DownloadManySheet(loaded?.title ?: title ?: "this playlist", load = {
            while (videos.hasMore && videos.items.size < MANY_AT_MOST) videos.loadMore()
            videos.items.filterIsInstance<Item.Video>()
        }, counts = null, onClose = { downloadingAll = false })
    }
    fun playing(from: Item.Video? = null, shuffle: Boolean = false) {
        val playlist = loaded ?: return
        val all = videos.items.filterIsInstance<Item.Video>()
        val order = if (shuffle) all.shuffled() else all
        navigator.player.playList(PlayingList(playlist.title, order, id = playlist.id, owner = playlist.ownerName), from = from?.let { order.indexOf(it) }?.coerceAtLeast(0) ?: 0)
    }
    // A mix plays as soon as it opens, as in the service's app, its page staying under the player.
    var started by rememberKept("started") { mutableStateOf(false) }
    LaunchedEffect(loaded, videos.items.size) {
        if (started || loaded == null || !id.startsWith("RD") || videos.items.none { it is Item.Video }) return@LaunchedEffect
        started = true
        playing()
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(renamed ?: loaded?.title ?: title.orEmpty(), { navigator.back() })
        val appMenu = LocalItemMenu.current
        CompositionLocalProvider(LocalItemMenu provides if (own) openOwnMenu else appMenu) {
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
                            Text(renamed ?: playlist.title, style = Blazix.type.heading)
                            // The person's own says who can see it where the owner would be.
                            val about = if (own) listOfNotNull(shownPrivacy?.title ?: "Your playlist", playlist.sizeText) else listOfNotNull(playlist.ownerName, playlist.viewsText)
                            Text(about.joinToString(" · "), style = Blazix.type.caption)
                            playlist.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = Blazix.type.caption, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
                        }
                    }
                    item("actions") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (videos.items.any { it is Item.Video }) {
                                item { ActionPill(BlazixIcons.Play, "Play all", { playing() }) }
                                item { ActionPill(BlazixIcons.Shuffle, "Shuffle", { playing(shuffle = true) }) }
                                if (services.downloads != null) item { ActionPill(BlazixIcons.Offline, "Download", { downloadingAll = true }) }
                            }
                            if (own) {
                                // The account keeps it already; these change it there.
                                item { ActionPill(BlazixIcons.Edit, "Rename", { renaming = true }) }
                                item { ActionPill(shownPrivacy?.icon ?: BlazixIcons.Lock, shownPrivacy?.title ?: "Who can see it", { choosingPrivacy = true }) }
                                item { ActionPill(BlazixIcons.Trash, "Delete", { deleting = true }) }
                            } else {
                                item {
                                    val saved = library.isSaved(playlist.id)
                                    ActionPill(
                                        if (saved) BlazixIcons.SaveFilled else BlazixIcons.Save,
                                        if (saved) "Saved" else "Save",
                                        { services.library.togglePlaylist(SavedPlaylist.from(playlist)) },
                                        on = saved,
                                    )
                                }
                            }
                        }
                    }
                    // A video tapped plays from there in the list, with the list after it.
                    pagedFeed(videos, layout, { item -> if (item is Item.Video && !item.isShort) playing(from = item) else navigator.open(item) }, keyPrefix = "videos:", empty = {
                        if (own) EmptyState(BlazixIcons.Save, "Nothing here yet", "Tap Save under any video and pick this playlist.")
                    })
                }
            }
        }
        }
    }
}

/** How long a change the account didn't take is said on the playlist's page. */
private const val OWN_PROBLEM_MS = 3500L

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
