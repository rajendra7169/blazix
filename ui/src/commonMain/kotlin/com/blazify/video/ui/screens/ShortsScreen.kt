package com.blazify.video.ui.screens

import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextAlign
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberConnected
import kotlinx.coroutines.delay
import com.blazify.video.ui.blocks.durationText
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import com.blazify.video.ui.play.onThisDevice
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.Engine
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.ShortsPage
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.downloadLabel
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.LocalPictureInPicture
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.note
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.CommentList
import com.blazify.video.ui.play.CommentsSheet
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.play.PlayerState
import com.blazify.video.ui.play.RoundButton
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The short videos to swipe through: a starting point, then more as the person nears the end. */
@Stable
class ShortsQueue internal constructor(
    private val engine: Engine,
    private val startId: String?,
    private val interests: List<String>,
    private val library: LibraryState = LibraryState(),
    /** A set list to swipe through and nothing more, such as the short videos downloaded, with no connection. */
    private val fixed: List<String>? = null,
) {
    var ids: List<String> by mutableStateOf(emptyList())
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var busy = false

    internal suspend fun start() {
        if (ids.isNotEmpty() || busy) return
        fixed?.let { list ->
            ids = list
            failed = list.isEmpty()
            return
        }
        busy = true
        failed = false
        try {
            val seed = startId ?: freshSeed()
            if (seed == null) {
                failed = true
                return
            }
            // The first one plays as soon as it is known, while the rest of the feed is still on its way.
            ids = listOf(seed)
            val page = offScreen { engine.shorts.after(seed) }
            ids = (listOf(seed) + page?.ids.orEmpty()).distinct()
            next = page?.next
            page?.let(::noteAdverts)
        } finally {
            busy = false
        }
    }

    /**
     * A short video to start at, picked for the person and different each visit, as in the
     * service's own app: from their own feed when signed in, else the newest shorts of the
     * channels they follow, else shorts about what they watch. Shorts already seen are skipped.
     */
    private suspend fun freshSeed(): String? {
        val seen = library.history.filter { it.isShort }.mapTo(HashSet()) { it.id }
        fun pick(ids: List<String>): String? = ids.filter { it !in seen }.ifEmpty { ids }.shuffled().firstOrNull()
        if (engine.signedIn) {
            val own = offScreen { engine.home.recommended() }?.items.orEmpty().filterIsInstance<Item.Video>().filter { it.isShort }
            pick(own.map { it.id.value })?.let { return it }
        }
        val followed = library.subscriptions.shuffled().take(FOLLOWED_FOR_SEEDS)
        if (followed.isNotEmpty()) {
            val theirs = offScreen { engine.subscriptionFeed.latest(followed, shorts = true) }.filter { it.isShort }
            pick(theirs.map { it.id.value })?.let { return it }
        }
        for (interest in interests.shuffled()) {
            pick(offScreen { engine.shorts.seeds(interest) })?.let { return it }
        }
        return null
    }

    internal suspend fun more() {
        val key = next ?: return
        if (busy) return
        busy = true
        try {
            offScreen { engine.shorts.more(key) }?.let { page ->
                ids = (ids + page.ids).distinct()
                next = page.next
                noteAdverts(page)
            }
        } finally {
            busy = false
        }
    }

    private fun noteAdverts(page: ShortsPage) {
        if (page.adverts > 0) note("left ${page.adverts} adverts out of ${page.adverts + page.ids.size} short videos")
    }

    internal suspend fun retry() {
        failed = false
        start()
    }
}

/** What to look for short videos about: what the person watches, likes and follows, then what anyone might like. */
private fun interestsOf(library: LibraryState): List<String> =
    (library.history.mapNotNull { it.channelName } + library.liked.mapNotNull { it.channelName } + library.subscriptions.map { it.name })
        .distinct().shuffled().take(INTEREST_COUNT) + DEFAULT_INTERESTS

/** The short videos got ready for the next visit to the Shorts tab, the first one's start already fetched. */
private object ShortsAhead {
    var queue: ShortsQueue? by mutableStateOf(null)
}

/**
 * Gets the next visit to the Shorts tab ready while the person is elsewhere: a few seconds after the app
 * opens, and again after each visit, the first short is picked and its start fetched, so the tab opens
 * on a short that plays at once. On mobile data only its streams are found, not the video itself.
 */
@Composable
fun ShortsAheadLoader(navigator: Navigator) {
    val services = services
    val online = rememberConnected()
    val away = navigator.tab != Tab.Shorts
    LaunchedEffect(ShortsAhead.queue, online, away) {
        if (ShortsAhead.queue != null || !online || !away) return@LaunchedEffect
        delay(AHEAD_DELAY_MS)
        val queue = ShortsQueue(services.engine, null, interestsOf(services.library.current), services.library.current)
        queue.start()
        val first = queue.ids.firstOrNull() ?: return@LaunchedEffect
        ShortsAhead.queue = queue
        val playback = services.playback.onThisDevice
        if (services.meteredNetwork()) playback.prefetch(first) else playback.preload(first)
        queue.ids.getOrNull(1)?.let(playback::prefetch)
    }
}

