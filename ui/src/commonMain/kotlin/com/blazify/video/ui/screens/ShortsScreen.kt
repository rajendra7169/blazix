package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.PictureLoader
import com.blazify.video.ui.blocks.playedLine
import com.blazify.video.ui.play.ShortCommentsPanel
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.Engine
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.ChannelTabKind
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.ShortDetails
import com.blazify.video.core.browse.ShortsPage
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.browse.Votes
import com.blazify.video.core.browse.compactCount
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.DownloadSheet
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.downloadLabel
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.LocalPictureInPicture
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.frame.note
import com.blazify.video.ui.frame.rememberConnected
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibraryPart
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.CommentList
import com.blazify.video.ui.play.CommentsSheet
import com.blazify.video.ui.play.shownLikes
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.play.PlayerState
import com.blazify.video.ui.play.RoundButton
import com.blazify.video.ui.play.ShortCommentsSheet
import com.blazify.video.ui.play.onThisDevice
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlin.math.roundToInt
import kotlin.random.Random
import com.blazify.video.core.net.Diagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The short videos to swipe through: a starting point, then more as the person nears the end, however they came to it. */
@Stable
class ShortsQueue internal constructor(
    private val engine: Engine,
    private val startId: String?,
    private val interests: List<String>,
    private val library: LibraryState = LibraryState(),
    /** A list to start with, such as a channel's short videos, with what the service would show next after it. */
    private val fixed: List<String>? = null,
    /** Nothing after the list, as for the short videos downloaded, with no connection. */
    private val ends: Boolean = false,
) {
    // A fixed list is known at once, so the pager can open on any short in it.
    var ids: List<String> by mutableStateOf(fixed.orEmpty())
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

    /**
     * More to follow these, so there is always a next one: the service's next lot, else what it would show after the
     * last one here, else after one picked afresh. It can stop handing out more partway, and a list opened from a
     * channel or a sound has no next lot at all.
     */
    internal suspend fun more() {
        if (busy || ends || ids.isEmpty()) return
        busy = true
        try {
            if (next?.let { key -> added(offScreen { engine.shorts.more(key) }) } == true) return
            if (added(offScreen { engine.shorts.after(ids.last()) })) return
            val seed = freshSeed() ?: return
            added(offScreen { engine.shorts.after(seed) }, first = seed)
        } finally {
            busy = false
        }
    }

    /** Whether [page], after [first] if there is one, brought any short video not here yet. */
    private fun added(page: ShortsPage?, first: String? = null): Boolean {
        val all = (ids + listOfNotNull(first) + page?.ids.orEmpty()).distinct()
        val grew = all.size > ids.size
        ids = all
        page?.let {
            next = it.next
            noteAdverts(it)
        }
        return grew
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
fun ShortsScreen(startId: String?, navigator: Navigator, fixed: List<String>? = null, ends: Boolean = false) {
    val services = services
    val playback = services.playback.onThisDevice
    // Opened from the tab, each visit starts somewhere new, on the shorts got ready ahead when there are some;
    // opened from a short in a feed, that short. With no connection, the short videos downloaded.
    val visit = if (startId == null) navigator.shortsVisits else 0
    val online = rememberConnected()
    val downloads = rememberDownloads()
    // From the tab, the short left playing comes back first, from where it was; the ones after it are new.
    val resumed = navigator.lastShort.takeIf { startId == null && fixed == null }
    val queue = rememberKept("queue", startId, visit, fixed, ends) {
        val library = services.library.current
        when {
            // Opened from a list, such as a sound's page, the short videos of that list first, from the one tapped.
            fixed != null -> ShortsQueue(services.engine, startId, interestsOf(library), library, fixed = fixed, ends = ends)
            startId == null && !services.connected.value -> {
                val saved = downloads.filter { it.isDone && it.isShort }.map { it.id }.shuffled()
                val first = resumed?.first?.takeIf { it in saved }
                ShortsQueue(services.engine, null, emptyList(), library, fixed = listOfNotNull(first) + saved.filter { it != first }, ends = true)
            }
            startId == null && resumed != null -> ShortsQueue(services.engine, resumed.first, interestsOf(library), library)
            startId == null -> ShortsAhead.queue?.takeIf { it.ids.isNotEmpty() }?.also { ShortsAhead.queue = null }
                ?: ShortsQueue(services.engine, null, interestsOf(library), library)
            else -> ShortsQueue(services.engine, startId, interestsOf(library), library)
        }
    }
    val offline = remember(queue) { !online }
    LaunchedEffect(queue) { queue.start() }
    // Where the person was in the queue, and how far into each short, kept for coming back from a channel or a sound.
    // A fixed list opens on the short tapped in it, with the ones before it a swipe back, as Offline's Shorts do.
    val at = rememberKept("at", queue) { intArrayOf(fixed?.indexOf(startId)?.coerceAtLeast(0) ?: 0) }
    val resumeAt = rememberKept("resume", queue) { mutableMapOf<String, Long>().apply { resumed?.let { (id, at) -> put(id, at) } } }
    val pager = rememberPagerState(initialPage = at[0]) { queue.ids.size }
    LaunchedEffect(pager.settledPage) { at[0] = pager.settledPage }
    // Sound off stays off from one short to the next, as in the service's app, until turned back on.
    var muted by rememberKept("muted") { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // The short video swiped to plays as the finger lifts, while it slides in, not once it has come to rest.
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val showing = if (dragged) pager.settledPage else pager.targetPage
    val active = queue.ids.getOrNull(showing)
    val getReady = rememberLookAhead()

    LaunchedEffect(active) {
        val id = active ?: return@LaunchedEffect
        // Short videos take the one player, so the video in the mini player gives way, as it does in the service's own app.
        if (navigator.player.video != null) navigator.player.close()
        playback.load(id, (resumeAt.remove(id) ?: 0) / 1000, loop = !services.preferences.current.shortsAutoAdvance)
        navigator.shortPlaying = id
        playback.setMuted(muted)
        playback.setSpeed(1f)
        // The next ones are found, and the very next fetched, while this one plays, so a swipe starts at once.
        getReady(queue.ids, id)
    }
    LaunchedEffect(queue.ids.size) {
        getReady(queue.ids, active ?: return@LaunchedEffect)
    }
    // The short showing that hasn't started a few seconds after it was asked for, as when finding it hung, or what was
    // got ready ahead for it had gone stale, is found afresh once rather than spinning for ever; one never handed to
    // the player is handed to it again.
    LaunchedEffect(active) {
        val id = active ?: return@LaunchedEffect
        val started = withTimeoutOrNull(FIRST_START_MS) {
            playback.state.first { it.id == id && (it.problem != null || it.playing || it.positionMs > 0 || !it.loading) }
        }
        if (started != null || !services.connected.value || navigator.player.video != null) return@LaunchedEffect
        val handed = playback.state.value.id == id
        Diagnostics.warn("shorts", "short $id hadn't started after ${FIRST_START_MS / 1000} s, so it was ${if (handed) "found afresh" else "handed to the player again"}")
        if (handed) playback.retry() else playback.load(id, 0, loop = !services.preferences.current.shortsAutoAdvance)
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
    // Asked again while near the end, less and less often, as the asking can fail on a bad connection and then nothing
    // would come next until the person moved.
    LaunchedEffect(pager.settledPage, queue.ids.size) {
        var wait = MORE_AGAIN_MS
        while (queue.ids.size - pager.settledPage <= LOAD_MORE_WITHIN) {
            queue.more()
            delay(wait)
            wait = minOf(wait * 2, MORE_AGAIN_MOST_MS)
        }
    }
    // With "Short videos move on", the one that ends gives way to the next.
    val ended by remember { playback.state.map { it.ended && it.id == active } }.collectAsState(false)
    LaunchedEffect(ended) {
        // Not while the short is watched in the full player, which moving on would close.
        if (ended && navigator.player.video == null && services.preferences.current.shortsAutoAdvance && pager.currentPage + 1 < queue.ids.size) {
            pager.animateScrollToPage(pager.currentPage + 1)
        }
    }
    // The short showing as the screen goes, not the one it opened on.
    val activeNow by rememberUpdatedState(active)
    // Opened from a feed, Back makes the short playing small, carrying on in the mini player as a video does, and the
    // mini player brings it back here, among the same short videos.
    DisposableEffect(queue) {
        val shrinks = {
            val now = playback.state.value
            val id = activeNow
            VideoId.of(id.orEmpty())?.takeIf { now.id == id && now.problem == null }?.let { video ->
                Item.Video(
                    video, now.title.orEmpty(), now.channelName, null, now.durationMs.takeIf { it > 0 }?.div(1000), null, null,
                    listOf(Image(picture(id!!), null, null)), isLive = false, isShort = false, badges = emptyList(),
                ) to Screen.Shorts(id, fixed = queue.ids, ends = ends)
            }
        }
        if (startId != null) navigator.shortShrinks = shrinks
        onDispose { if (navigator.shortShrinks === shrinks) navigator.shortShrinks = null }
    }
    DisposableEffect(Unit) {
        onDispose {
            playback.state.value.let { now -> if (now.id in queue.ids && now.positionMs > 0) resumeAt[now.id!!] = now.positionMs }
            // Left from the tab, the short playing is kept, to come back to; from a feed or a sound, the tab's own one stays.
            if (startId == null && fixed == null) {
                val now = playback.state.value
                navigator.lastShort = activeNow?.let { id -> id to (if (now.id == id) now.positionMs else resumeAt[id] ?: 0) }
            }
            // Made small into the mini player, it plays on there.
            if (playback.state.value.id in queue.ids && navigator.player.video?.id?.value != playback.state.value.id) playback.pause()
            playback.ready(null)
            if (navigator.shortPlaying in queue.ids) navigator.shortPlaying = null
        }
    }

    // In the picture-in-picture window only the short video playing shows, and it can't be swiped.
    val inWindow = LocalPictureInPicture.current
    // A short's comments open: the icons along the top fade, leaving the shrunk short alone above them.
    var commentsOpen by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(shortsClean) }
    val topIcons by animateFloatAsState(if (commentsOpen) 0f else 1f, label = "top icons")
    // On a computer, as on the service's site: the short upright in the middle with its buttons beside it, on the
    // page's own ground, and arrows at the right to the one before and the next.
    val wide = LocalWide.current && !inWindow
    // Full screen on a computer: the short alone on black, as tall as the screen; leaving the shorts leaves it.
    val full = wide && navigator.shortsFullscreen
    DisposableEffect(Unit) { onDispose { navigator.shortsFullscreen = false } }
    // On a computer ↑ and ↓ move to the previous short and the next, as the arrows at the side do. A step is counted
    // from the short the last one was heading for, so one pressed while the slide is still under way goes one further
    // rather than to the same short again. After each step the keys rest a moment: a key held down repeats some thirty
    // times a second, and moves on only a few times.
    if (wide) {
        DisposableEffect(navigator) {
            navigator.shortsTakeArrows = true
            onDispose { navigator.shortsTakeArrows = false }
        }
        LaunchedEffect(navigator, pager) {
            var resting = false
            navigator.shortsArrowSteps.collect { by ->
                if (resting) return@collect
                val to = (pager.targetPage + by).coerceIn(0, (pager.pageCount - 1).coerceAtLeast(0))
                if (to == pager.targetPage) return@collect
                launch { pager.animateScrollToPage(to) }
                resting = true
                launch {
                    delay(ARROW_REST_MS)
                    resting = false
                }
            }
        }
    }
    // On a computer a short's comments open beside it, as on the service's site, the short moving aside for them.
    val panel by animateDpAsState(if (wide && commentsOpen) COMMENTS_WIDTH + COMMENTS_GAP else 0.dp, label = "comments room")
    BoxWithConstraints(Modifier.fillMaxSize().background(if (wide && !full) Blazix.colors.ground else Color.Black)) {
    val margin = if (full) 0.dp else WIDE_SHORT_MARGIN
    val tall = maxHeight - margin * 2
    val shape = if (wide) Modifier.align(Alignment.TopCenter).padding(top = margin).height(tall).width(tall * 9f / 16f + SIDE_ROOM + 12.dp + panel) else Modifier.fillMaxSize()
    if (wide && queue.ids.isNotEmpty()) {
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PageArrow(BlazixIcons.Up, "Previous short", pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
            PageArrow(BlazixIcons.Down, "Next short", pager.currentPage + 1 < queue.ids.size) { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
        }
    }
    Box(shape) {
        when {
            queue.ids.isNotEmpty() -> VerticalPager(
                pager,
                Modifier.fillMaxSize(),
                key = { queue.ids[it] },
                beyondViewportPageCount = 1,
                userScrollEnabled = !inWindow,
            ) { index ->
                ShortPage(
                    queue.ids[index], index == showing, playback, navigator, clean = clean, panel = panel,
                    commentsWanted = commentsOpen,
                    onComments = { open -> if (index == showing) commentsOpen = open },
                )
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
        if (!inWindow) {
            // Back when opened from somewhere, and on the right sound, search and more, as in the service's app.
            Row(Modifier.fillMaxWidth().padding(end = if (wide) SIDE_ROOM + 12.dp + panel else 0.dp).graphicsLayer { alpha = topIcons }.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (startId != null && !clean) TopIcon(BlazixIcons.Back, "Back") { navigator.back() }
                Spacer(Modifier.weight(1f))
                // A clean screen: everything over the shorts goes, until this is tapped again; it stays as
                // shorts are swiped, and only this stays, faintly, to bring the rest back.
                Box(Modifier.graphicsLayer { alpha = if (clean) 0.55f else 1f }) {
                    TopIcon(if (clean) BlazixIcons.EyeOff else BlazixIcons.Eye, if (clean) "Show everything" else "Clean screen") {
                        clean = !clean
                        shortsClean = clean
                    }
                }
                if (queue.ids.isNotEmpty() && !clean) {
                    TopIcon(if (muted) BlazixIcons.VolumeOff else BlazixIcons.Volume, if (muted) "Sound on" else "Sound off") {
                        muted = !muted
                        playback.setMuted(muted)
                    }
                }
                val hiddenTabs = Blazix.appearance.hiddenTabs
                if (!clean) TopIcon(BlazixIcons.Search, "Search") { navigator.openSearch(Tab.Explore.name in hiddenTabs) }
                // Only on a computer: the shorts filling the screen, and back.
                if (wide && !clean) {
                    TopIcon(if (full) BlazixIcons.ExitFullscreen else BlazixIcons.Fullscreen, if (full) "Leave full screen (f)" else "Full screen (f)") {
                        navigator.shortsFullscreen = !full
                    }
                }
                if (active != null && !clean) TopIcon(BlazixIcons.DotsUpright, "More") { menuFor = active }
            }
        }
    }
    }
    menuFor?.let { id ->
        ShortMenu(id, navigator, onFewer = {
            // Fewer like it: on to the next short at once.
            scope.launch { if (pager.currentPage + 1 < queue.ids.size) pager.animateScrollToPage(pager.currentPage + 1) }
        }, onClose = { menuFor = null })
    }
}

@Composable
private fun ShortPage(
    id: String,
    active: Boolean,
    playback: Playback,
    navigator: Navigator,
    clean: Boolean = false,
    panel: Dp = 0.dp,
    commentsWanted: Boolean = false,
    onComments: (Boolean) -> Unit = {},
) {
    val services = services
    val scope = rememberCoroutineScope()
    // What plays, read without where it is, which moves four times a second: only the seek bar follows that,
    // so the short's page isn't built again on every tick. The library likewise, only the parts shown.
    val playerNow = playback.state.collectAsState()
    val mine by remember(id) { derivedStateOf { (playerNow.value.takeIf { it.id == id } ?: PlayerState(id = id, loading = true)).copy(positionMs = 0, bufferedMs = 0) } }
    val liked by rememberLibraryPart(id) { it.isLiked(id) }
    val followedIds by rememberLibraryPart { library -> library.subscriptions.mapTo(HashSet()) { it.id } }
    var noted by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    // Tapping the title opens it in full with the description; tapping again, or anywhere, closes it.
    var open by remember(id) { mutableStateOf(false) }
    // The short's page: how many liked it and commented, and the way to its comments. The ones
    // beside it are read too, so the counts are there before a swipe.
    val page by produceState<VideoPage?>(null, id) { value = offScreen { services.engine.videoPage(id) } }
    // Who made it, with their picture, and its sound, as the service shows them over the short.
    val details by produceState<ShortDetails?>(null, id) { value = offScreen { services.engine.shorts.details(id) } }
    // How many disliked, as the open project estimates it, when that is asked for and counts aren't hidden.
    val settings = services.preferences.preferences.collectAsState()
    val showVotes by remember { derivedStateOf { settings.value.dislikes && !settings.value.hideCounts } }
    val votes by produceState<Votes?>(null, id, showVotes) { value = if (showVotes) offScreen { services.engine.community.votes(id) } else null }
    val kept = rememberDownloads().firstOrNull { it.id == id }
    val comments = remember(page?.commentsKey) { page?.commentsKey?.let { CommentList(services.engine.comments, it) } }
    // While the comments are open the short shrinks into the room above them, still playing, and its
    // words and buttons fade away, as in the service's app.
    var commentsTop by remember(id) { mutableStateOf<Float?>(null) }
    var pageTop by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(showComments) { onComments(showComments) }
    // Comments left open go on to the next short as it comes in, its own comments showing, as in the service's
    // app; the short scrolled away from puts its own away.
    LaunchedEffect(active) {
        if (active && commentsWanted) showComments = true
        if (!active) showComments = false
    }
    val chrome by animateFloatAsState(if (showComments || clean) 0f else 1f, label = "short words")
    // Where the short's picture is on the screen, shrunk or not, so a tap above the comments knows whether it was on it.
    var pictureAt by remember { mutableStateOf(Rect.Zero) }
    if (showComments && !LocalWide.current) comments?.let { list ->
        ShortCommentsSheet(
            list,
            onClose = { showComments = false },
            onTop = { commentsTop = it },
            // With the comments open, a tap on the shrunk short plays or pauses it, as at full size; a tap beside it puts the comments away.
            onTapAbove = { at -> if (pictureAt.contains(at)) { if (active) playback.toggle() } else showComments = false },
        )
    }
    LaunchedEffect(active, mine.title) {
        val title = mine.title
        if (active && title != null && !noted) {
            noted = true
            if (services.preferences.current.keepsHistory) {
                services.library.watched(SavedVideo(id, title, mine.channelName, isShort = true, picture = picture(id)))
            }
        }
    }
    val title = details?.title ?: page?.title ?: mine.title
    val channelName = mine.channelName ?: page?.channel?.name ?: kept?.channelName
    val channelId = details?.channelId ?: page?.channel?.id ?: kept?.channelId
    val channelPicture = details?.channelPicture ?: kept?.channelPictureFile ?: kept?.channelPicture
    val sound = details?.sound
    fun openChannel() {
        channelId?.let { navigator.open(Screen.Channel(it, channelName, ChannelTabKind.Shorts)) }
    }
    fun openSound() {
        sound?.let { navigator.open(Screen.Sound(it.pageKey, it.title, it.picture, id)) }
    }

    val saved = SavedVideo(id, title.orEmpty(), channelName, isShort = true, picture = picture(id))
    var disliked by remember(id) { mutableStateOf(false) }
    fun setLiked(now: Boolean) {
        if (now == liked) return
        services.library.toggleLike(saved)
        if (now) disliked = false
        if (services.engine.signedIn) scope.launch { if (now) services.engine.actions.like(id) else services.engine.actions.unrate(id) }
    }

    // Held down, the short plays faster until let go, as in the service's app.
    var hurried by remember(id) { mutableStateOf(false) }
    // Tapped twice, the short is liked, never unliked, with a heart rising where the finger was.
    val hearts = remember(id) { mutableStateListOf<HeartTap>() }
    // The tap watcher outlives this drawing, so it likes through the latest state, not the one it started with.
    val likeIt by rememberUpdatedState { setLiked(true) }
    // The buttons for the short: down its side over the picture on a phone; beside it on a computer, as the
    // service's site has them.
    val wide = LocalWide.current
    val actions: @Composable () -> Unit = {
        ShortAction(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", shownLikes(page?.likesText, votes) ?: "Like", lit = liked) { setLiked(!liked) }
        ShortAction(if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (disliked) "Disliked" else "Dislike", votes?.let { compactCount(it.dislikes) } ?: "Dislike") {
            disliked = !disliked
            if (disliked && liked) services.library.toggleLike(saved)
            if (services.engine.signedIn) scope.launch { if (disliked) services.engine.actions.dislike(id) else services.engine.actions.unrate(id) }
        }
        ShortAction(BlazixIcons.Comment, "Comments", page?.commentsText ?: "Comments") { showComments = true }
        ShortAction(BlazixIcons.Share, "Share", "Share") { services.share("https://youtube.com/shorts/$id") }
        services.downloads?.let { downloads ->
            val (label, lit) = downloadLabel(id)
            ShortAction(if (lit) BlazixIcons.Check else BlazixIcons.Offline, label, label) {
                if (!lit) {
                    val best = services.preferences.current.downloadQuality.maxHeight ?: 0
                    downloads.add(id, saved.title, saved.channelName, picture(id), mine.durationMs / 1000, true, best, false)
                }
            }
        }
        // The sound's picture, as the service's app has it at the foot of the column, opening the sound.
        sound?.let { heard ->
            Thumbnail(
                heard.picture ?: channelPicture,
                Modifier
                    .padding(top = 4.dp)
                    .size(38.dp)
                    .border(2.dp, WHITE, SOUND_SHAPE)
                    .clickable { openSound() },
                shape = SOUND_SHAPE,
            )
        }
    }
    Row(Modifier.fillMaxSize()) {
        Box(
            Modifier
                // On a computer the short keeps its upright shape, whatever room the comments beside it take.
                .then(if (wide) Modifier.fillMaxHeight().aspectRatio(9f / 16f) else Modifier.weight(1f).fillMaxHeight())
                .then(if (wide) Modifier.clip(WIDE_SHORT_SHAPE).background(Color.Black) else Modifier)
                .onGloballyPositioned { pageTop = it.positionOnScreen().y }
                .pointerInput(id, active) {
                    detectTapGestures(
                        onPress = {
                            tryAwaitRelease()
                            if (hurried) {
                                playback.setSpeed(1f)
                                hurried = false
                            }
                        },
                        onLongPress = {
                            if (active && !open) {
                                playback.setSpeed(services.preferences.current.holdSpeed)
                                hurried = true
                            }
                        },
                        onDoubleTap = { at ->
                            if (active && !open) {
                                likeIt()
                                hearts += HeartTap(at, Random.nextInt(-HEART_TILT, HEART_TILT + 1).toFloat())
                            }
                        },
                        onTap = { if (open) open = false else if (active) playback.toggle() },
                    )
                },
        ) {
            // The video, already showing its first picture when it was got ready ahead; its own upright
            // picture until then, so swiping never shows a black screen.
            Box(
                Modifier.fillMaxSize().layout { measurable, constraints ->
                    // The same shape, as tall as the room between the page's top and the comments' top edge.
                    val full = constraints.maxHeight
                    val height = commentsTop?.let { top -> (top - pageTop).roundToInt().coerceIn(0, full) } ?: full
                    val width = (constraints.maxWidth.toLong() * height / full.coerceAtLeast(1)).toInt()
                    val picture = measurable.measure(Constraints.fixed(width, height))
                    layout(constraints.maxWidth, full) { picture.place((constraints.maxWidth - width) / 2, 0) }
                },
            ) {
                Box(Modifier.fillMaxSize().onGloballyPositioned { pictureAt = Rect(it.positionOnScreen(), it.size.toSize()) }) {
                    playback.PictureOf(id, Modifier.fillMaxSize(), fill = true) { Poster(id, Modifier.fillMaxSize()) }
                    // Play, and the spinner while it loads, sit in the middle of the picture, shrunk above the comments too.
                    if (!LocalPictureInPicture.current && !(active && mine.problem != null)) {
                        if (active && !mine.loading && !mine.playing && !open) {
                            RoundButton(BlazixIcons.Play, "Play", Modifier.align(Alignment.Center), 64) { playback.toggle() }
                        }
                        if (active && mine.loading) LoadingSpinner(Modifier.align(Alignment.Center))
                    }
                }
            }
            if (LocalPictureInPicture.current) return@Box
            if (active && mine.problem != null) {
                Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(mine.problem.orEmpty(), style = Blazix.type.body.copy(color = WHITE))
                    PrimaryButton("Try again", onClick = playback::retry)
                }
            }
            hearts.forEach { heart -> key(heart) { HeartBurst(heart) { hearts.remove(heart) } } }
            if (hurried) {
                Text(
                    "${speedText(services.preferences.current.holdSpeed)}  ▸▸",
                    style = Blazix.type.label.copy(color = WHITE),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp).clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // Faded out for a clean screen, the words and buttons go altogether, so no tap lands on them unseen.
            if (chrome > 0f) {
                // The words at the bottom, over a soft shade so they read on any picture; darker while the title is open.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chrome }
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = if (open) 0.85f else 0.6f))))
                        // Above the seek line's room to grab it, so a finger for one never lands on the other.
                        .padding(start = 12.dp, top = 48.dp, end = SIDE_ROOM, bottom = SEEK_ROOM - 8.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val toChannel = Modifier.clickable(enabled = channelId != null, interactionSource = remember { MutableInteractionSource() }, indication = null) { openChannel() }
                            Thumbnail(channelPicture, Modifier.size(32.dp).then(toChannel), shape = CircleShape)
                            (details?.handle ?: channelName)?.let { name ->
                                Text(name, style = Blazix.type.label.copy(color = WHITE, shadow = SHADE), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).then(toChannel))
                            }
                            channelId?.let { channel ->
                                val following = channel in followedIds
                                Text(
                                    if (following) "Subscribed" else "Subscribe",
                                    style = Blazix.type.label.copy(color = if (following) WHITE else Color.Black, fontSize = 13.sp),
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(BlazixShapes.pill)
                                        .background(if (following) WHITE.copy(alpha = 0.22f) else WHITE)
                                        .clickable {
                                            services.library.toggleSubscription(SavedChannel(channel, channelName ?: details?.handle.orEmpty(), channelPicture))
                                            if (services.engine.signedIn) scope.launch { if (following) services.engine.actions.unsubscribe(channel) else services.engine.actions.subscribe(channel) }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                        title?.let { words ->
                            val toggle = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open }
                            if (open) {
                                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).then(toggle), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(words, style = Blazix.type.body.copy(color = WHITE, shadow = SHADE))
                                    listOfNotNull(page?.viewsText, page?.relativeDateText).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                                        Text(it, style = Blazix.type.caption.copy(color = WHITE.copy(alpha = 0.75f)))
                                    }
                                    page?.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = Blazix.type.caption.copy(color = WHITE.copy(alpha = 0.9f))) }
                                }
                            } else {
                                Text(words, style = Blazix.type.body.copy(color = WHITE, shadow = SHADE), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = toggle)
                            }
                        }
                        sound?.let { heard ->
                            Row(
                                Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { openSound() },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(BlazixIcons.Music, null, tint = WHITE, modifier = Modifier.size(14.dp))
                                Text(heard.title, style = Blazix.type.caption.copy(color = WHITE, shadow = SHADE), maxLines = 1, modifier = Modifier.basicMarquee())
                            }
                        }
                    }
                }

                if (!wide) Column(
                    Modifier.align(Alignment.BottomEnd).graphicsLayer { alpha = chrome }.padding(end = 4.dp, bottom = SEEK_ROOM - 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { actions() }

            }
            // How far it has played, along the foot, staying where it is while the video catches up after a jump;
            // loading shows as a small spinner in the middle instead, as in the service's app.
            if (active && mine.durationMs > 0 && !clean) {
                ShortSeekBarFor(playerNow, id, mine.durationMs, Modifier.align(Alignment.BottomStart)) { ms -> services.playback.onThisDevice.seekTo(ms) }
            }
        }
        if (wide) {
            Column(
                Modifier.width(SIDE_ROOM + 12.dp).fillMaxHeight().padding(start = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { actions() }
            // The comments, beside the short and as tall, coming in as the room for them opens.
            Box(Modifier.width(panel).fillMaxHeight().clipToBounds()) {
                if (showComments) comments?.let { list ->
                    ShortCommentsPanel(
                        list,
                        onClose = { showComments = false },
                        Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = COMMENTS_GAP).width(COMMENTS_WIDTH).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/** One of the buttons down the side of a short video: a plain white icon with its count or name under it. */
@Composable
private fun ShortAction(icon: ImageVector, label: String, under: String, lit: Boolean = false, onClick: () -> Unit) {
    if (LocalWide.current) {
        // Beside the short on a computer: a round grey button with its count or name under it, as on the service's site.
        val hover = remember { MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (hovered) Blazix.colors.raised else Blazix.colors.surface).hoverable(hover)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, label, tint = if (lit) LOVED else Blazix.colors.text, modifier = Modifier.size(24.dp)) }
            Text(under, style = Blazix.type.label.copy(fontSize = 12.sp), maxLines = 1)
        }
        return
    }
    Column(
        Modifier.width(SIDE_ROOM - 8.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ShadedIcon(icon, label, 30, tint = if (lit) LOVED else WHITE)
        Text(under, style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp, shadow = SHADE), maxLines = 1)
    }
}

/** A white icon with a faint shadow under it, so it reads on a light picture without a background. */
@Composable
private fun ShadedIcon(icon: ImageVector, label: String?, size: Int, tint: Color = WHITE) {
    Box {
        Icon(icon, null, tint = Color.Black.copy(alpha = 0.35f), modifier = Modifier.size(size.dp).offset(0.6.dp, 1.dp))
        Icon(icon, label, tint = tint, modifier = Modifier.size(size.dp))
    }
}

/** A plain icon button over short videos, at the top: back, sound on or off, search and more. */
@Composable
private fun TopIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ShadedIcon(icon, label, 26)
    }
}

/**
 * More for the short video playing, as the service's app has under its dots: saving it, watching it
 * in the full player, downloading it, and fewer like it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShortMenu(id: String, navigator: Navigator, onFewer: () -> Unit, onClose: () -> Unit) {
    val services = services
    // What plays, read without where it is, so the menu isn't built again four times a second.
    val playerNow = services.playback.onThisDevice.state.collectAsState()
    val state by remember { derivedStateOf { playerNow.value.copy(positionMs = 0, bufferedMs = 0) } }
    val later by rememberLibraryPart(id) { it.isInWatchLater(id) }
    val page by produceState<VideoPage?>(null, id) { value = offScreen { services.engine.videoPage(id) } }
    val details by produceState<ShortDetails?>(null, id) { value = offScreen { services.engine.shorts.details(id) } }
    val title = details?.title ?: page?.title ?: state.title?.takeIf { state.id == id }.orEmpty()
    val channelName = page?.channel?.name ?: state.channelName?.takeIf { state.id == id }
    val channelId = details?.channelId ?: page?.channel?.id
    val video = VideoId.of(id)?.let { video ->
        Item.Video(
            video, title, channelName, channelId, state.durationMs.takeIf { state.id == id && it > 0 }?.div(1000), null, null,
            listOf(Image(picture(id), null, null)), isLive = false, isShort = true, badges = emptyList(),
        )
    } ?: return onClose()
    val saved = SavedVideo(id, title, channelName, isShort = true, picture = picture(id))
    var saving by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    if (saving) return SaveSheet(saved, onDismiss = onClose)
    if (downloading) return DownloadSheet(video, onClose = onClose)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            if (title.isNotEmpty()) Text(title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            MenuRow(BlazixIcons.Save, "Save to a playlist") { saving = true }
            MenuRow(if (later) BlazixIcons.Check else BlazixIcons.Later, if (later) "Remove from Watch later" else "Save to Watch later") {
                services.library.toggleWatchLater(saved)
                onClose()
            }
            if (services.downloads != null && rememberDownloads().none { it.id == id }) MenuRow(BlazixIcons.Offline, "Download") { downloading = true }
            // The short in the usual player, to seek in it, slow it down or read its captions; it carries on from where it is.
            MenuRow(BlazixIcons.Fullscreen, "Watch in the full player") {
                navigator.player.open(video.copy(isShort = false))
                onClose()
            }
            MenuRow(BlazixIcons.Close, "Not interested") {
                services.library.notInterested(id)
                onFewer()
                onClose()
            }
            channelId?.let { channel ->
                MenuRow(BlazixIcons.Close, "Don't recommend this channel") {
                    services.library.dontRecommend(channel)
                    onFewer()
                    onClose()
                }
            }
        }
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

/** The room kept down the right for the column of buttons. */
private val SIDE_ROOM = 72.dp

/** A short's corners on a computer, and the room above and below it, as on the service's site. */
private val WIDE_SHORT_SHAPE = RoundedCornerShape(12.dp)
private val WIDE_SHORT_MARGIN = 16.dp

/** How wide a short's comments are beside it on a computer, and the gap between them and its buttons. */
private val COMMENTS_WIDTH = 480.dp
private val COMMENTS_GAP = 16.dp

/** A round grey arrow at the right of the shorts on a computer, to the one before or the next. */
@Composable
private fun PageArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(56.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.clip(CircleShape)
            .background(if (hovered && enabled) Blazix.colors.raised else Blazix.colors.surface).hoverable(hover)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Blazix.colors.text, modifier = Modifier.size(26.dp)) }
}

