package com.blazify.video.ui.screens

import androidx.compose.runtime.snapshotFlow
import com.blazify.video.ui.blocks.PullLoader
import com.blazify.video.ui.blocks.SideRow
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.mutableStateMapOf
import com.blazify.video.core.browse.SearchFilter
import com.blazify.video.ui.blocks.WideShortsShelf
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import com.blazify.video.ui.blocks.gridColumns
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import com.blazify.video.ui.blocks.FetchPicturesAhead
import com.blazify.video.ui.blocks.clickable
import kotlinx.coroutines.delay
import com.blazify.video.ui.blocks.LocalChapterPeek
import com.blazify.video.ui.blocks.ChapterPeek
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.home.HomeShelf
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.ContinueRail
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.FeedSkeleton
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.ShelfHeader
import com.blazify.video.ui.blocks.Wordmark
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.lookAhead
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.blocks.shelfPreviewSize
import com.blazify.video.ui.blocks.videosText
import com.blazify.video.ui.blocks.withoutShorts
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberConnected
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.LocalPreview
import com.blazify.video.ui.play.rememberPreview
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/**
 * Home: what to pick up again, then shelves made from what the person watched
 * and follows, and today's topic pages. The chips switch to one topic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navigator: Navigator) {
    val services = services
    // Only the parts of the library Home shows are followed, each on its own, so noting where a video is, every
    // few seconds as it plays, doesn't build the whole page again.
    val libraryNow = services.library.library.collectAsState()
    val groups by remember { derivedStateOf { libraryNow.value.groups } }
    val followedChannels by remember { derivedStateOf { libraryNow.value.subscriptions } }
    val unfinished by remember { derivedStateOf { libraryNow.value.unfinished.take(CONTINUE_SHOWN) } }
    val anyUnfinished by remember { derivedStateOf { unfinished.isNotEmpty() } }
    var topic by rememberKept("topic") { mutableStateOf<Topic?>(null) }
    // Built once from the library as it was when Home opened, so liking a video doesn't reshuffle the page.
    var snapshot by rememberKept("library") { mutableStateOf(services.library.current) }
    var refreshing by remember { mutableStateOf(false) }
    var subscriptions by rememberKept("subscriptions") { mutableStateOf(false) }
    var round by rememberKept("round") { mutableStateOf(0) }
    val account = rememberAccount()
    val signedIn = account != null
    // Switching to another account starts Home over with that account's feed.
    val accountId = account?.id
    // Signed in, Home is the person's own endless feed, as in the service's app, or their subscriptions.
    val own = signedIn && topic == null
    val feed = rememberPaged(
        "feed",
        "$subscriptions|$round|$own|$accountId",
        first = { if (!own) null else if (subscriptions) services.engine.home.subscriptions() else services.engine.home.recommended() },
        more = { services.engine.home.more(it) },
    )
    FetchPicturesAhead(feed.items)
    // Not signed in, Subscriptions is the newest from the channels followed on this device, or from
    // one group of them.
    var group by rememberKept("group") { mutableStateOf<String?>(null) }
    val chosenGroup = groups.firstOrNull { it.id == group }
    val followed = chosenGroup?.let { picked -> followedChannels.filter { it.id in picked.channelIds } } ?: followedChannels
    val local = subscriptions && !signedIn && topic == null
    val latest = rememberLoad("followed", "$round|${followed.map { it.id }}|$local") {
        if (!local) emptyList() else services.engine.subscriptionFeed.latest(followed, shorts = true).takeIf { it.isNotEmpty() }
    }
    val shelves = rememberLoad("shelves", "$topic|$signedIn|$accountId") {
        val chosen = topic
        if (chosen == null) {
            services.engine.home.build(snapshot).takeIf { it.isNotEmpty() }
        } else {
            services.engine.topics.get(chosen)?.map { HomeShelf(chosen.title, it.title, it.items) }
        }
    }
    FetchPicturesAhead((shelves.state as? Load.Ready)?.value?.flatMap { it.items }.orEmpty())
    val layout = Blazix.appearance.cards
    val prefs = rememberPreferences()
    // On a computer, as on the service's site: a row of short videos after the first shelf, found from what was
    // watched last, and each shelf opening in place under Show more.
    val wide = LocalWide.current
    val seed = remember(snapshot) { snapshot.history.firstOrNull { !it.isShort }?.title?.split(' ')?.filter { it.length > 2 }?.take(SHORTS_SEED_WORDS)?.joinToString(" ") }
    val homeShorts = rememberLoad("home-shorts", "$seed|${wide && prefs.shortsInFeeds && topic == null}") {
        if (!wide || !prefs.shortsInFeeds || topic != null) return@rememberLoad emptyList()
        services.engine.search.first(seed ?: "shorts", SearchFilter.Shorts)?.items?.filterIsInstance<Item.Video>()?.filter { it.isShort }.orEmpty()
    }
    val opened = remember { mutableStateMapOf<String, Boolean>() }
    // The first videos are looked up ahead, so tapping one starts at once; not while one
    // is already playing, as when the app was opened from a link, so it gets the network to itself.
    val watching = navigator.player.video != null
    LaunchedEffect(shelves.state, feed.items.size > 0, watching) {
        if (watching) return@LaunchedEffect
        val ready = (shelves.state as? Load.Ready)?.value?.flatMap { it.items }.orEmpty()
        (if (own) feed.items else ready).filterIsInstance<Item.Video>().filter { !it.isShort }.take(PREFETCH)
            .forEach { lookAhead(services, it.id.value) }
    }
    val list = rememberKept("list", topic) { LazyListState() }
    // A reload Home starts by itself (back online, or trying an unreachable feed again) opens at the top like a pull.
    val reloadToTop = remember { booleanArrayOf(false) }
    // Home opening keeps to its very top while its first rows arrive: rows landing above the one it showed as the
    // feed came in left it opened partway down, its first pictures cut under the chips. A scroll of the person's
    // own ends this at once, and a Home come back to keeps its place.
    val settling = rememberKept("settling", topic) { booleanArrayOf(true) }
    LaunchedEffect(list) {
        if (!settling[0]) return@LaunchedEffect
        withTimeoutOrNull(SETTLE_MS) {
            snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
                if (settling[0] && (index != 0 || offset != 0)) list.scrollToItem(0)
            }
        }
        settling[0] = false
    }

    val preview = rememberPreview(list, navigator)
    LaunchedEffect(shelves.state, feed.loading, latest.state) {
        if (shelves.state !is Load.Loading && !feed.loading && latest.state !is Load.Loading) {
            // A Home built afresh opens at its top. The list keeps to the video that was first before, and
            // when the new feed has that video further down it would open partway down, beside it.
            if (refreshing || reloadToTop[0]) list.scrollToItem(0)
            refreshing = false
            reloadToTop[0] = false
        }
    }
    CompositionLocalProvider(LocalPreview provides preview) {
    // Pulling Home down builds it again, from what the person did since. On a computer nothing is pulled, as on
    // the service's site: Home or the name at the top builds it again, and the feed shows its shapes while it comes.
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            if (wide) return@PullToRefreshBox
            refreshing = true
            snapshot = services.library.current
            if (own || local) round++ else shelves.retry()
        },
        modifier = Modifier.fillMaxSize(),
        state = pull,
        indicator = {
            if (!wide) {
                PullToRefreshDefaults.IndicatorBox(state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter), containerColor = Blazix.colors.raised) {
                    PullLoader(pulled = { pull.distanceFraction }, loading = refreshing)
                }
            }
        },
    ) {
    val online = rememberConnected()
    // Home couldn't be reached: its feed failed, as when Wi-Fi has just gone and the phone hasn't said so yet.
    val unreachable = (own && feed.failed && feed.items.isEmpty()) || (!own && !local && shelves.state is Load.Failed)
    // Back online, Home loads afresh and says so for a moment; a feed that failed while online is tried again.
    var backOnline by remember { mutableStateOf(false) }
    var wasOffline by remember { mutableStateOf(!online) }
    fun reload() {
        reloadToTop[0] = true
        snapshot = services.library.current
        if (own || local) round++ else shelves.retry()
    }
    LaunchedEffect(online) {
        if (!online) {
            wasOffline = true
            return@LaunchedEffect
        }
        if (!wasOffline) return@LaunchedEffect
        wasOffline = false
        reload()
        backOnline = true
        delay(BACK_ONLINE_MS)
        backOnline = false
    }
    // When the offline page ("Can't reach YouTube", Ready to watch) gives way to the online feed, the list kept the
    // old page's place and opened partway down the new one, its first picture cut under the chips. Unless the person
    // had scrolled down themselves, the new feed starts at its top.
    val wasUnreachable = remember { booleanArrayOf(unreachable) }
    LaunchedEffect(unreachable) {
        val switched = wasUnreachable[0] && !unreachable
        wasUnreachable[0] = unreachable
        if (!switched) return@LaunchedEffect
        withFrameNanos { }
        if (list.firstVisibleItemIndex <= 2) list.scrollToItem(0)
    }
    LaunchedEffect(unreachable, online) {
        if (!unreachable || !online) return@LaunchedEffect
        delay(RETRY_UNREACHABLE_MS)
        reload()
    }
    // Subscriptions in a wide window's guide: Home's own feed of the channels followed.
    val subscriptionsSeen = rememberKept("subscriptions-seen") { intArrayOf(navigator.subscriptionsAsked) }
    LaunchedEffect(navigator.subscriptionsAsked) {
        if (navigator.subscriptionsAsked == subscriptionsSeen[0]) return@LaunchedEffect
        subscriptionsSeen[0] = navigator.subscriptionsAsked
        topic = null
        subscriptions = true
        list.scrollToItem(0)
    }
    // Home's tab tapped again on Home: to the top, and built afresh, with the spinner pulling down shows.
    val refreshesSeen = rememberKept("refreshes-seen") { intArrayOf(navigator.homeRefreshes) }
    LaunchedEffect(navigator.homeRefreshes) {
        if (navigator.homeRefreshes == refreshesSeen[0]) return@LaunchedEffect
        refreshesSeen[0] = navigator.homeRefreshes
        list.animateScrollToItem(0)
        refreshing = true
        reload()
    }
    // What is downloaded, newest first, for Home with no connection.
    val saved = rememberDownloads().filter { it.isDone }.mapNotNull { it.toItem() }
    // A video with chapters shows them under its card, as the service's app does in its feed.
    val peek: @Composable (Item.Video) -> Unit = { video ->
        ChapterPeek(video) { chapter ->
            navigator.player.startAt = chapter.startMs / 1000
            navigator.open(video)
        }
    }
    // The header and the chips float over the feed, as in the service's app: scrolling down slides them
    // away with the feed, any scroll up brings them straight back, and at the very top they always show.
    val density = LocalDensity.current
    var topHeight by remember { mutableIntStateOf(0) }
    var topShift by remember { mutableFloatStateOf(0f) }
    // As in the service's app, the chips fold away under the header a second after the app opens,
    // and any scroll back up brings them back with it.
    var chipsShown by remember { mutableStateOf(!chipsFolded) }
    LaunchedEffect(Unit) {
        if (chipsFolded) return@LaunchedEffect
        delay(CHIPS_FOLD_MS)
        chipsFolded = true
        chipsShown = false
    }
    val quickReturn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) settling[0] = false
                topShift = (topShift + available.y).coerceIn(-topHeight.toFloat(), 0f)
                if (available.y > 0f) chipsShown = true
                return Offset.Zero
            }
        }
    }
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(atTop) { if (atTop) topShift = 0f }
    CompositionLocalProvider(LocalChapterPeek provides peek) {
    // Clipped, so the header sliding away goes under the status bar instead of over it.
    Box(Modifier.fillMaxSize().clipToBounds().nestedScroll(quickReturn)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(start = 20.dp, top = with(density) { topHeight.toDp() } + 8.dp, end = 20.dp, bottom = footRoom()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (backOnline && online) {
                item("back-online") {
                    Row(
                        Modifier.fillMaxWidth().clip(BlazixShapes.pill).background(Blazix.colors.accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(BlazixIcons.Wifi, null, tint = Blazix.colors.accent, modifier = Modifier.size(18.dp))
                        Text("Back online", style = Blazix.type.label.copy(color = Blazix.colors.accent))
                    }
                }
            }
            // With no connection, or when Home can't be reached, Home says so and shows what is on the
            // device, the way it shows a feed.
            if (!online || unreachable) {
                item("offline") {
                    Row(
                        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(BlazixIcons.Offline, null, tint = Blazix.colors.accent, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (!online) "You're offline" else "Can't reach YouTube right now", style = Blazix.type.title)
                            Text(
                                if (saved.isEmpty()) "Nothing is downloaded yet. Turn on Offline picks, or download videos, to have something ready next time."
                                else "${videosText(saved.size)} ready on this device",
                                style = Blazix.type.caption,
                            )
                        }
                        if (online) Text("Try again", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable { reload() }.padding(10.dp, 6.dp))
                    }
                }
                if (saved.isNotEmpty()) {
                    item("offline-title") { ShelfHeader("On this device", "Ready to watch", Modifier.padding(top = 4.dp)) }
                    feed(saved, layout, navigator::open, keyPrefix = "offline:")
                }
                return@LazyColumn
            }
            if (topic == null && !subscriptions && prefs.homeContinueWatching && anyUnfinished) {
                item("continue") {
                    ContinueRail(unfinished, { saved -> saved.toItem()?.let(navigator::open) }, Modifier.riseIn(2))
                }
            }
            if (local) {
                if (groups.isNotEmpty()) {
                    item("groups") {
                        SideRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { Chip("All", chosenGroup == null, { group = null }) }
                            items(groups, key = { it.id }) { each -> Chip(each.name, each.id == group, { group = each.id }) }
                        }
                    }
                }
                when (val state = latest.state) {
                    Load.Loading -> item("followed-loading") { FeedSkeleton() }
                    Load.Failed -> item("followed-failed") {
                        if (chosenGroup != null && followed.isEmpty()) {
                            EmptyState(BlazixIcons.Rows, "No channels in this group yet", "Add some from Groups on your Subscriptions list in the Library.")
                        } else if (followed.isEmpty()) {
                            EmptyState(BlazixIcons.Bell, "No channels followed yet", "Tap Subscribe on a channel and its new videos come here.")
                        } else {
                            ProblemState(onRetry = latest::retry)
                        }
                    }
                    is Load.Ready -> feed(if (prefs.shortsInFeeds) state.value else state.value.withoutShorts(), layout, navigator::open, keyPrefix = "followed:")
                }
            } else if (own) {
                pagedFeed(feed, layout, navigator::open, keyPrefix = "feed:", withShorts = prefs.shortsInFeeds)
            } else {
                when (val state = shelves.state) {
                    Load.Loading -> item("loading") { FeedSkeleton() }
                    Load.Failed -> item("failed") { ProblemState(onRetry = shelves::retry) }
                    is Load.Ready -> if (wide) {
                        val all = state.value
                        val shorts = (homeShorts.state as? Load.Ready)?.value.orEmpty()
                        shelves(all.take(1), layout, navigator, prefs.shortsInFeeds, opened = opened)
                        if (shorts.size >= SHORTS_SHELF_MIN) item("home-shorts") { WideShortsShelf(shorts, navigator::open) }
                        shelves(all.drop(1), layout, navigator, prefs.shortsInFeeds, from = 1, opened = opened)
                    } else {
                        shelves(state.value, layout, navigator, prefs.shortsInFeeds)
                    }
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { topHeight = it.height }
                .graphicsLayer { translationY = topShift }
                .background(Blazix.colors.ground)
                .padding(horizontal = 20.dp),
        ) {
            // Wide, the window's own bar across the top has the name, the search and the account.
            if (!LocalWide.current) Row(Modifier.fillMaxWidth().padding(top = 12.dp).riseIn(0), verticalAlignment = Alignment.CenterVertically) {
                Wordmark()
                // While incognito, Home says so, so it is never left on by mistake.
                if (rememberPreferences().incognito) {
                    Text(
                        "Incognito",
                        style = Blazix.type.label.copy(color = Blazix.colors.accent),
                        modifier = Modifier.padding(start = 10.dp).clip(BlazixShapes.pill).background(Blazix.colors.accent.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                // Search lives in Explore; with Explore out of the bar, it opens here instead.
                IconButton(BlazixIcons.Search, "Search", { navigator.openSearchHere() })
                if (services.inbox != null) BellButton { navigator.open(Screen.Notifications) }
                AvatarButton { navigator.open(Screen.Account) }
            }
            // On a computer the chips stay, as on the service's site.
            AnimatedVisibility(visible = online && !unreachable && (chipsShown || LocalWide.current), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                SideRow(Modifier.padding(top = 12.dp, bottom = 10.dp).riseIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Chip("All", topic == null && !subscriptions, {
                            if (topic == null && !subscriptions) {
                                if (own) round++ else shelves.retry()
                            }
                            topic = null
                            subscriptions = false
                        })
                    }
                    if (signedIn || followed.isNotEmpty()) {
                        item { Chip("Subscriptions", subscriptions && topic == null, { topic = null; subscriptions = true }) }
                    }
                    // Music opens the music side, the same page as Explore's Music, rather than a feed of music videos.
                    items(Topic.entries) { each ->
                        Chip(each.title, topic == each, {
                            if (each == Topic.Music) {
                                navigator.open(Screen.Music)
                            } else {
                                topic = each
                                subscriptions = false
                            }
                        })
                    }
                }
            }
        }
    }
    }
    }
    }
}

/** Shelves on a feed: each one's header with "See all" when there is more, and its first items in the chosen layout. */
/**
 * Shelves on a feed: each one's header, and its first items in the chosen layout. With [opened], as on a computer,
 * a shelf with more opens in place under Show more, and folds again under Show less; without it, the header's
 * See all opens all of it as a page. [from] counts on from shelves shown before these.
 */
