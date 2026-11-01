package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.SideRow
import com.blazify.video.ui.blocks.keepsTypedKeys
import com.blazify.video.ui.blocks.durationText
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.foundation.horizontalScroll
import com.blazify.video.ui.blocks.FetchPicturesAhead
import com.blazify.video.ui.play.PlayingList
import com.blazify.video.ui.blocks.StackedThumbnail
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.blazify.video.ui.blocks.ActionPill
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.ChannelAbout
import com.blazify.video.core.browse.ChannelPage
import com.blazify.video.core.browse.ChannelPost
import com.blazify.video.core.browse.ChannelSort
import com.blazify.video.core.browse.ChannelTab
import com.blazify.video.core.browse.ChannelTabKind
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.browse.PostPage
import com.blazify.video.core.browse.Shelf
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.Gutter
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.ScreenHeader
import androidx.compose.foundation.layout.IntrinsicSize
import com.blazify.video.ui.blocks.ShelfHeader
import com.blazify.video.ui.blocks.ShortTile
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.VideoCard
import com.blazify.video.ui.blocks.bleed
import com.blazify.video.ui.blocks.cornerLabel
import com.blazify.video.ui.blocks.linkedText
import com.blazify.video.ui.blocks.metaLine
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch
import com.blazify.video.ui.blocks.DownloadManySheet
import com.blazify.video.ui.blocks.countsHidden

/** The tabs a channel's page shows; a store and the like are left out. */
private val SHOWN_TABS = setOf(
    ChannelTabKind.Home, ChannelTabKind.Videos, ChannelTabKind.Shorts, ChannelTabKind.Live, ChannelTabKind.Podcasts,
    ChannelTabKind.Playlists, ChannelTabKind.Posts, ChannelTabKind.Releases, ChannelTabKind.Courses,
)

/** Tabs whose videos can be put in another order: newest, most watched, oldest. */
private val SORTED_TABS = setOf(ChannelTabKind.Videos, ChannelTabKind.Shorts, ChannelTabKind.Live, ChannelTabKind.Podcasts)