/** A double tap on a short: where on it, and how far its heart leans. */
private class HeartTap(val where: Offset, val tilt: Float)

/** The heart a double tap leaves: it pops up where the finger was, rises a little and fades. */
@Composable
private fun HeartBurst(heart: HeartTap, onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(1f, tween(HEART_MS, easing = LinearEasing))
        onDone()
    }
    val half = with(LocalDensity.current) { (HEART_SIZE / 2).roundToPx() }
    val rise = with(LocalDensity.current) { HEART_RISE.toPx() }
    Icon(
        BlazixIcons.HeartFilled,
        null,
        tint = LOVED,
        modifier = Modifier
            .offset { IntOffset(heart.where.x.toInt() - half, heart.where.y.toInt() - half) }
            .size(HEART_SIZE)
            .graphicsLayer {
                val t = time.value
                // Pops past its size and settles in the first fifth, then floats up and fades in the last half.
                val pop = if (t < 0.2f) 0.5f + 0.7f * (t / 0.2f) else maxOf(1f, 1.2f - (t - 0.2f))
                scaleX = pop
                scaleY = pop
                rotationZ = heart.tilt
                alpha = if (t < 0.5f) 1f else 1f - (t - 0.5f) / 0.5f
                translationY = -rise * maxOf(0f, (t - 0.3f) / 0.7f)
            },
    )
}

