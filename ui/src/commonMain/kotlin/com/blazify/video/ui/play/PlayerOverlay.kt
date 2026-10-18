package com.blazify.video.ui.play

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.blazify.video.core.browse.CaptionLine
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.frame.LocalEntry
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.screens.WatchPage
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The height of the mini player, and the room it takes above the tabs with its margins. */
val MiniHeight = 64.dp
val MiniRoom = MiniHeight + 12.dp

/**
 * The player over the whole app. Open, it fills the screen with the video and
 * its page; dragged down by the video, it follows the finger into the mini
 * player over the tabs; the mini player dragged up or tapped opens it again.
 * Swiping up on the open video goes full screen, swiping down comes back.
 * [bottomInset] is how tall the tabs are, so the mini player sits above them.
 */
@Composable
fun PlayerOverlay(navigator: Navigator, bottomInset: Dp, modifier: Modifier = Modifier) {
    val sheet = navigator.player
    val video = sheet.video ?: return
    val entry = sheet.entry ?: return
    val services = services
    val playback = services.playback
    val state by playback.state.collectAsState()
    val prefs = rememberPreferences()
    val scope = rememberCoroutineScope()
    val id = video.id.value
    var settings by remember { mutableStateOf(false) }
    var skipped by remember { mutableStateOf<String?>(null) }

    // A new video starts where the person stopped last time, unless they asked not to.
    LaunchedEffect(id) {
        val before = services.library.current.history.firstOrNull { it.id == id }
        if (!prefs.pauseHistory) services.library.watched(SavedVideo.from(video))
        sheet.captions = prefs.captions
        playback.setLooping(false)
        playback.load(id, if (prefs.resume) before?.takeIf { it.isUnfinished }?.positionSeconds ?: 0 else 0, loop = false)
        playback.setMuted(false)
        playback.setSpeed(prefs.speed)
    }
    LaunchedEffect(sheet.expanded) {
        sheet.collapse.animateTo(if (sheet.expanded) 0f else 1f, spring(dampingRatio = 0.86f, stiffness = 420f))
    }
    LaunchedEffect(sheet.fullscreen) { services.fullscreen(sheet.fullscreen) }
    DisposableEffect(Unit) { onDispose { services.fullscreen(false) } }

    // When it ends: the sleep timer may say stop; otherwise autoplay moves on.
    LaunchedEffect(state.ended, state.id) {
        if (!state.ended || state.id != id || sheet.looping) return@LaunchedEffect
        if (sheet.sleep.atEnd) {
            sheet.slept()
        } else if (prefs.autoplay) {
            sheet.upNext.firstOrNull()?.let { next -> sheet.open(next).also { if (!sheet.expanded) sheet.minimize() } }
        }
    }
    LaunchedEffect(sheet.sleepStarts) {
        val minutes = sheet.sleep.minutes ?: return@LaunchedEffect
        delay(minutes * 60_000L)
        playback.pause()
        sheet.slept()
    }

    // The parts viewers marked as sponsors, skipped once each as they come up.
    val segments by produceState(emptyList<Segment>(), id, prefs.skipSponsors) {
        value = if (prefs.skipSponsors) services.engine.community.segments(id, prefs.sponsorCategories) else emptyList()
    }
    LaunchedEffect(segments) {
        if (segments.isEmpty()) return@LaunchedEffect
        val done = mutableSetOf<Segment>()
        playback.state.collect { now ->
            if (now.id != id) return@collect
            val part = segments.firstOrNull { it !in done && now.positionMs in it.startMs until it.endMs - 500 } ?: return@collect
            done += part
            playback.seekTo(part.endMs)
            skipped = part.category
            delay(2500)
            skipped = null
        }
    }

    // Captions, read once per video while they are on.
    val lines by produceState<List<CaptionLine>?>(null, id, sheet.captions) {
        value = if (sheet.captions) services.engine.captions.linesFor(id, "en") else null
    }
    val caption = lines?.lastOrNull { it.startMs <= state.positionMs && state.positionMs < it.startMs + it.durationMs }?.text

    val mine = state.takeIf { it.id == id } ?: state.copy(loading = true, positionMs = 0, durationMs = 0)
    val actions = PlayerActions(
        onMinimize = { sheet.minimize() },
        onFullscreen = { sheet.fullscreen = !sheet.fullscreen },
        onSettings = { settings = true },
        onNext = sheet.upNext.firstOrNull()?.let { next -> { sheet.open(next) } },
        onCaptions = { sheet.captions = !sheet.captions },
        captionsOn = sheet.captions,
    )

    CompositionLocalProvider(LocalEntry provides entry) {
        if (sheet.fullscreen) {
            Fullscreen(sheet) {
                PlayerBox(mine, playback, Modifier.fillMaxSize(), actions, fullscreen = true, segments = segments, seekSeconds = prefs.seekSeconds, caption = caption, chapters = sheet.chapters)
            }
        } else {
            Sheet(navigator, bottomInset, mine, modifier) { videoModifier ->
                PlayerBox(mine, playback, videoModifier, actions, segments = segments, seekSeconds = prefs.seekSeconds, caption = caption, chapters = sheet.chapters)
            }
        }
        skipped?.let { category ->
            Box(Modifier.fillMaxSize().padding(bottom = bottomInset + MiniRoom + 8.dp), contentAlignment = Alignment.BottomCenter) {
                Text(
                    "Skipped ${if (category == "sponsor") "a sponsor" else category.replace('_', ' ')}",
                    style = Blazix.type.label.copy(color = Blazix.colors.text),
                    modifier = Modifier.clip(BlazixShapes.pill).background(Blazix.colors.raised).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        if (settings) {
            PlayerSettingsSheet(state, playback, sheet, prefs.autoplay, { on -> services.preferences.update { it.copy(autoplay = on) } }, onClose = { settings = false })
        }
    }
}

/** The open page and the mini player, as one card that changes between them as it is pulled. */
@Composable
private fun Sheet(navigator: Navigator, bottomInset: Dp, state: PlayerState, modifier: Modifier, player: @Composable (Modifier) -> Unit) {
    val sheet = navigator.player
    val video = sheet.video ?: return
    val services = services
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val fullWidth = maxWidth
        val miniTop = maxHeight - bottomInset - MiniHeight - 6.dp
        val range = with(density) { miniTop.toPx() }.coerceAtLeast(1f)
        val p = sheet.collapse.value
        var pulled by remember { mutableStateOf(0f) }
        val drag = rememberDraggableState { delta ->
            pulled += delta
            scope.launch { sheet.collapse.snapTo((sheet.collapse.value + delta / range).coerceIn(0f, 1f)) }
        }
        val draggable = Modifier.draggable(
            drag,
            Orientation.Vertical,
            onDragStarted = { pulled = 0f },
            onDragStopped = { velocity ->
                val wasOpen = sheet.expanded
                when {
                    // A swipe up on the open video asks for full screen.
                    wasOpen && sheet.collapse.value < 0.02f && pulled < -with(density) { 48.dp.toPx() } -> sheet.fullscreen = true
                    velocity > 1200f || (abs(velocity) <= 1200f && sheet.collapse.value > 0.5f) -> sheet.minimize()
                    else -> sheet.expand()
                }
                // The state may not have changed, so settle the card where it belongs either way.
                sheet.collapse.animateTo(if (sheet.expanded) 0f else 1f, spring(dampingRatio = 0.86f, stiffness = 420f))
            },
        )

        if (p < 0.999f) {
            // Behind the open page, the app fades out of view.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - p }.background(Blazix.colors.ground))
        }
        val margin = lerp(0.dp, 8.dp, p)
        val top = lerp(0.dp, miniTop, p)
        val videoHeight = lerp(statusTop + fullWidth * 9f / 16f, MiniHeight, p)
        Column(
            Modifier
                .offset(y = top)
                .padding(horizontal = margin)
                .fillMaxWidth()
                .height(if (p > 0.999f) MiniHeight else maxHeight - top)
                .clip(if (p > 0.01f) BlazixShapes.card else RectangleShape)
                .background(if (p > 0.5f) Blazix.colors.raised else Blazix.colors.ground),
        ) {
            Box(Modifier.fillMaxWidth().height(videoHeight).then(draggable)) {
                // The video keeps its shape, shrinking into the mini player's corner.
                val videoWidth = lerp(fullWidth, MiniHeight * 16f / 9f, p)
                Box(
                    Modifier
                        .padding(top = lerp(statusTop, 0.dp, p))
                        .width(videoWidth)
                        .fillMaxHeight()
                        .background(Color.Black),
                ) {
                    if (p < 0.5f) {
                        player(Modifier.fillMaxSize())
                    } else {
                        services.playback.Picture(Modifier.fillMaxSize(), fill = true)
                    }
                }
                if (p > 0.5f) {
                    MiniControls(
                        state,
                        video.title,
                        video.channelName,
                        Modifier
                            .padding(start = MiniHeight * 16f / 9f)
                            .fillMaxSize()
                            .graphicsLayer { alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f) }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { sheet.expand() },
                        onClose = {
                            services.playback.stop()
                            sheet.close()
                        },
                    )
                }
            }
            if (p < 0.999f) {
                val pageEntry = sheet.entry
                Box(Modifier.weight(1f).graphicsLayer { alpha = (1f - p * 2f).coerceIn(0f, 1f) }) {
                    if (pageEntry != null) WatchPage(video, sheet, navigator, Modifier.fillMaxSize())
                }
            }
            if (p > 0.5f && state.durationMs > 0) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(Blazix.colors.line)) {
                    Box(Modifier.fillMaxWidth((state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
                }
            }
        }
    }
}

/** The title, play and close beside the picture in the mini player. */
@Composable
private fun MiniControls(state: PlayerState, title: String, channel: String?, modifier: Modifier, onClose: () -> Unit) {
    val playback = services.playback
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(state.title ?: title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            (state.channelName ?: channel)?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        IconButton(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", playback::toggle)
        IconButton(BlazixIcons.Close, "Close", onClose, tint = Blazix.colors.muted)
    }
}

/** The video alone on the whole screen; a swipe down comes back. */
@Composable
private fun Fullscreen(sheet: PlayerSheet, player: @Composable () -> Unit) {
    val density = LocalDensity.current
    var pulled by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .draggable(
                rememberDraggableState { pulled += it },
                Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = { if (pulled > with(density) { 64.dp.toPx() }) sheet.fullscreen = false },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)) { player() }
    }
}