/**
 * A channel's page, laid out as the service's own app lays it: its banner, its
 * picture and name with the tick, how many follow it, the start of its
 * description and its links, which open everything it says about itself, a
 * Subscribe button across the page, and its tabs, which stay at the top while
 * the page scrolls under them. Home has its featured video and shelves; Videos,
 * Shorts and Live can be put in another order; Posts shows its posts; and the
 * channel can be searched from the bar at the top.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelScreen(id: String, name: String?, navigator: Navigator, startTab: ChannelTabKind? = null) {
    val layout = Blazix.appearance.cards
    val wide = LocalWide.current
    val services = services
    val page = rememberLoad("page", id) { services.engine.channels.get(id) }
    val loaded = (page.state as? Load.Ready)?.value
    var tab by rememberKept("tab") { mutableStateOf<ChannelTab?>(null) }
    // Opened for one tab, such as from a short video's maker, the page starts on it once it has loaded.
    var started by rememberKept("started") { mutableStateOf(startTab == null) }
    LaunchedEffect(loaded) {
        if (started || loaded == null) return@LaunchedEffect
        started = true
        loaded.tabs.firstOrNull { it.kind == startTab }?.let { tab = it }
    }
    var query by rememberKept("query") { mutableStateOf<String?>(null) }
    var searching by rememberKept("searching") { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    val kind = tab?.kind ?: ChannelTabKind.Home

    // The open tab's orders, as its first page offered them, and the one picked.
    var sorts by rememberKept("sorts", tab?.title) { mutableStateOf(emptyList<ChannelSort>()) }
    var sort by rememberKept("sort", tab?.title) { mutableStateOf<ChannelSort?>(null) }
    val pickedSort = sort
    val words = query
    val content = rememberPaged(
        "content",
        listOf(loaded?.id, tab?.title, pickedSort?.title, words),
        first = {
            val channel = loaded
            val chosen = tab
            when {
                channel == null -> null
                words != null -> services.engine.channels.search(channel, words)
                // Home is drawn from the channel's own shelves, and posts are read apart.
                chosen == null || chosen.kind == ChannelTabKind.Home || chosen.kind == ChannelTabKind.Posts -> Page(emptyList(), null)
                pickedSort != null -> services.engine.channels.sorted(pickedSort)
                else -> services.engine.channels.open(channel.id, chosen)?.also { sorts = it.sorts }?.page
            }
        },
        more = { services.engine.channels.more(it) },
    )
    FetchPicturesAhead(content.items)
    val posts = if (kind == ChannelTabKind.Posts && loaded != null && tab != null) {
        val chosen = tab!!
        rememberKept("posts", chosen.title) { PostList({ services.engine.channels.posts(loaded.id, chosen) }, { services.engine.channels.morePosts(it) }) }
            .also { list -> LaunchedEffect(list) { list.start() } }
    } else {
        null
    }
    val list = rememberKept("list") { LazyListState() }
    // Who the videos played from here are by, for the player's list.
    val channelName = loaded?.name ?: name.orEmpty()
    // New results start from the top, once they have come.
    LaunchedEffect(words, content.items.firstOrNull()?.key) { if (words != null) list.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        if (searching) {
            ChannelSearchBar(
                initial = query.orEmpty(),
                onSearch = { query = it.trim().ifEmpty { null } },
                onClose = {
                    searching = false
                    query = null
                },
            )
        } else if (!wide) {
            ScreenHeader(loaded?.name ?: name.orEmpty(), { navigator.back() }) {
                IconButton(BlazixIcons.Search, "Search this channel", { searching = true })
                IconButton(BlazixIcons.Share, "Share", { services.share(channelAddress(loaded, id)) })
            }
        }
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.weight(1f),
            state = list,
            // On a computer, as on the service's site: no bar of its own, the page running the window's width.
            contentPadding = if (wide) PaddingValues(start = 32.dp, top = 16.dp, end = 32.dp, bottom = 32.dp) else PagePadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // The list reads where the load is itself: it can be laid out again before this screen is.
            when (val state = page.state) {
                Load.Loading -> item("loading") { ChannelSkeleton() }
                Load.Failed -> item("failed") { ProblemState(onRetry = page::retry) }
                is Load.Ready -> {
                    val channel = state.value
                    if (words == null) {
                        channelHead(channel, navigator, onAbout = { about = true }, wide = wide)
                        stickyHeader("tabs") {
                            ChannelTabs(channel.tabs.filter { it.kind in SHOWN_TABS }, tab, onPick = { tab = it }, wide = wide) {
                                // On a computer the search sits at the end of the tabs, as on the service's site, with sharing beside it.
                                IconButton(BlazixIcons.Search, "Search this channel", { searching = true })
                                IconButton(BlazixIcons.Share, "Share", { services.share(channelAddress(loaded, id)) })
                            }
                        }
                        if (kind in SORTED_TABS && sorts.size > 1) {
                            item("sorts") {
                                SideRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(sorts, key = { it.title }) { each ->
                                        val selected = pickedSort?.title == each.title || (pickedSort == null && each.selected)
                                        Chip(each.title, selected, { sort = each.takeUnless { it.selected && pickedSort == null } })
                                    }
                                }
                            }
                        }
                    }
                    when {
                        words != null -> pagedFeed(content, layout, navigator::open, keyPrefix = "found:") {
                            EmptyState(BlazixIcons.Search, "Nothing here matches", "Try other words, or look through the channel's tabs.")
                        }
                        kind == ChannelTabKind.Home -> channelHome(channel, navigator, wide = wide)
                        kind == ChannelTabKind.Posts -> posts?.let { postList(it, navigator) }
                        kind == ChannelTabKind.Shorts -> shortsGrid(content, navigator, channelName)
                        // A video tapped plays with the tab's videos after it, as the service's app plays a channel's.
                        else -> pagedFeed(content, layout, { item -> navigator.openFrom(item, content.items, "Videos from $channelName", owner = channelName) }, keyPrefix = "tab:") {
                            EmptyState(BlazixIcons.Library, "Nothing here yet", "This tab of the channel is empty.")
                        }
                    }
                }
            }
        }
    }
    if (about && loaded != null) ChannelAboutSheet(loaded, onClose = { about = false })
}

/** The channel's link, by its handle when it has one. */
private fun channelAddress(channel: ChannelPage?, id: String): String =
    channel?.handle?.let { "https://www.youtube.com/$it" } ?: "https://www.youtube.com/channel/$id"

