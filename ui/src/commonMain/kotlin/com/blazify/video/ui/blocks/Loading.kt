package com.blazify.video.ui.blocks

import com.blazify.video.ui.frame.LocalWide
import kotlin.time.TimeSource
import com.blazify.video.core.net.Diagnostics
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.look.CardLayout
import com.blazify.video.core.net.Trouble
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs [work], such as fetching a page and reading what came back, away from the
 * thread that draws the screen: reading a large answer there would stall scrolling.
 */
suspend fun <T> offScreen(work: suspend () -> T): T = withContext(Dispatchers.Default) { work() }

/**
 * Looks a video up ahead of the person tapping it: the streams, so it starts at once,
 * and the page under the player, so it shows without loading. With [fetchStart], off
 * mobile data, its first seconds are fetched too, as for what autoplay starts next.
 */
fun CoroutineScope.lookAhead(services: Services, id: String, fetchStart: Boolean = false) {
    if (fetchStart && !services.meteredNetwork()) services.playback.preload(id) else services.playback.prefetch(id)
    launch { offScreen { services.engine.videoPage(id) } }
}

/** Where a load is: still going, done with a value, or failed. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data object Failed : Load<Nothing>
}

/** Something fetched for a screen, which can be fetched again. */
@Stable
class Loader<T> internal constructor() {
    var state: Load<T> by mutableStateOf(Load.Loading)
        internal set
    internal var attempt by mutableIntStateOf(0)
    internal var finished = -1

    fun retry() {
        attempt++
    }
}

/**
 * Fetches with [fetch] for [key], and again on [Loader.retry]. The result is
 * kept with the screen, so coming back to it doesn't fetch again. A null
 * answer counts as a failure, which the screen shows with a way to retry.
 */
@Composable
fun <T> rememberLoad(name: String, key: Any?, fetch: suspend () -> T?): Loader<T> {
    val loader = rememberKept(name, key) { Loader<T>() }
    LaunchedEffect(loader, loader.attempt) {
        if (loader.finished == loader.attempt) return@LaunchedEffect
        loader.state = Load.Loading
        val started = TimeSource.Monotonic.markNow()
        loader.state = offScreen(fetch)?.let { Load.Ready(it) } ?: Load.Failed.also { noteEmpty(name, started.elapsedNow().inWholeMilliseconds) }
        loader.finished = loader.attempt
    }
    return loader
}

