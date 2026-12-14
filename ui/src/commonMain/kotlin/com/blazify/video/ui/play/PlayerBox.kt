package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.LogoLoader
import com.blazify.video.ui.blocks.LatePictureLoader
import com.blazify.video.ui.blocks.PictureLoader
import androidx.compose.ui.input.pointer.PointerEventType
import com.blazify.video.ui.blocks.pointingHand
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.gestures.detectDragGestures
import com.blazify.video.ui.frame.LocalPictureInPicture
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.ui.input.pointer.PointerIcon
import com.blazify.video.ui.blocks.hiddenPointer
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.blazify.video.ui.blocks.rightClick
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.look.PlayerStyle
import com.blazify.video.core.look.SeekBarStyle
import com.blazify.video.core.video.Storyboard
import com.blazify.video.core.video.StoryboardFrame
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.cornerLabel
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.screens.speedText
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import com.blazify.video.core.browse.HIGHLIGHT

/** What autoplay is about to start, shown over the finished video while it counts down. */
class UpNextCard(val video: Item.Video, val secondsLeft: Int, val onPlay: () -> Unit, val onCancel: () -> Unit)

/** What the controls can do, beyond playing and seeking. Each is left out when null. */
class PlayerActions(
    val onMinimize: (() -> Unit)? = null,
    val onPrevious: (() -> Unit)? = null,
    val onFullscreen: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
    val onNext: (() -> Unit)? = null,
    val onCaptions: (() -> Unit)? = null,
    val captionsOn: Boolean = false,
    /** On a computer: the video across the whole window and back. */
    val onTheater: (() -> Unit)? = null,
    val theaterOn: Boolean = false,
    /** On a computer: the video into a small window kept over every other, when the computer can. */
    val onPopOut: (() -> Unit)? = null,
    /** On a computer: the menu a right click on the video opens. */
    val onContext: (() -> Unit)? = null,
    /** On a computer: how loud, from 0 to 1, kept with the player so keys and the slider agree. */
    val volume: Float = 1f,
    val onVolume: ((Float) -> Unit)? = null,
    /** Moves one frame on (true) or back, where the player can; shown while paused. */
    val onStepFrame: ((forward: Boolean) -> Unit)? = null,
    /** On a computer, the wheel over the picture, by how many pixels: the page under it moves. */
    val onWheel: ((Float) -> Unit)? = null,
)

/**
 * The picture with its controls, which appear on a tap and fade away again
 * while it plays: minimise, captions and settings along the top, play and next
 * in the middle, and the time, full screen and seek bar along the bottom. A
 * double tap on the right half jumps on, on the left half back, and holding the
 * picture plays at twice the speed until it is let go. Black in every theme, as
 * films are.
 */