/** The banner, the picture and name, the description and links, and Subscribe. */
private fun LazyListScope.channelHead(channel: ChannelPage, navigator: Navigator, onAbout: () -> Unit, wide: Boolean = false) {
    channel.banner.firstOrNull()?.let { banner ->
        item("banner") { Thumbnail(banner.url, Modifier.fillMaxWidth().aspectRatio(6.2f), shape = BlazixShapes.card) }
    }
    if (wide) {
        item("about") { WideChannelHead(channel, navigator, onAbout) }
        return
    }
    item("about") {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(80.dp)) {
                Initial(channel.name, Modifier.size(80.dp))
                AsyncImage(channel.avatar.firstOrNull()?.url, null, Modifier.size(80.dp).clip(CircleShape))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(channel.name, style = Blazix.type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (channel.verified) VerifiedTick()
                }
                channel.handle?.let { Text(it, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                listOfNotNull(channel.subscribersText?.takeIf { !countsHidden.value }, channel.videosText).takeIf { it.isNotEmpty() }?.let {
                    Text(it.joinToString(" · "), style = Blazix.type.caption, maxLines = 1)
                }
            }
        }
    }
    channel.description?.takeIf { it.isNotBlank() }?.let { text ->
        item("description") {
            Row(
                Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable(onClick = onAbout).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text, style = Blazix.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(BlazixIcons.More, "More about the channel", tint = Blazix.colors.muted, modifier = Modifier.size(18.dp))
            }
        }
    }
    channel.linksText?.let { links ->
        item("links") {
            Row(
                Modifier.clip(BlazixShapes.small).clickable(onClick = onAbout).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(BlazixIcons.Link, null, tint = Blazix.colors.accent, modifier = Modifier.size(16.dp))
                Text(links, style = Blazix.type.label.copy(color = Blazix.colors.accent), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    item("subscribe") { SubscribeButton(channel) }
    item("play") { PlayUploads(channel.id, channel.name, navigator) }
}

/**
 * On a computer, the head as the service's site has it: a large round picture beside the name, a line of handle,
 * subscribers and videos, a line of the description and the links, then Subscribe and the play keys in one row.
 */
@Composable
private fun WideChannelHead(channel: ChannelPage, navigator: Navigator, onAbout: () -> Unit) {
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(150.dp)) {
            Initial(channel.name, Modifier.size(150.dp))
            AsyncImage(channel.avatar.lastOrNull()?.url ?: channel.avatar.firstOrNull()?.url, null, Modifier.size(150.dp).clip(CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    channel.name,
                    style = Blazix.type.heading.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (channel.verified) VerifiedTick()
            }
            val line = listOfNotNull(channel.handle, channel.subscribersText?.takeIf { !countsHidden.value }, channel.videosText)
            if (line.isNotEmpty()) {
                Text(
                    buildAnnotatedString {
                        line.forEachIndexed { at, part ->
                            if (at > 0) append("  ·  ")
                            if (at == 0 && channel.handle != null) withStyle(SpanStyle(color = Blazix.colors.text, fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
                        }
                    },
                    style = Blazix.type.body.copy(color = Blazix.colors.muted),
                    maxLines = 1,
                )
            }
            channel.description?.takeIf { it.isNotBlank() }?.let { text ->
                Row(Modifier.clip(BlazixShapes.small).clickable(onClick = onAbout), verticalAlignment = Alignment.CenterVertically) {
                    Text(text.lines().first { it.isNotBlank() }, style = Blazix.type.body.copy(color = Blazix.colors.muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("  …more", style = Blazix.type.body.copy(fontWeight = FontWeight.SemiBold))
                }
            }
            channel.linksText?.let { links ->
                Row(
                    Modifier.clip(BlazixShapes.small).clickable(onClick = onAbout),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(BlazixIcons.Link, null, tint = Blazix.colors.accent, modifier = Modifier.size(16.dp))
                    Text(links, style = Blazix.type.label.copy(color = Blazix.colors.accent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SubscribeButton(channel, compact = true)
                PlayUploads(channel.id, channel.name, navigator)
            }
        }
    }
}

/** On a computer, the channel's featured video as the service's site shows it: the picture on the left, the words beside it. */
@Composable
private fun WideFeatured(video: Item.Video, onClick: () -> Unit) {
    val press = rememberPress()
    Row(
        Modifier.fillMaxWidth().pressScale(press, 0.99f).clip(BlazixShapes.card).clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(Modifier.width(424.dp)) { Thumbnail(video.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.card, corner = video.lengthSeconds?.let(::durationText)) }
        Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(video.title, style = Blazix.type.title.copy(fontSize = 18.sp, lineHeight = 24.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.metaLine(withChannel = false), style = Blazix.type.caption.copy(fontSize = 13.sp), maxLines = 1)
        }
    }
}

/** Play the channel's videos from the newest, or all of them in a mixed order. */
@Composable
private fun PlayUploads(id: String, name: String, navigator: Navigator) {
    val services = services
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun play(shuffle: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val videos = offScreen { services.engine.uploads(id) }
            busy = false
            if (videos.isNotEmpty()) navigator.player.playList(PlayingList("Videos from $name", if (shuffle) videos.shuffled() else videos, owner = name))
        }
    }
    var downloading by remember { mutableStateOf(false) }
    if (downloading) {
        DownloadManySheet("the latest from $name", load = { services.engine.uploads(id) }, counts = listOf(10, 25, 50), onClose = { downloading = false })
    }
    // On a narrow phone the pills scroll sideways rather than squeeze.
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionPill(BlazixIcons.Play, "Play all", { play(shuffle = false) }, enabled = !busy)
        ActionPill(BlazixIcons.Shuffle, "Shuffle", { play(shuffle = true) }, enabled = !busy)
        if (services.downloads != null) ActionPill(BlazixIcons.Offline, "Download", { downloading = true })
    }
}

/** The tick by a confirmed channel's name. */
@Composable
private fun VerifiedTick() {
    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        Icon(BlazixIcons.Dot, null, tint = Blazix.colors.muted, modifier = Modifier.size(16.dp))
        Icon(BlazixIcons.Check, "Verified", tint = Blazix.colors.ground, modifier = Modifier.size(10.dp))
    }
}

/** Subscribe across the page: bright when not following yet, quiet with a bell once following. */
@Composable
private fun SubscribeButton(channel: ChannelPage, compact: Boolean = false) {
    val services = services
    val library = rememberLibrary()
    val following = library.isSubscribed(channel.id)
    val colors = Blazix.colors
    val press = rememberPress()
    Row(
        Modifier
            .then(if (compact) Modifier.padding(end = 4.dp) else Modifier.fillMaxWidth())
            .height(if (compact) 40.dp else 44.dp)
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.pill)
            .background(if (following) colors.surface else colors.text)
            .clickable(interactionSource = press, indication = null) {
                services.library.toggleSubscription(SavedChannel(channel.id, channel.name, channel.avatar.firstOrNull()?.url))
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) Spacer(Modifier.width(18.dp))
        if (following) {
            Icon(BlazixIcons.Bell, null, tint = colors.text, modifier = Modifier.size(18.dp))
            Text("Subscribed", style = Blazix.type.label, modifier = Modifier.padding(start = 8.dp))
        } else {
            Text("Subscribe", style = Blazix.type.label.copy(color = colors.ground))
        }
        if (compact) Spacer(Modifier.width(18.dp))
    }
}

/**
 * The tabs as words in a row, the open one underlined, kept at the top while the page scrolls. On a computer they
 * are larger, [end] follows them, and a line runs under the whole row, as on the service's site.
 */
@Composable
private fun ChannelTabs(tabs: List<ChannelTab>, open: ChannelTab?, onPick: (ChannelTab?) -> Unit, wide: Boolean = false, end: @Composable () -> Unit = {}) {
    val colors = Blazix.colors
    if (wide) {
        Column(Modifier.fillMaxWidth().background(colors.ground)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { each ->
                    val selected = if (open == null) each.kind == ChannelTabKind.Home else open.title == each.title
                    Column(
                        Modifier
                            .width(IntrinsicSize.Max)
                            .clip(BlazixShapes.small)
                            .clickable { onPick(if (each.kind == ChannelTabKind.Home) null else each) }
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            each.title,
                            style = Blazix.type.title.copy(fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) colors.text else colors.muted),
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(BlazixShapes.pill).background(if (selected) colors.accent else colors.ground))
                    }
                }
                Spacer(Modifier.width(8.dp))
                end()
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        }
        return
    }
    SideRow(
        Modifier.bleed(Gutter).fillMaxWidth().background(colors.ground),
        contentPadding = PaddingValues(horizontal = Gutter - 8.dp),
    ) {
        items(tabs, key = { it.title }) { each ->
            val selected = if (open == null) each.kind == ChannelTabKind.Home else open.title == each.title
            Column(
                Modifier
                    .clip(BlazixShapes.small)
                    .clickable { onPick(if (each.kind == ChannelTabKind.Home) null else each) }
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    each.title,
                    style = Blazix.type.label.copy(color = if (selected) colors.text else colors.muted),
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Box(Modifier.width(28.dp).height(3.dp).clip(BlazixShapes.pill).background(if (selected) colors.accent else colors.ground))
            }
        }
    }
}

/** Home: the featured video, then each shelf as a row to swipe through. */
private fun LazyListScope.channelHome(channel: ChannelPage, navigator: Navigator, wide: Boolean = false) {
    channel.featured?.let { video ->
        item("featured") { if (wide) WideFeatured(video) { navigator.open(video) } else VideoCard(video, { navigator.open(video) }) }
    }
    channel.sections.forEachIndexed { index, shelf ->
        item("section$index") { ChannelShelf(shelf, navigator) }
    }
    if (channel.featured == null && channel.sections.isEmpty()) {
        item("home-empty") { EmptyState(BlazixIcons.Home, "Nothing on Home", "Look through the channel's other tabs.") }
    }
}

/** One shelf of Home: its title, the way to its playlist, and its videos side by side. */
@Composable
private fun ChannelShelf(shelf: Shelf, navigator: Navigator) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShelfHeader(
            null,
            shelf.title,
            Modifier.padding(top = 6.dp),
            onSeeAll = shelf.playlistId?.let { playlist -> { navigator.open(Screen.Playlist(playlist, shelf.title)) } },
        )
        val videos = shelf.items.filterIsInstance<Item.Video>()
        // The arrows stand level with the middle of the pictures, where a shelf's cards all have one of a size.
        val pictured = shelf.items.all { it is Item.Playlist || (it is Item.Video && !it.isShort) }
        SideRow(
            Modifier.bleed(Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = Gutter),
            arrowsAt = if (pictured) SHELF_CARD * 9 / 32 else null,
        ) {
            // What is tapped on a shelf plays with the shelf's own videos, or short videos, after it.
            if (videos.isNotEmpty() && videos.size == shelf.items.size && videos.all { it.isShort }) {
                items(videos, key = { it.key }) { video -> ShortTile(video, { navigator.openFrom(video, videos, shelf.title) }) }
            } else {
                items(shelf.items, key = { it.key }) { item -> ShelfCard(item, { navigator.openFrom(item, shelf.items, shelf.title, id = shelf.playlistId) }) }
            }
        }
    }
}

/** A video, playlist or channel on a shelf, small enough for the next one to peek in. */
@Composable
private fun ShelfCard(item: Item, onClick: () -> Unit) {
    val press = rememberPress()
    val tap = Modifier.pressScale(press, 0.97f).clickable(interactionSource = press, indication = null, onClick = onClick)
    when (item) {
        is Item.Video -> Column(Modifier.width(SHELF_CARD).then(tap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Thumbnail(item.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = item.cornerLabel())
            Text(item.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.metaLine(withChannel = false), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        is Item.Playlist -> Column(Modifier.width(SHELF_CARD).then(tap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StackedThumbnail(item.thumbnails.firstOrNull()?.url, Modifier.fillMaxWidth(), count = item.sizeText)
            Text(item.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("View full playlist", style = Blazix.type.caption, maxLines = 1)
        }
        is Item.Channel -> Column(Modifier.width(96.dp).then(tap), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(80.dp)) {
                Initial(item.name, Modifier.size(80.dp))
                AsyncImage(item.thumbnails.firstOrNull()?.url, null, Modifier.size(80.dp).clip(CircleShape))
            }
            Text(item.name, style = Blazix.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val SHELF_CARD = 240.dp

/** The Shorts tab: upright pictures three to a row, more as the page nears its end. */
private fun LazyListScope.shortsGrid(content: com.blazify.video.ui.blocks.Paged, navigator: Navigator, name: String) {
    val shorts = content.items.filterIsInstance<Item.Video>()
    shorts.chunked(3).forEachIndexed { row, three ->
        item("shorts$row") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // A short tapped plays among the channel's own short videos, from that one on.
                three.forEach { video -> ShortTile(video, { navigator.openFrom(video, content.items, "Shorts from $name", owner = name) }, Modifier.weight(1f)) }
                repeat(3 - three.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    item("shorts-footer") {
        val scope = rememberCoroutineScope()
        LaunchedEffect(content, content.items.size, content.hasMore) {
            if (content.hasMore && !content.failed) content.loadMore()
        }
        when {
            content.failed -> ProblemState(onRetry = { scope.launch { content.retry() } })
            content.loading && content.items.isEmpty() -> ShortsGridSkeleton()
            content.loading || content.hasMore -> Shimmer(Modifier.fillMaxWidth().height(6.dp).clip(BlazixShapes.pill))
            content.items.isEmpty() -> EmptyState(BlazixIcons.Shorts, "No short videos", "This channel hasn't made any yet.")
        }
    }
}

@Composable
private fun ShortsGridSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { Shimmer(Modifier.weight(1f).aspectRatio(9f / 16f).clip(BlazixShapes.small)) }
            }
        }
    }
}

/** The posts a channel has made, a page at a time. */
@Stable
private class PostList(private val first: suspend () -> PostPage?, private val more: suspend (String) -> PostPage?) {
    var posts by mutableStateOf(emptyList<ChannelPost>())
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var started = false

    val hasMore: Boolean get() = next != null

    suspend fun start() {
        if (started) return
        started = true
        load { first() }
    }

    suspend fun loadMore() {
        val key = next ?: return
        if (loading) return
        load { more(key) }
    }

    suspend fun retry() {
        if (posts.isEmpty()) {
            started = false
            start()
        } else {
            loadMore()
        }
    }

    private suspend fun load(fetch: suspend () -> PostPage?) {
        loading = true
        failed = false
        try {
            val page = offScreen(fetch)
            if (page == null) {
                failed = true
            } else {
                posts = (posts + page.posts).distinctBy { it.id }
                next = page.next
            }
        } finally {
            loading = false
        }
    }
}

private fun LazyListScope.postList(list: PostList, navigator: Navigator) {
    items(list.posts, key = { "post:${it.id}" }) { post -> PostCard(post, navigator) }
    item("posts-footer") {
        val scope = rememberCoroutineScope()
        LaunchedEffect(list, list.posts.size, list.hasMore) {
            if (list.hasMore && !list.failed) list.loadMore()
        }
        when {
            list.failed -> ProblemState(onRetry = { scope.launch { list.retry() } })
            list.loading && list.posts.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { repeat(2) { PostSkeleton() } }
            list.loading || list.hasMore -> Shimmer(Modifier.fillMaxWidth().height(6.dp).clip(BlazixShapes.pill))
            list.posts.isEmpty() -> EmptyState(BlazixIcons.Comment, "No posts", "This channel hasn't posted anything yet.")
        }
    }
}

/** A post: who and when, its words, its pictures, video or poll, and how many liked and commented. */
@Composable
private fun PostCard(post: ChannelPost, navigator: Navigator) {
    val colors = Blazix.colors
    val uri = LocalUriHandler.current
    var whole by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(colors.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp)) {
                Initial(post.authorName, Modifier.size(32.dp))
                AsyncImage(post.authorAvatar.firstOrNull()?.url, null, Modifier.size(32.dp).clip(CircleShape))
            }
            Text(post.authorName.orEmpty(), style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            post.publishedText?.let { Text(it, style = Blazix.type.caption, maxLines = 1) }
        }
        if (post.text.isNotBlank()) {
            val accent = colors.accent
            Text(
                remember(post.text, accent) { linkedText(post.text, accent, onTime = {}, onLink = { link -> if (!navigator.openLink(link)) uri.openUri(link) }) },
                style = Blazix.type.body,
                maxLines = if (whole) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { whole = !whole },
            )
        }
        post.images.firstOrNull()?.let { first ->
            if (post.images.size == 1) {
                Thumbnail(first.firstOrNull()?.url, Modifier.fillMaxWidth().aspectRatio(1f), shape = BlazixShapes.small)
            } else {
                SideRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(post.images) { sizes -> Thumbnail(sizes.firstOrNull()?.url, Modifier.size(220.dp), shape = BlazixShapes.small) }
                }
            }
        }
        post.video?.let { video ->
            Column(
                Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { navigator.open(video) },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Thumbnail(video.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = video.cornerLabel())
                Text(video.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.metaLine(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (post.poll.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                post.poll.forEach { choice ->
                    Text(
                        choice,
                        style = Blazix.type.label,
                        modifier = Modifier.fillMaxWidth().clip(BlazixShapes.small).background(colors.raised).padding(12.dp, 10.dp),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            post.likesText?.let { likes -> Count(BlazixIcons.ThumbUp, likes) }
            post.commentsText?.let { comments -> Count(BlazixIcons.Comment, comments) }
        }
    }
}

@Composable
private fun Count(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Blazix.colors.muted, modifier = Modifier.size(16.dp))
        Text(text, style = Blazix.type.caption)
    }
}

@Composable
private fun PostSkeleton() {
    Column(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Shimmer(Modifier.size(32.dp).clip(CircleShape))
            Shimmer(Modifier.width(120.dp).height(12.dp).clip(BlazixShapes.pill))
        }
        Shimmer(Modifier.fillMaxWidth(0.95f).height(12.dp).clip(BlazixShapes.pill))
        Shimmer(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(BlazixShapes.pill))
        Shimmer(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(BlazixShapes.small))
    }
}

/** The shape of a channel's page while it loads. */
@Composable
private fun ChannelSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Shimmer(Modifier.fillMaxWidth().aspectRatio(6.2f).clip(BlazixShapes.card))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Shimmer(Modifier.size(80.dp).clip(CircleShape))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Shimmer(Modifier.width(180.dp).height(18.dp).clip(BlazixShapes.pill))
                Shimmer(Modifier.width(120.dp).height(12.dp).clip(BlazixShapes.pill))
                Shimmer(Modifier.width(150.dp).height(12.dp).clip(BlazixShapes.pill))
            }
        }
        Shimmer(Modifier.fillMaxWidth().height(12.dp).clip(BlazixShapes.pill))
        Shimmer(Modifier.fillMaxWidth().height(44.dp).clip(BlazixShapes.pill))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { repeat(4) { Shimmer(Modifier.width(56.dp).height(14.dp).clip(BlazixShapes.pill)) } }
        Shimmer(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(BlazixShapes.card))
    }
}

/** The bar at the top while searching the channel: the words, Search on the keyboard, and back to the tabs. */
@Composable
private fun ChannelSearchBar(initial: String, onSearch: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val colors = Blazix.colors
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(BlazixIcons.Back, "Stop searching", onClose)
        Row(
            Modifier.weight(1f).height(44.dp).clip(BlazixShapes.pill).background(colors.surface).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Search this channel", style = Blazix.type.body.copy(color = colors.faint))
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = Blazix.type.body,
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        onSearch(text)
                        keyboard?.hide()
                        focusManager.clearFocus()
                    }),
                    modifier = Modifier.keepsTypedKeys().fillMaxWidth().focusRequester(focus),
                )
            }
            if (text.isNotEmpty()) IconButton(BlazixIcons.Close, "Clear", { text = "" }, tint = colors.muted)
        }
    }
}