/**
 * Short videos, one screen each, swiped upwards. The one showing plays and
 * loops; the ones beside it wait as pictures. Shown on black in every theme.
 */
@Composable
fun ShortsScreen(startId: String?, navigator: Navigator) {
    val services = services
    val playback = services.playback.onThisDevice
    // Opened from the tab, each visit starts somewhere new, on the shorts got ready ahead when there are some;
    // opened from a short in a feed, that short. With no connection, the short videos downloaded.
    val visit = if (startId == null) navigator.shortsVisits else 0
    val online = rememberConnected()
    val downloads = rememberDownloads()
    val queue = rememberKept("queue", startId, visit) {
        val library = services.library.current
        when {
            startId == null && !services.connected.value ->
                ShortsQueue(services.engine, null, emptyList(), library, fixed = downloads.filter { it.isDone && it.isShort }.map { it.id }.shuffled())
            startId == null -> ShortsAhead.queue?.takeIf { it.ids.isNotEmpty() }?.also { ShortsAhead.queue = null }
                ?: ShortsQueue(services.engine, null, interestsOf(library), library)
            else -> ShortsQueue(services.engine, startId, interestsOf(library), library)
        }
    }
    val offline = remember(queue) { !online }
    LaunchedEffect(queue) { queue.start() }
    val pager = rememberPagerState { queue.ids.size }
    // The short video swiped to plays as the finger lifts, while it slides in, not once it has come to rest.
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val showing = if (dragged) pager.settledPage else pager.targetPage
    val active = queue.ids.getOrNull(showing)
    val getReady = rememberLookAhead()

    LaunchedEffect(active) {
        val id = active ?: return@LaunchedEffect
        // Short videos take the one player, so the video in the mini player gives way, as it does in the service's own app.
        if (navigator.player.video != null) navigator.player.close()
        playback.load(id, 0, loop = !services.preferences.current.shortsAutoAdvance)
        navigator.shortPlaying = id
        playback.setMuted(false)
        playback.setSpeed(1f)
        // The next ones are found, and the very next fetched, while this one plays, so a swipe starts at once.
        getReady(queue.ids, id)
    }
    LaunchedEffect(queue.ids.size) {
        getReady(queue.ids, active ?: return@LaunchedEffect)
    }
    // A short watched in the full player plays on here once that player is closed.
    val playerOpen = navigator.player.video != null
    LaunchedEffect(playerOpen) {
        val id = active ?: return@LaunchedEffect
        if (!playerOpen && playback.state.value.id != id) {
            playback.load(id, 0, loop = !services.preferences.current.shortsAutoAdvance)
            navigator.shortPlaying = id
        }
    }
    LaunchedEffect(pager.settledPage, queue.ids.size) {
        if (queue.ids.size - pager.settledPage <= LOAD_MORE_WITHIN) queue.more()
    }
    // With "Short videos move on", the one that ends gives way to the next.
    val ended by remember { playback.state.map { it.ended && it.id == active } }.collectAsState(false)
    LaunchedEffect(ended) {
        // Not while the short is watched in the full player, which moving on would close.
        if (ended && navigator.player.video == null && services.preferences.current.shortsAutoAdvance && pager.currentPage + 1 < queue.ids.size) {
            pager.animateScrollToPage(pager.currentPage + 1)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (playback.state.value.id in queue.ids) playback.pause()
            playback.ready(null)
            if (navigator.shortPlaying in queue.ids) navigator.shortPlaying = null
        }
    }

    // In the picture-in-picture window only the short video playing shows, and it can't be swiped.
    val inWindow = LocalPictureInPicture.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            queue.ids.isNotEmpty() -> VerticalPager(
                pager,
                Modifier.fillMaxSize(),
                key = { queue.ids[it] },
                beyondViewportPageCount = 1,
                userScrollEnabled = !inWindow,
            ) { index ->
                ShortPage(queue.ids[index], index == showing, playback, navigator)
            }
            queue.failed && offline -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(BlazixIcons.Offline, null, tint = Blazix.colors.accent, modifier = Modifier.size(32.dp))
                Text("You're offline", style = Blazix.type.title.copy(color = WHITE))
                Text("Short videos you download show here, to watch with no connection.", style = Blazix.type.body.copy(color = WHITE.copy(alpha = 0.7f)), textAlign = TextAlign.Center)
            }
            queue.failed -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Couldn't find short videos right now.", style = Blazix.type.body.copy(color = WHITE))
                val scope = rememberCoroutineScope()
                PrimaryButton("Try again", onClick = { scope.launch { queue.retry() } })
            }
            else -> ShortsSkeleton()
        }
        if (startId != null && !inWindow) RoundButton(BlazixIcons.Back, "Back", Modifier.padding(12.dp), 40) { navigator.back() }
    }
}