@Composable
fun PlayerBox(
    state: PlayerState,
    playback: Playback,
    modifier: Modifier = Modifier,
    actions: PlayerActions = PlayerActions(),
    fullscreen: Boolean = false,
    segments: List<Segment> = emptyList(),
    seekSeconds: Int = 10,
    caption: String? = null,
    chapters: List<Chapter> = emptyList(),
    upNext: UpNextCard? = null,
    replays: List<Float> = emptyList(),
    mostReplayedMs: List<Long> = emptyList(),
    bare: Boolean = false,
    fill: Boolean = false,
    holdSpeed: Float = 2f,
    storyboard: Storyboard? = null,
    extras: FullscreenExtras? = null,
    locked: Boolean = false,
    onUnlock: () -> Unit = {},
    soundOnly: Boolean = false,
) {
    var controls by remember { mutableStateOf(true) }
    val clicks = rememberCoroutineScope()
    // Locked, a tap shows the way to unlock for a few seconds; nothing else answers a touch.
    var lockShown by remember { mutableStateOf(false) }
    LaunchedEffect(locked) {
        if (locked) {
            controls = false
            lockShown = true
        }
    }
    LaunchedEffect(lockShown) {
        if (lockShown) {
            delay(LOCK_SHOWN_MS)
            lockShown = false
        }
    }
    // In full screen, more videos risen from the foot on a swipe up, and the chapters down the right.
    var showMore by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen) {
        if (!fullscreen) {
            showMore = false
            showChapters = false
        }
    }
    val canShowMore = fullscreen && !extras?.more.isNullOrEmpty()
    // In full screen, two fingers spread fill the screen with the picture, cropping its edges, then zoom on
    // into it, up to [ZOOM_MOST] times, moved about with two fingers; pinched, it comes back to fill, then fits again.
    var zoomed by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var zoomSaid by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun say(words: String) {
        zoomSaid = words to ((zoomSaid?.second ?: 0) + 1)
    }
    LaunchedEffect(zoomSaid) {
        if (zoomSaid == null) return@LaunchedEffect
        delay(ZOOM_SAID_MS)
        zoomSaid = null
    }
    // The picture-in-picture window always shows the whole picture; a zoom is let go there.
    val inWindow = LocalPictureInPicture.current
    LaunchedEffect(fullscreen, inWindow) {
        if (!fullscreen || inWindow) {
            zoomed = false
            zoom = 1f
            shift = Offset.Zero
        }
    }
    // In full screen, what a vertical swipe is changing and its level now, for the marker.
    var level by remember { mutableStateOf<Pair<String, Float>?>(null) }
    val services = services
    // While a finger holds the picture it plays at twice the speed; this is the speed to go back to.
    var hurried by remember { mutableStateOf<Float?>(null) }
    // The last jump, and a count that changes on every one so the marker shows again.
    var jump by remember { mutableStateOf(0L to 0) }
    LaunchedEffect(jump) {
        if (jump.first != 0L) {
            delay(JUMP_SHOWN_MS)
            jump = 0L to jump.second
        }
    }
    // On a computer the controls come with the mouse moving over the picture and go when it rests, as on the
    // service's site; a click plays and pauses, and a double click goes full screen.
    val wide = LocalWide.current
    var moved by remember { mutableStateOf(0) }
    LaunchedEffect(controls, state.playing, moved) {
        if (controls && state.playing) {
            delay(if (wide) DESKTOP_CONTROLS_MS else CONTROLS_SHOWN_MS)
            controls = false
        }
    }
    Box(
        modifier
            .clipToBounds()
            .background(Color.Black)
            .then(if (locked) Modifier.pointerInput(Unit) { detectTapGestures { lockShown = true } } else Modifier)
            // On a computer the pointer goes with the controls, when the mouse has rested over a playing video. Always
            // here and only its icon changed: added when the mouse is at rest, it wouldn't know the mouse was over it.
            .then(if (wide && !bare && !locked) Modifier.pointerHoverIcon(if (controls) PointerIcon.Default else hiddenPointer(), overrideDescendants = !controls) else Modifier)
            .then(if (wide && !bare && !locked) Modifier.pointerInput(Unit) {
                // Only a mouse that truly moved counts: the window also says the mouse moved when what is under it has
                // changed, as each time the time shown ticks, which kept the controls up however still it was.
                var at: Offset? = null
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val now = event.changes.firstOrNull()?.position
                        when (event.type) {
                            PointerEventType.Move, PointerEventType.Enter -> if (now != at) { controls = true; moved++ }
                            PointerEventType.Exit -> if (playback.state.value.playing) controls = false
                            // Over the picture the wheel moves the page it is on, as on a web page.
                            PointerEventType.Scroll -> event.changes.firstOrNull()?.takeIf { !it.isConsumed }?.let { change ->
                                actions.onWheel?.invoke(change.scrollDelta.y * WHEEL_STEP.toPx())
                                change.consume()
                            }
                        }
                        at = if (event.type == PointerEventType.Exit) null else now
                    }
                }
            } else Modifier)
            .then(if (wide && !bare && !locked) actions.onContext?.let { Modifier.rightClick(it) } ?: Modifier else Modifier)
            .then(if (wide && !bare && !locked) Modifier.pointerInput(Unit) {
                // A click plays or pauses, a moment later, once it is clear no second is coming: a double click goes
                // full screen or back and leaves the video as it was. A second click slower than that wait, as a
                // touchpad's can be, still counts, and takes the first one back.
                var waiting: Job? = null
                var clickedAt = 0L
                var clickedHere = Offset.Zero
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    up.consume()
                    val second = up.uptimeMillis - clickedAt <= SLOW_DOUBLE_CLICK_MS && (down.position - clickedHere).getDistance() <= DOUBLE_CLICK_REACH.toPx()
                    when {
                        showMore -> showMore = false
                        showChapters -> showChapters = false
                        second -> {
                            clickedAt = 0L
                            // Still waiting, the click never happened; too late, it is taken back.
                            if (waiting?.isActive == true) waiting?.cancel() else playback.toggle()
                            actions.onFullscreen?.invoke()
                        }
                        else -> {
                            clickedAt = up.uptimeMillis
                            clickedHere = down.position
                            controls = true
                            moved++
                            waiting = clicks.launch {
                                delay(DOUBLE_CLICK_MS)
                                playback.toggle()
                            }
                        }
                    }
                }
            } else Modifier)
            .then(if (bare || locked || wide) Modifier else Modifier.pointerInput(state.durationMs, seekSeconds, state.live) {
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        hurried?.let { before ->
                            playback.setSpeed(before)
                            hurried = null
                        }
                    },
                    onLongPress = {
                        if (!state.live && hurried == null) {
                            hurried = playback.state.value.speed
                            playback.setSpeed(holdSpeed)
                            controls = false
                        }
                    },
                    onTap = {
                        when {
                            showMore -> showMore = false
                            showChapters -> showChapters = false
                            else -> controls = !controls
                        }
                    },
                    onDoubleTap = { at ->
                        // A rewindable broadcast jumps within its window, up to its live edge.
                        val now = playback.state.value
                        if (now.durationMs > 0 || now.liveWindowMs > 0) {
                            val seconds = if (at.x < size.width / 2) -seekSeconds.toLong() else seekSeconds.toLong()
                            seekWithin(playback, now.positionMs + seconds * 1000)
                            jump = seconds to jump.second + 1
                        }
                    },
                )
            })
            .then(
                if (fullscreen && !bare && !locked) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var spread = 1f
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    val change = event.calculateZoom()
                                    when {
                                        // Fitted, a spread fills the screen.
                                        !zoomed -> {
                                            spread *= change
                                            if (spread > PINCH_TO_FILL) {
                                                zoomed = true
                                                spread = 1f
                                                say("Zoomed to fill")
                                            }
                                        }
                                        // Filled and not zoomed in, a pinch fits it again.
                                        zoom <= 1f && change < 1f -> {
                                            spread *= change
                                            if (spread < 1f / PINCH_TO_FILL) {
                                                zoomed = false
                                                spread = 1f
                                                shift = Offset.Zero
                                                say("Original")
                                            }
                                        }
                                        // Filled, it zooms on into the picture, which two fingers move about.
                                        else -> {
                                            spread = 1f
                                            zoom = (zoom * change).coerceIn(1f, ZOOM_MOST)
                                            // Kept as a share of the picture's size, so it stays right whatever size it shows at.
                                            val room = (zoom - 1f) / 2f
                                            val pan = event.calculatePan()
                                            val moved = shift + Offset(pan.x / size.width, pan.y / size.height)
                                            shift = Offset(moved.x.coerceIn(-room, room), moved.y.coerceIn(-room, room))
                                            say(if (zoom <= 1.01f) "Zoomed to fill" else "${(zoom * 10).roundToInt() / 10f}×")
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }.pointerInput(Unit) {
                        // As in the service's app, a swipe down leaves full screen and a swipe up shows more videos,
                        // from anywhere but the outer edges: the left fifth sets the brightness and the right fifth the volume.
                        var kind: String? = null
                        var pulled = 0f
                        detectVerticalDragGestures(
                            onDragStart = { at ->
                                pulled = 0f
                                kind = when {
                                    at.x < size.width * EDGE && services.brightness != null -> "Brightness"
                                    at.x > size.width * (1 - EDGE) && services.volume != null -> "Volume"
                                    else -> "middle"
                                }
                            },
                            onVerticalDrag = { change, amount ->
                                pulled += amount
                                val step = -amount / size.height
                                when (kind) {
                                    "Brightness" -> services.brightness?.invoke(step)?.let { level = "Brightness" to it }
                                    "Volume" -> services.volume?.invoke(step)?.let { level = "Volume" to it }
                                }
                                change.consume()
                            },
                            onDragEnd = {
                                if (kind == "middle") {
                                    when {
                                        // Down closes more videos first, then leaves full screen.
                                        pulled > SWIPE.toPx() -> if (showMore) showMore = false else actions.onFullscreen?.invoke()
                                        pulled < -SWIPE.toPx() && canShowMore -> {
                                            showMore = true
                                            showChapters = false
                                            controls = false
                                        }
                                    }
                                }
                                kind = null
                                level = null
                            },
                            onDragCancel = {
                                kind = null
                                level = null
                            },
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        // Always the first thing here, whatever else shows, so the picture is never made again
        // when the player changes between the page, full screen and the mini player.
        playback.Picture(
            Modifier.fillMaxSize().then(
                if (fullscreen && zoomed && zoom > 1f && !bare && !inWindow) {
                    Modifier.graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = shift.x * size.width
                        translationY = shift.y * size.height
                    }
                } else {
                    Modifier
                },
            ),
            fill = fill || (fullscreen && zoomed && !inWindow),
        )
        // Sound only: the video's picture stands in for the moving one, with a word saying why.
        if (soundOnly && state.id != null) {
            AsyncImage("https://i.ytimg.com/vi/${state.id}/mqdefault.jpg", null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.5f)
            if (!bare) {
                Text(
                    "Sound only",
                    style = Blazix.type.label.copy(color = WHITE),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
        AnimatedVisibility(
            visible = locked && lockShown,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.QUICK_MS)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
        ) {
            Row(
                Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onUnlock).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(BlazixIcons.Lock, null, tint = WHITE, modifier = Modifier.size(18.dp))
                Text("Screen locked · Tap to unlock", style = Blazix.type.label.copy(color = WHITE))
            }
        }
        zoomSaid?.let { (words, _) ->
            Text(
                words,
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (bare) {
            if (state.loading && state.problem == null) {
                PictureLoader(Modifier.align(Alignment.Center), size = 24.dp)
            }
            return@Box
        }
        level?.let { (what, value) ->
            Text(
                "$what ${(value * 100).toInt()}%",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        caption?.let {
            CaptionText(it, fullscreen, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls) 56.dp else 16.dp, start = 24.dp, end = 24.dp))
        }
        if (state.problem != null) {
            Problem(state.problem, playback::retry)
        } else if (state.loading) {
            // With the controls up the play button's own circle shows the wait, so it isn't drawn twice.
            val style = Blazix.appearance.player
            val slotShown = controls && upNext == null && !showMore && !showChapters && (style != PlayerStyle.Cinema || (fullscreen && extras != null))
            if (!slotShown) PictureLoader(Modifier.align(Alignment.Center))
        }
        AnimatedVisibility(
            visible = hurried != null,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.QUICK_MS)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
        ) {
            Text(
                "${speedText(holdSpeed)}  ▸▸",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        AnimatedVisibility(
            visible = jump.first != 0L,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.ENTER_MS / 2)),
            modifier = Modifier.align(if (jump.first < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 32.dp),
        ) {
            Text(
                if (jump.first < 0) "« ${-jump.first} s" else "${jump.first} s »",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (!showMore) upNext?.let { card -> UpNext(card, compact = !fullscreen) }
        // On a computer the controls hide while the mouse rests, but a video still loading always says so.
        if (wide && !bare && state.loading && !controls && state.problem == null) {
            LatePictureLoader(Modifier.align(Alignment.Center))
        }
        AnimatedVisibility(
            visible = controls && !locked && state.problem == null && upNext == null && !showMore && !showChapters,
            enter = fadeIn(tween(BlazixMotion.QUICK_MS)),
            exit = fadeOut(tween(BlazixMotion.ENTER_MS / 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            ControlsLayer(
                state, actions, fullscreen, chapters, segments, replays, mostReplayedMs,
                onToggle = playback::toggle,
                onSeek = { ms -> seekWithin(playback, ms) },
                onLive = playback::goLive,
                storyboard = storyboard,
                extras = extras.takeIf { fullscreen },
                onMoreVideos = {
                    showMore = true
                    controls = false
                },
                onChapters = {
                    showChapters = true
                    controls = false
                },
            )
        }
        if (fullscreen && extras != null) {
            AnimatedVisibility(
                visible = showMore,
                enter = slideInVertically(tween(BlazixMotion.ENTER_MS)) { it } + fadeIn(),
                exit = slideOutVertically(tween(BlazixMotion.ENTER_MS / 2)) { it } + fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    MoreVideosPanel(extras.more, onOpen = { video ->
                        showMore = false
                        extras.onOpen(video)
                    }, onClose = { showMore = false })
                }
            }
            AnimatedVisibility(
                visible = showChapters,
                enter = slideInHorizontally(tween(BlazixMotion.ENTER_MS)) { it } + fadeIn(),
                exit = slideOutHorizontally(tween(BlazixMotion.ENTER_MS / 2)) { it } + fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    ChaptersPanel(chapters, state.positionMs, state.id?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }, onSeek = { ms ->
                        playback.seekTo(ms)
                        showChapters = false
                    }, onClose = { showChapters = false })
                }
            }
        }
    }
}

/**
 * The controls over the picture, laid out in the style the look and feel chose:
 * big round buttons in the middle, one row along the bottom as on a cinema
 * screen, or only play and the bar. The player and the look-and-feel previews
 * both draw this, so a preview is the real thing.
 */
@Composable
internal fun ControlsLayer(
    state: PlayerState,
    actions: PlayerActions,
    fullscreen: Boolean,
    chapters: List<Chapter>,
    segments: List<Segment>,
    replays: List<Float>,
    mostReplayedMs: List<Long>,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    style: PlayerStyle = Blazix.appearance.player,
    seekStyle: SeekBarStyle = Blazix.appearance.seekBar,
    storyboard: Storyboard? = null,
    extras: FullscreenExtras? = null,
    onMoreVideos: () -> Unit = {},
    onChapters: () -> Unit = {},
    onLive: () -> Unit = {},
) {
    // On a computer, the service's site's bar along the foot of the picture, in and out of full screen.
    if (LocalWide.current) {
        return DesktopControls(state, actions, fullscreen, chapters, segments, replays, onToggle, onSeek, onLive, storyboard, extras, onMoreVideos, modifier)
    }
    if (fullscreen && extras != null) {
        return FullscreenControls(state, actions, extras, chapters, segments, replays, style, seekStyle, storyboard, onToggle, onSeek, onMoreVideos, onChapters, onLive)
    }
    val playIcon = if (state.playing) BlazixIcons.Pause else BlazixIcons.Play
    val playLabel = if (state.playing) "Pause" else "Play"
    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = if (style == PlayerStyle.Minimal) 0.26f else 0.38f))) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            actions.onMinimize?.let { Glyph(BlazixIcons.Down, "Minimise", it) }
            Spacer(Modifier.weight(1f))
            CastButton(WHITE)
            if (style != PlayerStyle.Minimal) {
                actions.onCaptions?.let { Glyph(BlazixIcons.Captions, if (actions.captionsOn) "Captions off" else "Captions on", it, on = actions.captionsOn) }
            }
            actions.onSettings?.let { Glyph(BlazixIcons.Settings, "Settings", it) }
        }
        when (style) {
            PlayerStyle.Classic -> Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                actions.onPrevious?.let { RoundButton(BlazixIcons.Previous, "Previous", Modifier, 44, it) }
                PlayOrWait(state.loading, playIcon, playLabel, Modifier, 64, onToggle)
                actions.onNext?.let { RoundButton(BlazixIcons.Next, "Next video", Modifier, 44, it) }
            }
            PlayerStyle.Minimal -> PlayOrWait(state.loading, playIcon, playLabel, Modifier.align(Alignment.Center), 56, onToggle)
            PlayerStyle.Cinema -> Unit
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            if (style == PlayerStyle.Cinema) {
                // The bar first, then one row of controls under it, as on a big screen.
                if (state.live && state.liveWindowMs == 0L) Spacer(Modifier.height(8.dp)) else SeekBar(state.forBar(), onSeek, segments = segments, chapters = chapters, replays = replays, style = seekStyle, storyboard = storyboard)
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.loading) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            LogoLoader(size = 20.dp)
                        }
                    } else {
                        Glyph(playIcon, playLabel, onToggle)
                    }
                    actions.onPrevious?.let { Glyph(BlazixIcons.Previous, "Previous", it) }
                    actions.onNext?.let { Glyph(BlazixIcons.Next, "Next video", it) }
                    TimeText(state, chapters, Modifier.weight(1f).padding(start = 6.dp), onLive)
                    actions.onFullscreen?.let {
                        Glyph(if (fullscreen) BlazixIcons.ExitFullscreen else BlazixIcons.Fullscreen, if (fullscreen) "Leave full screen" else "Full screen", it)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeText(state, chapters, Modifier.weight(1f), onLive)
                    // The best part of the video, as viewers marked it, a tap away while it is still to come.
                    val highlight = segments.firstOrNull { it.category == HIGHLIGHT }?.startMs?.takeIf { it > state.positionMs + PEAK_AHEAD_MS }
                    if (highlight != null && !state.live) {
                        Text(
                            "Highlight ▸",
                            style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp),
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(BlazixShapes.pill)
                                .background(WHITE.copy(alpha = 0.16f))
                                .clickable { onSeek(highlight) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    // The next moment viewers replay most, a tap away.
                    val peak = mostReplayedMs.firstOrNull { it > state.positionMs + PEAK_AHEAD_MS }
                    if (peak != null && !state.live && style == PlayerStyle.Classic) {
                        Text(
                            "Most replayed ▸",
                            style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp),
                            modifier = Modifier
                                .clip(BlazixShapes.pill)
                                .background(WHITE.copy(alpha = 0.16f))
                                .clickable { onSeek(peak - PEAK_LEAD_MS) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    // Paused, the picture can be moved one frame at a time, to find the exact moment.
                    actions.onStepFrame?.takeIf { !state.playing && !state.live && !state.loading }?.let { step -> FrameStep(step) }
                    actions.onFullscreen?.let {
                        Glyph(if (fullscreen) BlazixIcons.ExitFullscreen else BlazixIcons.Fullscreen, if (fullscreen) "Leave full screen" else "Full screen", it)
                    }
                }
                if (state.live && state.liveWindowMs == 0L) Spacer(Modifier.height(12.dp)) else SeekBar(state.forBar(), onSeek, segments = segments, chapters = chapters, replays = replays, style = seekStyle, storyboard = storyboard)
            }
        }
    }
}