fun LazyListScope.shelves(
    list: List<HomeShelf>,
    layout: CardLayout,
    navigator: Navigator,
    withShorts: Boolean = true,
    from: Int = 0,
    opened: MutableMap<String, Boolean>? = null,
) {
    val shown = shelfPreviewSize(layout)
    val kept = if (withShorts) list else list.map { it.copy(items = it.items.withoutShorts()) }.filter { it.items.isNotEmpty() }
    kept.forEachIndexed { at, shelf ->
        val index = at + from
        val key = "shelf$index"
        val open = opened?.get(key) == true
        item(key) {
            ShelfHeader(
                shelf.reason,
                shelf.title,
                Modifier.padding(top = 8.dp),
                onSeeAll = if (opened == null && shelf.items.size > shown) {
                    { navigator.open(Screen.Shelf(shelf.reason, shelf.title, shelf.items)) }
                } else {
                    null
                },
            )
        }
        // In a grid, whole rows only, so a shelf never ends on a row with a gap in it.
        val columns = gridColumns.value
        val taken = (if (open) shelf.items else shelf.items.take(shown)).let { first -> if (layout == CardLayout.Grid && first.size >= columns) first.take(first.size / columns * columns) else first }
        feed(taken, layout, navigator::open, keyPrefix = "$key:")
        if (opened != null && shelf.items.size > shown) {
            item("$key-more") { ShowMore(open) { opened[key] = !open } }
        }
    }
}