/** A list that loads one page at a time as the person scrolls. */
@Stable
class Paged internal constructor(private val first: suspend () -> Page?, private val more: suspend (String) -> Page?, private val name: String = "list") {
    var items: List<Item> by mutableStateOf(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var firstDone = false
    /** How many pages have been read, so a list's foot asks for the next even when one brought nothing new to show. */
    var pagesRead by mutableIntStateOf(0)
        private set
    /** Pages in a row that brought nothing new; past a few, the list is taken to have ended. */
    private var quietPages = 0

    val hasMore: Boolean get() = next != null

    internal suspend fun start() {
        if (firstDone) return
        load { first() }
        firstDone = true
    }

    /** Fetches the next page, unless one is already on its way or there is none. */
    suspend fun loadMore() {
        val key = next ?: return
        if (loading) return
        load(key) { more(key) }
    }

    /** Takes [item] out of the list as shown, as when it was taken out of the playlist; where it was, for [putBack]. */
    fun take(item: Item): Int {
        val at = items.indexOf(item)
        if (at >= 0) items = items - item
        return at
    }

    /** Puts [item] back where [take] found it, as when taking it out didn't go through. */
    fun putBack(item: Item, at: Int) {
        if (at < 0 || item in items) return
        items = items.toMutableList().also { it.add(at.coerceAtMost(it.size), item) }
    }

    suspend fun retry() {
        if (items.isEmpty()) {
            firstDone = false
            start()
        } else {
            loadMore()
        }
    }

    // A load cut short, as when its screen is left, leaves no half state behind.
    private suspend fun load(key: String? = null, fetch: suspend () -> Page?) {
        loading = true
        failed = false
        val started = TimeSource.Monotonic.markNow()
        try {
            val page = offScreen(fetch)
            if (page == null) {
                failed = true
                noteEmpty(name, started.elapsedNow().inWholeMilliseconds)
            } else {
                val known = items.map { it.key }.toSet()
                val fresh = page.items.filter { it.key !in known }
                items = items + fresh
                // A page of nothing new, as a channel's list sometimes sends, is followed by the next, a few at most,
                // and never the same one again: without that the loading mark ran at the list's foot for good.
                quietPages = if (fresh.isEmpty()) quietPages + 1 else 0
                next = page.next?.takeIf { it != key && quietPages < QUIET_PAGES_MOST }
            }
        } finally {
            loading = false
            pagesRead++
        }
    }
}

private const val QUIET_PAGES_MOST = 3

/** A paged list for [key], kept with the screen, starting at once. */
@Composable
fun rememberPaged(name: String, key: Any?, first: suspend () -> Page?, more: suspend (String) -> Page?): Paged {
    val paged = rememberKept(name, key) { Paged(first, more, name) }
    LaunchedEffect(paged) { paged.start() }
    return paged
}

/**
 * [paged]'s items as a feed, then a footer that fetches the next page whenever
 * it comes into view, shows a shimmer while the first page loads, and offers a
 * retry when a page fails. [empty] is shown when there turned out to be nothing.
 */
fun LazyListScope.pagedFeed(
    paged: Paged,
    layout: CardLayout,
    onOpen: (Item) -> Unit,
    keyPrefix: String = "",
    withShorts: Boolean = true,
    oneLineOfShorts: Boolean = false,
    arrange: (List<Item>) -> List<Item> = { it },
    empty: @Composable () -> Unit = {},
) {
    feed(arrange(paged.items), layout, onOpen, keyPrefix, withShorts, oneLineOfShorts)
    item(keyPrefix + "footer") {
        val scope = rememberCoroutineScope()
        LaunchedEffect(paged, paged.pagesRead) {
            if (paged.hasMore && !paged.failed) paged.loadMore()
        }
        when {
            paged.failed -> ProblemState(onRetry = { scope.launch { paged.retry() } })
            // Shaped as the list itself will be, rows beside a video even where the feeds are cards.
            paged.loading && paged.items.isEmpty() -> FeedSkeleton(layout = layout)
            // More coming: the loading mark at the foot of the list.
            paged.loading || paged.hasMore -> MoreLoader()
            paged.items.isEmpty() -> empty()
        }
    }
}

/**
 * A shimmering stand-in for a feed while it loads, shaped like the cards that will
 * arrive in the chosen layout: large pictures from edge to edge, list rows, or a grid.
 */
@Composable
fun FeedSkeleton(modifier: Modifier = Modifier, count: Int = 3, layout: CardLayout = Blazix.appearance.cards) {
    when (layout) {
        CardLayout.Large -> Column(modifier, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            repeat(count) {
                // As wide as the screen, like the cards themselves, with the words kept in from the edges.
                Column(Modifier.bleed(Gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Shimmer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Row(Modifier.padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Shimmer(Modifier.size(36.dp).clip(CircleShape))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Shimmer(Modifier.fillMaxWidth(0.85f).height(14.dp).clip(BlazixShapes.pill))
                            Shimmer(Modifier.width(140.dp).height(12.dp).clip(BlazixShapes.pill))
                        }
                    }
                }
            }
        }
        CardLayout.List -> RowsSkeleton(count * 2, modifier)
        CardLayout.Grid -> {
            // As many columns as the grid has; on a computer each card as the service's site draws its own while
            // it loads: the picture, the channel's round picture, and the lines of words beside it.
            val wide = LocalWide.current
            val columns = gridColumns.value
            Column(modifier, verticalArrangement = Arrangement.spacedBy(if (wide) 36.dp else 18.dp)) {
                repeat(count) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp)) {
                        repeat(columns) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp)) {
                                Shimmer(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(BlazixShapes.small))
                                if (wide) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Shimmer(Modifier.size(36.dp).clip(CircleShape))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                            Shimmer(Modifier.fillMaxWidth(0.92f).height(15.dp).clip(BlazixShapes.pill))
                                            Shimmer(Modifier.fillMaxWidth(0.62f).height(15.dp).clip(BlazixShapes.pill))
                                            Shimmer(Modifier.fillMaxWidth(0.42f).height(12.dp).clip(BlazixShapes.pill))
                                        }
                                    }
                                } else {
                                    Shimmer(Modifier.fillMaxWidth(0.9f).height(12.dp).clip(BlazixShapes.pill))
                                    Shimmer(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(BlazixShapes.pill))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A friendly empty screen: what would be here, and how it gets filled. */
@Composable
fun EmptyState(icon: ImageVector, title: String, help: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Blazix.colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Blazix.colors.accent, modifier = Modifier.size(30.dp))
        }
        Text(title, style = Blazix.type.heading, textAlign = TextAlign.Center)
        Text(help, style = Blazix.type.caption, textAlign = TextAlign.Center)
        action?.let { Box(Modifier.padding(top = 6.dp)) { it() } }
    }
}

/**
 * Shown when something could not be loaded, with a way to try again, and the
 * reason underneath for whoever asks with Details.
 */
@Composable
fun ProblemState(onRetry: () -> Unit, modifier: Modifier = Modifier, message: String = "Couldn't load this. Check the connection and try again.") {
    var details by remember { mutableStateOf(false) }
    val reason = remember { Trouble.last }
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(message, style = Blazix.type.body, textAlign = TextAlign.Center)
        PrimaryButton("Try again", onClick = onRetry)
        if (reason != null) {
            if (details) {
                Text(reason, style = Blazix.type.caption.copy(color = Blazix.colors.faint), textAlign = TextAlign.Center)
            } else {
                Text("Details", style = Blazix.type.caption, modifier = Modifier.clickable { details = true }.padding(4.dp))
            }
        }
    }
}

/** The shape of [rows] videos in a list, picture on the left and words on the right, while they load. */
@Composable
fun RowsSkeleton(rows: Int, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Shimmer(Modifier.listPicture().aspectRatio(16f / 9f).clip(BlazixShapes.small))
                Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Shimmer(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(BlazixShapes.pill))
                    Shimmer(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(BlazixShapes.pill))
                }
            }
        }
    }
}

/**
 * Notes a screen's load that came back with nothing, for the problem report. Some loads answer nothing on
 * purpose and at once, as Home's followed feed while another chip is chosen; one that waited on the
 * network first is a real failure.
 */
private fun noteEmpty(name: String, ms: Long) {
    if (ms >= REAL_LOAD_MS) Diagnostics.warn("screen", "$name couldn't load (nothing after $ms ms)")
    else Diagnostics.info("screen", "$name: nothing to show")
}

/** A load that took this long reached the network. */
private const val REAL_LOAD_MS = 300L