/**
 * Where the video is in time, and the chapter it is in. For a broadcast, LIVE; rewound, how far
 * behind the live edge it plays, with LIVE turned grey, a tap taking it back to the live edge.
 */
@Composable
internal fun TimeText(state: PlayerState, chapters: List<Chapter>, modifier: Modifier = Modifier, onLive: () -> Unit = {}) {
    if (state.live) {
        LiveTime(state, onLive, modifier)
    } else {
        val now = durationText(state.positionMs / 1000)
        val chapter = chapters.lastOrNull { it.startMs <= state.positionMs }?.title
        Text(
            (if (state.durationMs > 0) "$now / ${durationText(state.durationMs / 1000)}" else now) + (chapter?.let { "  ·  $it" } ?: ""),
            style = Blazix.type.label.copy(color = WHITE),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

/**
 * Where the video is, in the style the look and feel chose: a slim line, the
 * standard bar with gaps between chapters, a wave while it plays, a thick
 * rounded bar, or a bar with its dot always showing. Each thickens under the
 * finger and shows how much has loaded and the parts viewers marked to skip.
 * Tap anywhere on it to jump there, or drag.
 */
@Composable
fun SeekBar(
    state: PlayerState,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    segments: List<Segment> = emptyList(),
    chapters: List<Chapter> = emptyList(),
    replays: List<Float> = emptyList(),
    style: SeekBarStyle = Blazix.appearance.seekBar,
    onPage: Boolean = false,
    storyboard: Storyboard? = null,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    // Slid up while dragging, the bar turns into a strip of the video's pictures, moved one picture at a
    // time for a precise place, as in the service's app; let go, the video goes there.
    var precise by remember { mutableStateOf(false) }
    var lift by remember { mutableFloatStateOf(0f) }
    var preciseMs by remember { mutableLongStateOf(0L) }
    // Where a mouse rests over the bar, as a share of it: the bar thickens, lightens up to there and shows that
    // moment's picture, as on the service's site. Fingers never set it.
    var hovering by remember { mutableStateOf<Float?>(null) }
    // Over a picture the track is white; on a page, such as the music player's, it takes the text colour.
    val ink = if (onPage) Blazix.colors.text else WHITE
    val duration = state.durationMs.coerceAtLeast(1)
    // Read fresh as the finger moves, so a length that keeps changing, as a broadcast's window does, never cuts a touch short.
    val length by rememberUpdatedState(duration)
    val seek by rememberUpdatedState(onSeek)
    val shown = (dragging ?: (state.positionMs.toFloat() / duration)).coerceIn(0f, 1f)
    val loaded = (state.bufferedMs.toFloat() / duration).coerceIn(0f, 1f)
    val accent = Blazix.colors.accent
    val active = dragging != null || hovering != null
    val look = SeekLook.of(style)
    // The wave rolls on while the video plays and lies flat while it is paused.
    val swells = style == SeekBarStyle.Wave && state.playing && !active
    val swellState = animateFloatAsState(if (swells) 1f else 0f, tween(400))
    val swell by swellState
    // Whether any wave shows, as it flattens too; read as a yes or no, so its flattening composes nothing.
    val waving by remember { derivedStateOf { swellState.value > 0f } }
    // Read only while drawing the wave, so its rolling redraws the bar without composing it again each frame.
    // It rolls only while a wave shows: once a paused video's bar lies flat, nothing runs for it at all.
    val roll = if (style == SeekBarStyle.Wave && (swells || waving)) {
        val wave = rememberInfiniteTransition(label = "wave")
        wave.animateFloat(0f, 1f, infiniteRepeatable(tween(WAVE_MS, easing = LinearEasing)), label = "roll")
    } else {
        null
    }
    BoxWithConstraints(modifier.fillMaxWidth().height(28.dp)) {
    val inset = if (onPage) 0.dp else 14.dp
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = inset)
            .pointingHand()
            .pointerInput(Unit) {
                detectTapGestures { at -> seek((at.x / size.width * length).toLong().coerceIn(0, length)) }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.type != PointerType.Mouse) continue
                        hovering = when (event.type) {
                            PointerEventType.Exit -> null
                            PointerEventType.Enter, PointerEventType.Move -> (change.position.x / size.width).coerceIn(0f, 1f)
                            else -> hovering
                        }
                    }
                }
            }
            .pointerInput(storyboard) {
                detectDragGestures(
                    onDragStart = { at ->
                        dragging = (at.x / size.width).coerceIn(0f, 1f)
                        lift = 0f
                        precise = false
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        lift += amount.y
                        val board = storyboard
                        if (!precise && board != null && lift < -PRECISE_LIFT.toPx()) {
                            precise = true
                            preciseMs = ((dragging ?: 0f) * length).toLong()
                        }
                        if (precise && board != null) {
                            // Sliding the strip left brings later pictures to the middle line, one picture per its width.
                            val step = board.stepMs(length)
                            preciseMs = (preciseMs - amount.x / STRIP_FRAME_WIDTH.toPx() * step).toLong().coerceIn(0, length)
                            dragging = preciseMs.toFloat() / length
                        } else {
                            dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = {
                        dragging?.let { seek((it * length).toLong()) }
                        dragging = null
                        precise = false
                    },
                    onDragCancel = {
                        dragging = null
                        precise = false
                    },
                )
            }
            .drawBehind {
                val thickness = (if (active) look.held else look.rest).toPx()
                val top = (size.height - thickness) / 2
                val corner = CornerRadius(thickness / 2)
                // How much each part is watched again, as a soft hill over the bar: faint at
                // rest, clearer while dragging, so the best parts are easy to land on.
                if (replays.size > 1 && (look.hill || active)) {
                    val rise = REPLAY_RISE.toPx()
                    val base = top - 2.dp.toPx()
                    val hill = Path().apply {
                        moveTo(0f, base)
                        replays.forEachIndexed { index, intensity ->
                            lineTo(size.width * (index + 0.5f) / replays.size, base - intensity * rise)
                        }
                        lineTo(size.width, base)
                        close()
                    }
                    drawPath(hill, ink.copy(alpha = if (active) 0.32f else 0.12f))
                }
                drawRoundRect(ink.copy(alpha = if (onPage) 0.14f else 0.25f), Offset(0f, top), Size(size.width, thickness), corner)
                drawRoundRect(ink.copy(alpha = if (onPage) 0.24f else 0.45f), Offset(0f, top), Size(size.width * loaded, thickness), corner)
                hovering?.takeIf { dragging == null }?.let { at ->
                    drawRoundRect(ink.copy(alpha = if (onPage) 0.3f else 0.5f), Offset(0f, top), Size(size.width * at, thickness), corner)
                }
                segments.forEach { part ->
                    val start = size.width * (part.startMs.toFloat() / duration).coerceIn(0f, 1f)
                    val end = size.width * (part.endMs.toFloat() / duration).coerceIn(0f, 1f)
                    if (part.category == MOMENT_PART) {
                        // A marked moment: a small dot standing over the bar.
                        drawCircle(ink, 2.5.dp.toPx(), Offset(start, top - 5.dp.toPx()))
                    } else if (part.category == LOOP_PART) {
                        // A part looped for practice: a band over the bar, from its start to its end, or a mark at its start.
                        drawRect(accent.copy(alpha = 0.45f), Offset(start, top - thickness), Size((end - start).coerceAtLeast(3f), thickness * 3))
                    } else {
                        drawRect(SEGMENT, Offset(start, top), Size((end - start).coerceAtLeast(2f), thickness))
                    }
                }
                val played = size.width * shown
                if (style == SeekBarStyle.Wave && swell > 0f) {
                    // The played part as a wave, its height following how much it swells.
                    val middle = size.height / 2
                    val height = WAVE_HEIGHT.toPx() * swell
                    val length = WAVE_LENGTH.toPx()
                    val rolled = roll?.value ?: 0f
                    val wave = Path().apply {
                        moveTo(0f, middle)
                        var x = 0f
                        while (x < played) {
                            lineTo(x, middle + height * kotlin.math.sin((x / length + rolled) * 2 * kotlin.math.PI).toFloat())
                            x += 2f
                        }
                        lineTo(played, middle + height * kotlin.math.sin((played / length + rolled) * 2 * kotlin.math.PI).toFloat())
                    }
                    drawPath(wave, accent, style = Stroke(width = thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else {
                    drawRoundRect(accent, Offset(0f, top), Size(played, thickness), corner)
                }
                // A small gap where one chapter ends and the next begins.
                if (look.gaps) {
                    chapters.drop(1).forEach { chapter ->
                        val at = size.width * (chapter.startMs.toFloat() / duration).coerceIn(0f, 1f)
                        drawRect(Color.Black, Offset(at - 1.dp.toPx(), top), Size(2.dp.toPx(), thickness))
                    }
                }
                // A practice loop's ends stand over the bar as two upright marks, in the ink colour.
                segments.firstOrNull { it.category == LOOP_PART }?.let { part ->
                    val mark = Size(3.dp.toPx(), thickness + 10.dp.toPx())
                    listOfNotNull(part.startMs, part.endMs.takeIf { it > part.startMs }).forEach { at ->
                        val x = size.width * (at.toFloat() / duration).coerceIn(0f, 1f)
                        drawRoundRect(ink, Offset(x - mark.width / 2, top + thickness / 2 - mark.height / 2), mark, CornerRadius(mark.width / 2))
                    }
                }
                val dot = (if (active) look.dotHeld else look.dotRest).toPx()
                if (dot > 0f) drawCircle(accent, dot, Offset(played, size.height / 2))
            },
    )
    if (precise && storyboard != null && state.durationMs > 0) {
        FrameStrip(
            storyboard,
            duration,
            preciseMs,
            Modifier.align(Alignment.BottomStart).wrapContentSize(Alignment.BottomStart, unbounded = true).offset(y = -STRIP_LIFT).width(maxWidth),
        )
    }
    // While dragging, the picture of where the finger is rides above it, with its time; so it does under a resting mouse.
    val held = dragging ?: hovering
    if (held != null && !precise && storyboard != null && state.durationMs > 0) {
        val at = (held * duration).toLong()
        val track = maxWidth - inset * 2
        val left = (inset + track * held - PREVIEW_WIDTH / 2).coerceIn(0.dp, (maxWidth - PREVIEW_WIDTH).coerceAtLeast(0.dp))
        StoryboardPreview(
            storyboard.frameAt(at, duration),
            durationText(at / 1000),
            // Its own size, not the bar's, standing on the bar's foot and lifted clear of the finger.
            Modifier.align(Alignment.BottomStart).wrapContentSize(Alignment.BottomStart, unbounded = true).offset(x = left, y = -PREVIEW_LIFT),
        )
    }
    }
}

/**
 * The video's pictures side by side, the one at [atMs] under a line in the middle with its time over
 * it, as the service's app shows them for a precise place.
 */
@Composable
private fun FrameStrip(storyboard: Storyboard, durationMs: Long, atMs: Long, modifier: Modifier) {
    val step = storyboard.stepMs(durationMs)
    BoxWithConstraints(modifier.height(STRIP_FRAME_HEIGHT + 34.dp)) {
        val middle = maxWidth / 2
        val at = atMs.toFloat() / step
        val first = (at - (middle / STRIP_FRAME_WIDTH) - 1).toInt().coerceAtLeast(0)
        val last = (at + (middle / STRIP_FRAME_WIDTH) + 1).toInt().coerceAtMost(storyboard.count - 1)
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(STRIP_FRAME_HEIGHT).background(Color.Black.copy(alpha = 0.55f)))
        for (index in first..last) {
            val frame = storyboard.frameAt(index * step, durationMs)
            val scale = STRIP_FRAME_WIDTH.value / frame.width
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = middle + STRIP_FRAME_WIDTH * (index - at))
                    .requiredSize(STRIP_FRAME_WIDTH, STRIP_FRAME_HEIGHT)
                    .clipToBounds(),
            ) {
                AsyncImage(
                    frame.url,
                    null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(x = (-frame.x * scale).dp, y = (-frame.y * scale).dp)
                        .requiredSize((frame.sheetWidth * scale).dp, (frame.sheetHeight * scale).dp),
                )
            }
        }
        // The line where the video will go, and its time.
        Box(Modifier.align(Alignment.BottomCenter).width(2.dp).height(STRIP_FRAME_HEIGHT + 6.dp).background(WHITE))
        Text(
            durationText(atMs / 1000),
            style = Blazix.type.label.copy(color = WHITE),
            modifier = Modifier.align(Alignment.TopCenter).clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** One picture of the video's storyboard, cut from its sheet, with the time it shows. */
@Composable
private fun StoryboardPreview(frame: StoryboardFrame, time: String, modifier: Modifier) {
    val scale = PREVIEW_WIDTH.value / frame.width
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.width(PREVIEW_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.requiredSize(PREVIEW_WIDTH, PREVIEW_HEIGHT).clip(shape).background(Color.Black).border(2.dp, WHITE, shape)) {
            AsyncImage(
                frame.url,
                null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .offset(x = (-frame.x * scale).dp, y = (-frame.y * scale).dp)
                    .requiredSize((frame.sheetWidth * scale).dp, (frame.sheetHeight * scale).dp),
            )
        }
        Text(
            time,
            style = Blazix.type.label.copy(color = WHITE),
            modifier = Modifier.padding(top = 4.dp).clip(BlazixShapes.pill).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** How far up the finger slides while dragging to turn the bar into the strip of pictures, and the strip's size. */
private val PRECISE_LIFT = 40.dp
private val STRIP_FRAME_WIDTH = 96.dp
private val STRIP_FRAME_HEIGHT = 54.dp
private val STRIP_LIFT = 26.dp

private val PREVIEW_WIDTH = 160.dp
private val PREVIEW_HEIGHT = 90.dp
private val PREVIEW_LIFT = 30.dp

/** How each seek bar style is drawn: its thickness at rest and held, its dot, its chapter gaps and its replay hill. */
private class SeekLook(val rest: Dp, val held: Dp, val dotRest: Dp, val dotHeld: Dp, val gaps: Boolean, val hill: Boolean) {
    companion object {
        fun of(style: SeekBarStyle) = when (style) {
            SeekBarStyle.Slim -> SeekLook(3.dp, 5.dp, 0.dp, 7.dp, gaps = true, hill = false)
            SeekBarStyle.Chapters -> SeekLook(4.dp, 6.dp, 6.dp, 9.dp, gaps = true, hill = true)
            SeekBarStyle.Wave -> SeekLook(4.dp, 6.dp, 6.dp, 9.dp, gaps = false, hill = false)
            SeekBarStyle.Bold -> SeekLook(8.dp, 12.dp, 0.dp, 0.dp, gaps = false, hill = false)
            SeekBarStyle.Dot -> SeekLook(4.dp, 6.dp, 8.dp, 10.dp, gaps = true, hill = true)
        }
    }
}

private const val WAVE_MS = 1400
private val WAVE_HEIGHT = 3.dp
private val WAVE_LENGTH = 22.dp

/** A round control on the picture. */
@Composable
fun RoundButton(icon: ImageVector, label: String, modifier: Modifier, size: Int, onClick: () -> Unit) {
    Box(
        modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = WHITE, modifier = Modifier.size((size * 0.45f).dp))
    }
}

/**
 * The round play button, or while the video loads, the same circle with the spinner turning inside it,
 * so the buttons beside it stay where they are and nothing is drawn over them.
 */
@Composable
fun PlayOrWait(loading: Boolean, icon: ImageVector, label: String, modifier: Modifier, size: Int, onClick: () -> Unit) {
    if (!loading) return RoundButton(icon, label, modifier, size, onClick)
    Box(modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        LogoLoader(size = (size * 0.5f).dp, color = Color.White)
    }
}

/** A small bare icon on the picture, for the controls along the edges. */
@Composable
private fun Glyph(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Blazix.colors.accent else WHITE, modifier = Modifier.size(22.dp))
    }
}

/**
 * One frame back and one frame on, as a small pill reading "‹ frame ›", so it is never taken
 * for the buttons to the video before or after.
 */
@Composable
internal fun FrameStep(step: (forward: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(end = 4.dp).clip(BlazixShapes.pill).background(WHITE.copy(alpha = 0.16f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { step(false) }, contentAlignment = Alignment.Center) {
            Icon(BlazixIcons.Back, "One frame back", tint = WHITE, modifier = Modifier.size(18.dp))
        }
        Text("frame", style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp))
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { step(true) }, contentAlignment = Alignment.Center) {
            Icon(BlazixIcons.Forward, "One frame on", tint = WHITE, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun BoxScope.Problem(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, style = Blazix.type.body.copy(color = WHITE), textAlign = TextAlign.Center)
        PrimaryButton("Try again", onClick = onRetry)
    }
}

internal val WHITE = Color(0xFFF7F4EF)

/** The parts viewers marked to skip, in a calm yellow that reads on any picture. */
/** The colour of the parts viewers marked, on the seek bar, and of the labels they give whole videos under the title. */
internal val SEGMENT = Color(0xFFE8C547)
private const val JUMP_SHOWN_MS = 650L

/** How far two fingers must spread, or close, to fill the screen or fit the picture again. */
private const val PINCH_TO_FILL = 1.15f

/** The categories a practice loop and a marked moment go by among the parts drawn on the seek bar. */
internal const val LOOP_PART = "practice-loop"
internal const val MOMENT_PART = "moment"
private const val CONTROLS_SHOWN_MS = 3000L

/** On a computer, how long the controls stay once the mouse rests. */
private const val DESKTOP_CONTROLS_MS = 3000L

/** How far behind the live edge a rewound broadcast plays, then LIVE, which a tap takes back to the edge. */
@Composable
internal fun LiveTime(state: PlayerState, onLive: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.behindLive) Text("-${durationText(state.behindLiveMs / 1000)}", style = Blazix.type.label.copy(color = WHITE), maxLines = 1)
        LivePill(behind = state.behindLive, onClick = onLive.takeIf { state.liveWindowMs > 0 })
    }
}

/** What the seek bar shows: the video, or a rewindable broadcast's window, with the live edge at its end. */
internal fun PlayerState.forBar(): PlayerState = if (live) copy(durationMs = liveWindowMs) else this

/**
 * Plays from [positionMs]: in a video, anywhere in it; in a rewindable broadcast, anywhere in its
 * window, a place at or past its live edge going back to the edge itself.
 */
internal fun seekWithin(playback: Playback, positionMs: Long) {
    val now = playback.state.value
    when {
        !now.live -> playback.seekTo(if (now.durationMs > 0) positionMs.coerceIn(0, now.durationMs) else positionMs.coerceAtLeast(0))
        now.liveWindowMs <= 0 -> Unit
        positionMs >= now.positionMs + now.behindLiveMs - LIVE_EDGE_SNAP_MS -> playback.goLive()
        else -> playback.seekTo(positionMs.coerceAtLeast(0))
    }
}

/** A place this close to a broadcast's live edge is taken as the edge. */
private const val LIVE_EDGE_SNAP_MS = 3_000L

/** Marks a broadcast that is live now, where the time would be: red at the live edge, grey behind it. */
@Composable
internal fun LivePill(modifier: Modifier = Modifier, behind: Boolean = false, onClick: (() -> Unit)? = null) {
    Box(modifier) {
        Row(
            Modifier
                .clip(BlazixShapes.pill)
                .background(if (behind) LIVE_GREY else LIVE_RED)
                .then(if (onClick != null) Modifier.clickable(onClickLabel = "Go to the live edge", onClick = onClick) else Modifier)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(WHITE))
            Text("LIVE", style = Blazix.type.label.copy(color = WHITE, fontSize = 12.sp, fontWeight = FontWeight.Bold))
        }
    }
}