/** Show more, or Show less, as a pill on a line across the page, as the service's site has under its shelves. */
@Composable
private fun ShowMore(open: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Blazix.colors.line))
        Row(
            Modifier.width(360.dp).height(40.dp).clip(BlazixShapes.pill).border(1.dp, Blazix.colors.line, BlazixShapes.pill).clickable(onClick = onClick),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (open) "Show less" else "Show more", style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.width(8.dp))
            Icon(if (open) BlazixIcons.Up else BlazixIcons.Down, null, tint = Blazix.colors.text, modifier = Modifier.size(20.dp))
        }
        Box(Modifier.weight(1f).height(1.dp).background(Blazix.colors.line))
    }
}

/** How many words of the last video watched find the short videos on a computer's Home, and the fewest it shows. */
private const val SHORTS_SEED_WORDS = 3
private const val SHORTS_SHELF_MIN = 4

/** How many of Home's first videos are looked up ahead. */
private const val PREFETCH = 2

/** How many videos to pick up again Continue watching shows. */
private const val CONTINUE_SHOWN = 12

/** How long Home says it is back online. */
private const val BACK_ONLINE_MS = 2_500L

/** How long Home waits before trying a feed again that failed while the phone says it is online. */
private const val RETRY_UNREACHABLE_MS = 6_000L

/** The chips have folded away once since the app opened; Home coming back later keeps them as the scroll left them. */
private var chipsFolded = false

/** How long after the app opens the chips fold away. */
private const val CHIPS_FOLD_MS = 1_000L

/** How long Home keeps to its top as it first fills, unless the person scrolls first. */
private const val SETTLE_MS = 8_000L