@Composable
private fun ShortPage(id: String, active: Boolean, playback: Playback, navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val state by playback.state.collectAsState()
    val mine = state.takeIf { it.id == id } ?: PlayerState(id = id, loading = true)
    var noted by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    // The short's page: how many liked it and commented, and the way to its comments. The ones
    // beside it are read too, so the counts are there before a swipe.
    val page by produceState<VideoPage?>(null, id) { value = offScreen { services.engine.videoPage(id) } }
    val comments = remember(page?.commentsKey) { page?.commentsKey?.let { CommentList(services.engine.comments, it) } }
    if (showComments) comments?.let { list -> CommentsSheet(list, onClose = { showComments = false }) }
    LaunchedEffect(active, mine.title) {
        val title = mine.title
        if (active && title != null && !noted) {
            noted = true
            if (services.preferences.current.keepsHistory) {
                services.library.watched(SavedVideo(id, title, mine.channelName, isShort = true, picture = picture(id)))
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (active) playback.toggle() },
    ) {
        // The video, already showing its first picture when it was got ready ahead; its own upright
        // picture until then, so swiping never shows a black screen.
        playback.PictureOf(id, Modifier.fillMaxSize(), fill = true) { Poster(id, Modifier.fillMaxSize()) }
        if (LocalPictureInPicture.current) return@Box
        if (active && mine.problem != null) {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(mine.problem, style = Blazix.type.body.copy(color = WHITE))
                PrimaryButton("Try again", onClick = playback::retry)
            }
        } else if (active && !mine.loading && !mine.playing) {
            RoundButton(BlazixIcons.Play, "Play", Modifier.align(Alignment.Center), 64) { playback.toggle() }
        }

        // The words at the bottom, over a soft shade so they read on any picture.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                .padding(start = 16.dp, top = 48.dp, end = 84.dp, bottom = 20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (mine.channelName ?: page?.channel?.name)?.let { Text(it, style = Blazix.type.label.copy(color = WHITE, shadow = SHADE), maxLines = 1) }
                (mine.title ?: page?.title)?.let { Text(it, style = Blazix.type.body.copy(color = WHITE, shadow = SHADE), maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val saved = SavedVideo(id, mine.title ?: page?.title.orEmpty(), mine.channelName ?: page?.channel?.name, isShort = true, picture = picture(id))
            val liked = library.isLiked(id)
            ShortAction(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", page?.likesText ?: "Like") {
                services.library.toggleLike(saved)
            }
            ShortAction(BlazixIcons.Comment, "Comments", page?.commentsText ?: "Comments") { showComments = true }
            ShortAction(BlazixIcons.Share, "Share", "Share") { services.share("https://youtube.com/shorts/$id") }
            val later = library.isInWatchLater(id)
            ShortAction(if (later) BlazixIcons.Check else BlazixIcons.Later, "Watch later", if (later) "Saved" else "Save") {
                services.library.toggleWatchLater(saved)
            }
            services.downloads?.let { downloads ->
                val (label, lit) = downloadLabel(id)
                ShortAction(if (lit) BlazixIcons.Check else BlazixIcons.Offline, label, label) {
                    if (!lit) {
                        val best = services.preferences.current.downloadQuality.maxHeight ?: 0
                        downloads.add(id, saved.title, saved.channelName, picture(id), mine.durationMs / 1000, true, best, false)
                    }
                }
            }
            // The short in the usual player, to seek in it, slow it down or read its captions; it carries on from where it is.
            ShortAction(BlazixIcons.Fullscreen, "Watch in the full player", "Player") {
                VideoId.of(id)?.let { video ->
                    navigator.player.open(
                        Item.Video(
                            video, saved.title, saved.channelName, page?.channel?.id, mine.durationMs.takeIf { it > 0 }?.div(1000), null, null,
                            listOf(Image(picture(id), null, null)), isLive = false, isShort = false, badges = emptyList(),
                        ),
                    )
                }
            }
        }

        // How far it has played, along the foot, staying where it is while the video catches up after a jump;
        // loading shows as a small spinner in the middle instead, as in the service's app.
        if (active && mine.durationMs > 0) {
            ShortSeekBar(mine.positionMs, mine.durationMs, Modifier.align(Alignment.BottomStart)) { ms -> services.playback.onThisDevice.seekTo(ms) }
        }
        if (active && mine.loading && mine.problem == null) LoadingSpinner(Modifier.align(Alignment.Center))
    }
}

/** One of the buttons down the side of a short video, with its count or name under it. */
@Composable
private fun ShortAction(icon: ImageVector, label: String, under: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RoundButton(icon, label, Modifier, 48, onClick)
        Text(under, style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp, shadow = SHADE), maxLines = 1)
    }
}