internal val LIVE_RED = Color(0xFFE53935)
private val LIVE_GREY = Color(0xFF6B6B6B)

/** The next video over the finished one: what it is, how soon it starts, and the choice to start or stay. */
@Composable
private fun BoxScope.UpNext(card: UpNextCard, compact: Boolean) {
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.72f)))
    Column(
        Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
    ) {
        Text("Up next in ${card.secondsLeft}", style = Blazix.type.label.copy(color = WHITE.copy(alpha = 0.8f)))
        // The next video's picture with its title and channel, as the service's app shows it.
        if (compact) {
            Row(Modifier.widthIn(max = 420.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Thumbnail(card.video.picture, Modifier.width(128.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = card.video.cornerLabel())
                UpNextWords(card.video, Modifier.weight(1f, fill = false), TextAlign.Start)
            }
        } else {
            Thumbnail(card.video.picture, Modifier.width(260.dp).aspectRatio(16f / 9f), corner = card.video.cornerLabel())
            UpNextWords(card.video, Modifier.widthIn(max = 420.dp), TextAlign.Center)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Cancel",
                style = Blazix.type.label.copy(color = WHITE),
                modifier = Modifier.clip(BlazixShapes.pill).background(WHITE.copy(alpha = 0.16f)).clickable(onClick = card.onCancel).padding(horizontal = 18.dp, vertical = 10.dp),
            )
            Text(
                "Play now",
                style = Blazix.type.label.copy(color = Blazix.colors.onAccent),
                modifier = Modifier.clip(BlazixShapes.pill).background(Blazix.colors.accent).clickable(onClick = card.onPlay).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

/** The next video's title, kept small, and its channel under it. */
@Composable
private fun UpNextWords(video: Item.Video, modifier: Modifier, align: TextAlign) {
    Column(modifier, horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(video.title, style = Blazix.type.label.copy(color = WHITE), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align)
        video.channelName?.let { Text(it, style = Blazix.type.caption.copy(color = WHITE.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align) }
    }
}

/** How high the replay hill over the seek bar rises where a part is replayed most. */
private val REPLAY_RISE = 22.dp

/** A most-replayed moment is offered only when it is at least this far ahead. */
private const val PEAK_AHEAD_MS = 5_000L

/** Jumping to one starts a little before it, so it isn't missed. */
private const val PEAK_LEAD_MS = 2_000L

/** How much of each side of the full-screen picture sets the brightness or the volume, rather than leaving. */
private const val EDGE = 0.2f

/** How far into the filled picture two fingers can zoom, and how long the zoom shows in words. */
private const val ZOOM_MOST = 4f
private const val ZOOM_SAID_MS = 900L

/** How far a finger must travel up or down the middle of the full-screen picture to count as a swipe. */
private val SWIPE = 64.dp

/** How long the way to unlock stays after a tap on a locked screen. */
private const val LOCK_SHOWN_MS = 3_000L

/** On a computer, how long a click waits for a second one, how much later one still counts, and how near it must be. */
private const val DOUBLE_CLICK_MS = 320L
private const val SLOW_DOUBLE_CLICK_MS = 600L
private val DOUBLE_CLICK_REACH = 24.dp

/** How far the page moves for a step of the wheel over the picture. */
private val WHEEL_STEP = 64.dp