/** Everything the channel says about itself: its whole description, its links, and its numbers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelAboutSheet(channel: ChannelPage, onClose: () -> Unit) {
    val services = services
    val uri = LocalUriHandler.current
    val about by produceState<ChannelAbout?>(null, channel.id) { value = offScreen { services.engine.channels.about(channel) } }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.9f).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(channel.name, style = Blazix.type.heading)
            val text = about?.description ?: channel.description
            text?.takeIf { it.isNotBlank() }?.let { words ->
                SelectionContainer {
                    val accent = Blazix.colors.accent
                    Text(
                        remember(words, accent) { linkedText(words, accent, onTime = {}, onLink = { uri.openUri(it) }) },
                        style = Blazix.type.body,
                    )
                }
            }
            val links = about?.links.orEmpty()
            if (links.isNotEmpty()) {
                Text("Links", style = Blazix.type.title)
                links.forEach { link ->
                    AboutRow(BlazixIcons.Link, link.title, link.url.removePrefix("https://").removePrefix("http://")) { uri.openUri(link.url) }
                }
            }
            Text("More info", style = Blazix.type.title)
            val info = about
            (info?.address ?: channel.handle?.let { "www.youtube.com/$it" })?.let { AboutRow(BlazixIcons.Globe, it, null) { services.share(channelAddress(channel, channel.id)) } }
            (info?.subscribersText ?: channel.subscribersText)?.let { AboutRow(BlazixIcons.Person, it, null) }
            (info?.videosText ?: channel.videosText)?.let { AboutRow(BlazixIcons.Play, it, null) }
            info?.viewsText?.let { AboutRow(BlazixIcons.Chart, it, null) }
            info?.joinedText?.let { AboutRow(BlazixIcons.Calendar, it, null) }
            info?.country?.let { AboutRow(BlazixIcons.Place, it, null) }
            if (info == null) Shimmer(Modifier.fillMaxWidth().height(14.dp).clip(BlazixShapes.pill))
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(BlazixShapes.pill).background(Blazix.colors.raised).clickable { services.share(channelAddress(channel, channel.id)) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(BlazixIcons.Share, null, tint = Blazix.colors.text, modifier = Modifier.size(18.dp))
                Text("Share channel", style = Blazix.type.label, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun AboutRow(icon: ImageVector, title: String, detail: String?, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(BlazixShapes.small).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Blazix.colors.muted, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