private const val HEART_MS = 800
private const val HEART_TILT = 15
private val HEART_SIZE = 96.dp
private val HEART_RISE = 40.dp

private val SOUND_SHAPE = RoundedCornerShape(8.dp)

/** The heart of a short the person loves. */
private val LOVED = Color(0xFFFF3B5C)

private fun picture(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

private val WHITE = Color(0xFFF7F4EF)

/** Searches that find short videos most people enjoy, for someone who hasn't watched anything yet. */
private val DEFAULT_INTERESTS = listOf("shorts", "funny shorts", "satisfying")

/** How many of the person's channels are asked for shorts, and how many interests are kept, per visit. */
private const val FOLLOWED_FOR_SEEDS = 6
private const val INTEREST_COUNT = 6

private const val LOAD_MORE_WITHIN = 4

private const val MORE_AGAIN_MS = 5_000L
private const val MORE_AGAIN_MOST_MS = 60_000L

/** How long ↑ and ↓ rest after moving to another short: a key held down goes through about four a second. */
private const val ARROW_REST_MS = 250L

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
 * How far a short video has played, a thin line along its foot, which can be tapped or dragged to go back or on,
 * as the main player's bar is: the room to grab it is a finger tall above the line, the line thickens under the
 * finger, and the time shows above it while it is dragged.
 */
@Composable
private fun ShortSeekBarFor(state: State<PlayerState>, id: String, durationMs: Long, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    // Read only while the line is drawn, so as the short plays nothing is composed or laid out again: the line is
    // drawn again and that is all, and a screen reader isn't told the page changed four times a second.
    ShortSeekBar({ state.value.takeIf { it.id == id }?.positionMs ?: 0L }, durationMs, modifier, onSeek)
}

@Composable
private fun ShortSeekBar(positionMs: () -> Long, durationMs: Long, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    var pressed by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(1) }
    val held = dragging != null || pressed
    Box(
        modifier
            .fillMaxWidth()
            .height(SEEK_ROOM)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointingHand()
            .pointerInput(durationMs) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                ) { at -> onSeek(((at.x / width).coerceIn(0f, 1f) * durationMs).toLong()) }
            }
            // A drag that starts on it scrubs whichever way it goes, so a slanting one isn't taken for a swipe to
            // the next short.
            .pointerInput(durationMs) {
                detectDragGestures(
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
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-18).dp).background(Color.Black.copy(alpha = 0.55f), BlazixShapes.pill).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        val thick = if (held) 6.dp else 3.dp
        Box(Modifier.fillMaxWidth().height(thick).playedLine(WHITE.copy(alpha = 0.25f), Blazix.colors.accent) { dragging ?: (positionMs().toFloat() / durationMs) })
    }
}

/** How tall the room to grab a short's seek line is, the line at its foot. */
private val SEEK_ROOM = 44.dp

/** A small white spinner over the picture while it loads, shown only after a moment, so a quick load shows nothing. */
@Composable
private fun LoadingSpinner(modifier: Modifier = Modifier) {
    val shown by produceState(false) {
        delay(SPINNER_DELAY_MS)
        value = true
    }
    if (shown) PictureLoader(modifier)
}

/** How long a load takes before its spinner shows. */
private const val SPINNER_DELAY_MS = 400L

/** How long a short may take to start before it is found afresh, once. */
private const val FIRST_START_MS = 8_000L

/** How long after the app opens, or a visit ends, the next visit's short videos are got ready. */
private const val AHEAD_DELAY_MS = 3_000L

/** Shorts show clean, with nothing over them, since the clean-screen button was last turned on; kept while the app runs. */
private var shortsClean = false