/** A short video's upright picture, or its wide one where it has no upright picture. */
@Composable
private fun Poster(id: String, modifier: Modifier) {
    var url by remember(id) { mutableStateOf("https://i.ytimg.com/vi/$id/oardefault.jpg") }
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onError = { if (!url.endsWith("hqdefault.jpg")) url = picture(id) },
        modifier = modifier.background(Color(0xFF111114)),
    )
}

/** The shape of the short videos while the first ones are found: the buttons, the words and a running line. */
@Composable
private fun ShortsSkeleton() {
    val faint = WHITE.copy(alpha = 0.1f)
    Box(Modifier.fillMaxSize().background(Color(0xFF111114))) {
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(5) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(faint))
                    Box(Modifier.width(28.dp).height(8.dp).clip(BlazixShapes.pill).background(faint))
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 84.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(120.dp).height(12.dp).clip(BlazixShapes.pill).background(faint))
            Box(Modifier.fillMaxWidth(0.85f).height(12.dp).clip(BlazixShapes.pill).background(faint))
            Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(BlazixShapes.pill).background(faint))
        }
        LoadingSpinner(Modifier.align(Alignment.Center))
    }
}

/** A soft shadow under white words, so they read over bright pictures too. */
private val SHADE = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f)

private fun picture(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

private val WHITE = Color(0xFFF7F4EF)

/** Searches that find short videos most people enjoy, for someone who hasn't watched anything yet. */
private val DEFAULT_INTERESTS = listOf("shorts", "funny shorts", "satisfying")

/** How many of the person's channels are asked for shorts, and how many interests are kept, per visit. */
private const val FOLLOWED_FOR_SEEDS = 6
private const val INTEREST_COUNT = 6

private const val LOAD_MORE_WITHIN = 4

/** How many short videos ahead are found while one plays. */
private const val PREFETCH = 3

/**
 * Gets the short videos after [id] ready: the next ones' streams found, and the first
 * seconds of the very next ones fetched too, fewer on mobile data.
 */
@Composable
private fun rememberLookAhead(): (List<String>, String) -> Unit {
    val services = services
    return remember(services) {
        { ids, id ->
            val after = ids.drop(ids.indexOf(id) + 1).take(PREFETCH)
            // The very next one is got ready in a player of its own, its first picture already showing.
            services.playback.onThisDevice.ready(after.firstOrNull())
            val fetched = if (services.meteredNetwork()) 1 else PRELOAD
            after.drop(1).forEachIndexed { index, next -> if (index + 1 < fetched) services.playback.onThisDevice.preload(next) else services.playback.onThisDevice.prefetch(next) }
        }
    }
}

/** How many of the next short videos have their first seconds fetched ahead, on Wi-Fi. */
private const val PRELOAD = 2

/**
 * How far a short video has played, along its foot, which can be tapped or dragged to go back or
 * on: the line thickens while held, and the time shows above it.
 */
@Composable
private fun ShortSeekBar(positionMs: Long, durationMs: Long, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableStateOf(1) }
    val shown = dragging ?: (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(durationMs) {
                detectTapGestures { at -> onSeek(((at.x / width).coerceIn(0f, 1f) * durationMs).toLong()) }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { at -> dragging = (at.x / width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragging?.let { onSeek((it * durationMs).toLong()) }
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                ) { change, _ ->
                    change.consume()
                    dragging = (change.position.x / width).coerceIn(0f, 1f)
                }
            },
        contentAlignment = Alignment.BottomStart,
    ) {
        dragging?.let { part ->
            Text(
                "${durationText((part * durationMs).toLong() / 1000)} / ${durationText(durationMs / 1000)}",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-34).dp).background(Color.Black.copy(alpha = 0.55f), BlazixShapes.pill).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        val thick = if (dragging != null) 6.dp else 3.dp
        Box(Modifier.fillMaxWidth().height(thick).background(WHITE.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(shown).height(thick).background(Blazix.colors.accent))
        }
    }
}

/** A small white spinner over the picture while it loads, shown only after a moment, so a quick load shows nothing. */
@Composable
private fun LoadingSpinner(modifier: Modifier = Modifier) {
    val shown by produceState(false) {
        delay(SPINNER_DELAY_MS)
        value = true
    }
    if (shown) CircularProgressIndicator(modifier.size(40.dp), color = WHITE, strokeWidth = 3.dp, trackColor = WHITE.copy(alpha = 0.2f))
}

/** How long a load takes before its spinner shows. */
private const val SPINNER_DELAY_MS = 400L

/** How long after the app opens, or a visit ends, the next visit's short videos are got ready. */
private const val AHEAD_DELAY_MS = 3_000L
