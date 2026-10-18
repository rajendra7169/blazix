package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.Engine
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.downloadLabel
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.Navigator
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
import kotlinx.coroutines.launch

/** The short videos to swipe through: a starting point, then more as the person nears the end. */
@Stable
class ShortsQueue internal constructor(private val engine: Engine, private val startId: String?, private val interests: List<String>) {
    var ids: List<String> by mutableStateOf(emptyList())
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var busy = false

    internal suspend fun start() {
        if (ids.isNotEmpty() || busy) return
        busy = true
        failed = false
        try {
            val seed = startId ?: interests.firstNotNullOfOrNull { offScreen { engine.shorts.seeds(it) }.firstOrNull() }
            if (seed == null) {
                failed = true
                return
            }
            // The first one plays as soon as it is known, while the rest of the feed is still on its way.
            ids = listOf(seed)
            val page = offScreen { engine.shorts.after(seed) }
            ids = (listOf(seed) + page?.ids.orEmpty()).distinct()
            next = page?.next
        } finally {
            busy = false
        }
    }

    internal suspend fun more() {
        val key = next ?: return
        if (busy) return
        busy = true
        try {
            offScreen { engine.shorts.more(key) }?.let { page ->
                ids = (ids + page.ids).distinct()
                next = page.next
            }
        } finally {
            busy = false
        }
    }

    internal suspend fun retry() {
        failed = false
        start()
    }
}

/**
 * Short videos, one screen each, swiped upwards. The one showing plays and
 * loops; the ones beside it wait as pictures. Shown on black in every theme.
 */
@Composable
fun ShortsScreen(startId: String?, navigator: Navigator) {
    val services = services
    val playback = services.playback
    // Start from what the person watched last, else from short videos anyone might like.
    val interests = remember {
        services.library.current.history.mapNotNull { it.channelName }.distinct().take(2) + DEFAULT_INTERESTS
    }
    val queue = rememberKept("queue", startId) { ShortsQueue(services.engine, startId, interests) }
    LaunchedEffect(queue) { queue.start() }
    val pager = rememberPagerState { queue.ids.size }
    val active = queue.ids.getOrNull(pager.settledPage)
    val getReady = rememberLookAhead()

    LaunchedEffect(active) {
        val id = active ?: return@LaunchedEffect
        // Short videos take the one player, so the video in the mini player gives way, as it does in the service's own app.
        if (navigator.player.video != null) navigator.player.close()
        playback.load(id, 0, loop = true)
        playback.setMuted(false)
        playback.setSpeed(1f)
        // The next ones are found, and the very next fetched, while this one plays, so a swipe starts at once.
        getReady(queue.ids, id)
    }
    LaunchedEffect(queue.ids.size) {
        getReady(queue.ids, active ?: return@LaunchedEffect)
    }
    LaunchedEffect(pager.settledPage, queue.ids.size) {
        if (queue.ids.size - pager.settledPage <= LOAD_MORE_WITHIN) queue.more()
    }
    DisposableEffect(Unit) {
        onDispose { if (playback.state.value.id in queue.ids) playback.pause() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            queue.ids.isNotEmpty() -> VerticalPager(pager, Modifier.fillMaxSize(), key = { queue.ids[it] }, beyondViewportPageCount = 1) { index ->
                ShortPage(queue.ids[index], index == pager.settledPage, playback, navigator)
            }
            queue.failed -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Couldn't find short videos right now.", style = Blazix.type.body.copy(color = WHITE))
                val scope = rememberCoroutineScope()
                PrimaryButton("Try again", onClick = { scope.launch { queue.retry() } })
            }
            else -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Blazix.colors.accent, strokeWidth = 3.dp)
        }
        if (startId != null) RoundButton(BlazixIcons.Back, "Back", Modifier.padding(12.dp), 40) { navigator.back() }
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
    // The comments come from the short's own page, read the first time they are opened.
    val comments by produceState<CommentList?>(null, id, showComments) {
        if (showComments && value == null) {
            value = offScreen { services.engine.videoPage(id) }?.commentsKey?.let { CommentList(services.engine.comments, it) }
        }
    }
    if (showComments) comments?.let { list -> CommentsSheet(list, onClose = { showComments = false }) }
    LaunchedEffect(active, mine.title) {
        val title = mine.title
        if (active && title != null && !noted) {
            noted = true
            services.library.watched(SavedVideo(id, title, mine.channelName, isShort = true, picture = picture(id)))
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (active) playback.toggle() },
    ) {
        Thumbnail(picture(id), Modifier.fillMaxSize(), shape = RectangleShape)
        // The picture stays until the video starts, so swiping never shows a black screen.
        if (active && (mine.playing || mine.positionMs > 0)) playback.Picture(Modifier.fillMaxSize(), fill = true)
        if (active && mine.problem != null) {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(mine.problem, style = Blazix.type.body.copy(color = WHITE))
                PrimaryButton("Try again", onClick = playback::retry)
            }
        } else if (active && mine.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Blazix.colors.accent, strokeWidth = 3.dp)
        } else if (active && !mine.playing) {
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
                mine.channelName?.let { Text(it, style = Blazix.type.label.copy(color = WHITE), maxLines = 1) }
                mine.title?.let { Text(it, style = Blazix.type.body.copy(color = WHITE), maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val liked = library.isLiked(id)
            RoundButton(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", Modifier, 52) {
                services.library.toggleLike(SavedVideo(id, mine.title.orEmpty(), mine.channelName, isShort = true, picture = picture(id)))
            }
            RoundButton(BlazixIcons.Comment, "Comments", Modifier, 52) { showComments = true }
            val later = library.isInWatchLater(id)
            RoundButton(if (later) BlazixIcons.Check else BlazixIcons.Later, "Watch later", Modifier, 52) {
                services.library.toggleWatchLater(SavedVideo(id, mine.title.orEmpty(), mine.channelName, isShort = true, picture = picture(id)))
            }
            services.downloads?.let { downloads ->
                val (label, lit) = downloadLabel(id)
                RoundButton(if (lit) BlazixIcons.Check else BlazixIcons.Offline, label, Modifier, 52) {
                    if (!lit) {
                        val best = services.preferences.current.downloadQuality.maxHeight ?: 0
                        downloads.add(id, mine.title.orEmpty(), mine.channelName, picture(id), mine.durationMs / 1000, true, best, false)
                    }
                }
            }
        }

        if (active && mine.durationMs > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(WHITE.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth((mine.positionMs.toFloat() / mine.durationMs).coerceIn(0f, 1f)).height(3.dp).background(Blazix.colors.accent))
            }
        }
    }
}

private fun picture(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

private val WHITE = Color(0xFFF7F4EF)

/** Searches that find short videos most people enjoy, for someone who hasn't watched anything yet. */
private val DEFAULT_INTERESTS = listOf("shorts", "funny shorts", "satisfying")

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
            val fetched = if (services.meteredNetwork()) 1 else PRELOAD
            after.forEachIndexed { index, next -> if (index < fetched) services.playback.preload(next) else services.playback.prefetch(next) }
        }
    }
}

/** How many of the next short videos have their first seconds fetched ahead, on Wi-Fi. */
private const val PRELOAD = 2
