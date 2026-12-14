package com.blazify.video.ui.play

import androidx.compose.ui.window.Popup
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.ui.window.PopupProperties
import com.blazify.video.ui.blocks.BesidePointer
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.screens.wideNextWidth
import com.blazify.video.ui.screens.WIDE_GAP
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.ui.blocks.SaveSheet
import androidx.compose.animation.core.Animatable
import com.blazify.video.ui.blocks.notDrawnWhile
import com.blazify.video.ui.theme.BlazixMotion
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.blazify.video.core.browse.CaptionLine
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.browse.SkipKind
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.music.isSong
import com.blazify.video.core.settings.MiniPlayer
import com.blazify.video.core.video.Storyboard
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.LocalEntry
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberLibraryPart
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.screens.WatchPage
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow

/** How long autoplay counts down before the next video starts. */
private const val AUTOPLAY_SECONDS = 5

/** The height of the mini player, and the room it takes above the tabs with its margins. */
val MiniHeight = 64.dp
val MiniRoom = MiniHeight + 12.dp

/**
 * The player over the whole app. Open, it fills the screen with the video and
 * its page; dragged down by the video, it follows the finger into the mini
 * player, a floating window or a bar over the tabs as the settings say; the mini
 * player tapped opens it again. Swiping up on the open video goes full screen,
 * swiping down comes back. [bottomInset] is how tall the tabs are, so the mini
 * player stays above them; in [pictureInPicture] only the video shows.
 */
@Composable
fun PlayerOverlay(navigator: Navigator, bottomInset: Dp, modifier: Modifier = Modifier, pictureInPicture: Boolean = false) {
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
    // On a computer: the menu a right click on the video opens, and the settings opening on the stats from it.
    var contextMenu by remember { mutableStateOf(false) }
    var statsFirst by remember { mutableStateOf(false) }
    // Marked parts are skipped by the player itself, so it goes on with the screen off; here they show on
    // the seek bar, with a note as one goes by.
    val sponsors = services.sponsors
    val found by (sponsors?.segments ?: NO_SEGMENTS).collectAsState()
    val skipped by (sponsors?.skipped ?: NOTHING_SKIPPED).collectAsState()
    val offered by (sponsors?.offered ?: NOTHING_OFFERED).collectAsState()

    // A new video starts where the person stopped last time, unless they asked not to.
    LaunchedEffect(id) {
        val before = services.library.current.history.firstOrNull { it.id == id }
        if (prefs.keepsHistory) services.library.watched(SavedVideo.from(video))
        sheet.captions = prefs.captions
        // A video starts without repeating; a song repeats when the music player's repeat is on this song.
        playback.setLooping(sheet.looping)
        // A link that names a moment starts there; otherwise where the person stopped, if they want that.
        val asked = sheet.startAt.also { sheet.startAt = null }
        playback.about(id, video.title, video.channelName)
        playback.load(id, asked ?: if (prefs.resume) before?.takeIf { it.isUnfinished }?.let { resumeAt(it, video.lengthSeconds) } ?: 0 else 0, loop = sheet.looping)
        playback.setMuted(false)
        playback.setSpeed(prefs.speed)
    }
    // A channel given its own speed: its videos start there, as soon as the video's channel is known, which
    // for a link opened from elsewhere is once its page has been read.
    LaunchedEffect(id, video.channelId) {
        video.channelId?.let { prefs.channelSpeeds[it] }?.let(playback::setSpeed)
    }
    // A TV keeps its own queue, so it plays on with the phone locked or away.
    LaunchedEffect(sheet.queue) { playback.setQueue(sheet.queue.map { it.id.value }) }
    // On a TV, what plays may move on by itself, through the TV's queue, its own autoplay or its
    // remote: the player follows it there.
    LaunchedEffect(state.id, state.castTo) {
        val there = state.id ?: return@LaunchedEffect
        if (state.castTo == null || there == id) return@LaunchedEffect
        val known = (sheet.queue + sheet.upNext).firstOrNull { it.id.value == there }
            ?: offScreen { services.engine.videoPage(there) }?.let { page -> page.asVideo() }
            ?: return@LaunchedEffect
        sheet.follow(known)
    }
    LaunchedEffect(sheet.expanded) {
        sheet.collapse.animateTo(if (sheet.expanded) 0f else 1f, SettleSpring)
    }
    // What plays next is found here, whether the page is open, put away or in picture in picture, so
    // autoplay and Next, in the app and on the lock screen, never run dry: after the songs asked for, a
    // song's radio plays on, endlessly; a video is followed by its related videos, unwatched ones first.
    // The song coming next is fetched ahead, so songs follow without a gap.
    LaunchedEffect(id) {
        if (sheet.upNext.isNotEmpty()) return@LaunchedEffect
        val after = if (video.isSong) {
            val radio = offScreen { services.engine.music.radio(id) } ?: return@LaunchedEffect
            radio.songs.filter { it.id.value != id }.map { it.toVideo() }
        } else {
            val page = offScreen { services.engine.videoPage(id) } ?: return@LaunchedEffect
            val seen = services.library.current.history.mapTo(HashSet()) { it.id }
            page.related.items.filterIsInstance<Item.Video>().filter { !it.isShort && it.id != video.id }.sortedBy { it.id.value in seen }
        }
        // The page may have got there first, with more of the list.
        if (sheet.upNext.isEmpty()) sheet.upNext = if (sheet.shuffled) after.shuffled() else after
    }
    LaunchedEffect(sheet.next?.id) {
        val coming = sheet.next ?: return@LaunchedEffect
        if (video.isSong) playback.preload(coming.id.value)
    }
    // The whole queue repeating with one song in it: that song starts again from the top.
    var startedOver by remember { mutableStateOf(sheet.startsOver) }
    LaunchedEffect(sheet.startsOver) {
        if (sheet.startsOver == startedOver) return@LaunchedEffect
        startedOver = sheet.startsOver
        playback.seekTo(0)
        playback.play()
    }
    LaunchedEffect(sheet.fullscreen) { services.fullscreen(sheet.fullscreen) }
    DisposableEffect(Unit) { onDispose { services.fullscreen(false) } }

    // When it ends: the sleep timer may say stop; otherwise autoplay counts down to what plays next,
    // which the person can start at once or cancel.
    var dismissed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(state.ended, state.id) {
        if (!state.ended) dismissed = false
        if (!state.ended || state.id != id || sheet.looping) return@LaunchedEffect
        // The timer stops here at the end of this one, or, counting songs, at the end of the last of them.
        if (sheet.playedThrough()) {
            dismissed = true
            sheet.slept()
        }
    }
    val coming = sheet.next.takeIf { state.ended && state.id == id && !sheet.looping && prefs.autoplay && !sheet.sleep.stopsAtEnd && !dismissed }
    var left by remember { mutableStateOf(AUTOPLAY_SECONDS) }
    LaunchedEffect(coming?.id) {
        if (coming == null) return@LaunchedEffect
        // Songs follow one another at once, as in a music player.
        if (video.isSong) {
            sheet.advance()
            return@LaunchedEffect
        }
        for (second in AUTOPLAY_SECONDS downTo 1) {
            left = second
            delay(1000)
        }
        sheet.advance()
    }
    val upNext = coming?.let { UpNextCard(it, left, onPlay = { sheet.advance() }, onCancel = { dismissed = true }) }
    LaunchedEffect(sheet.sleepStarts) {
        val minutes = sheet.sleep.minutes ?: return@LaunchedEffect
        delay((minutes * 60_000L - SLEEP_FADE_MS).coerceAtLeast(0))
        // The sound fades out over the last half minute instead of stopping all at once, and comes
        // back at full loudness for the next play, or when the timer is changed or turned off.
        try {
            for (step in 1..SLEEP_FADE_STEPS) {
                playback.setFade(1f - step.toFloat() / (SLEEP_FADE_STEPS + 1))
                delay(SLEEP_FADE_MS / SLEEP_FADE_STEPS)
            }
            playback.pause()
            sheet.slept()
        } finally {
            playback.setFade(1f)
        }
    }

    // The parts viewers marked as sponsors in this video, from the player's skipper.
    val segments = found?.takeIf { it.id == id }?.segments.orEmpty()

    // A part looped for practice: at its end the video goes back to its start, a little faster each
    // time round when asked, up to normal speed.
    LaunchedEffect(sheet.loopFromMs, sheet.loopToMs) {
        val from = sheet.loopFromMs ?: return@LaunchedEffect
        val to = sheet.loopToMs ?: return@LaunchedEffect
        var jumped = false
        playback.state.collect { now ->
            if (now.id != id) return@collect
            if (now.positionMs < to) {
                jumped = false
                return@collect
            }
            if (jumped) return@collect
            jumped = true
            playback.seekTo(from)
            if (sheet.loopSpeedsUp && now.speed < 1f) playback.setSpeed((now.speed + LOOP_SPEED_STEP).coerceAtMost(1f))
        }
    }
    val loopPart = sheet.loopFromMs?.let { from -> Segment(from, sheet.loopToMs ?: from, LOOP_PART) }
    // The moments marked in this video, as small dots over the seek bar.
    val moments by rememberLibraryPart(id) { library -> library.momentsOf(id).map { Segment(it.atMs, it.atMs, MOMENT_PART) } }

    // Captions, read once per video while they are on.
    val language = sheet.captionLanguage ?: prefs.captionLanguage ?: Locale.current.language
    val lines by produceState<List<CaptionLine>?>(null, id, sheet.captions, language) {
        // A download's own captions first, kept with it, so they show with no connection.
        value = if (sheet.captions) offScreen { services.downloads?.keptLinesFor(id, language) ?: services.engine.captions.linesFor(id, language) } else null
    }
    val caption = lines?.lastOrNull { it.startMs <= state.positionMs && state.positionMs < it.startMs + it.durationMs }?.text

    // The small pictures for the seek bar, found once per video.
    val storyboard by produceState<Storyboard?>(null, id) { value = offScreen { services.engine.captions.storyboard(id) } }
    val mine = state.takeIf { it.id == id } ?: state.copy(loading = true, positionMs = 0, durationMs = 0)
    val actions = PlayerActions(
        onWheel = { by -> if (!sheet.fullscreen) sheet.scrollPage?.invoke(by) },
        onMinimize = { sheet.minimize() },
        // Partway in, Previous starts the video again; at its start it goes back to the one before,
        // or, with none before, starts this one again. Always there, as people expect it to be.
        onPrevious = if (mine.live) null else {
            { if (playback.state.value.positionMs > RESTART_MS || !sheet.hasPrevious) playback.seekTo(0) else sheet.previous() }
        },
        onFullscreen = { sheet.fullscreen = !sheet.fullscreen },
        onSettings = { settings = true },
        onNext = sheet.next?.let { { sheet.advance() } },
        onCaptions = { sheet.captions = !sheet.captions },
        captionsOn = sheet.captions,
        onTheater = if (LocalWide.current) { { sheet.theater = !sheet.theater } } else null,
        theaterOn = sheet.theater,
        volume = sheet.volume,
        onVolume = { level -> sheet.setLoudness(level, playback) },
        onContext = if (LocalWide.current) { { contextMenu = true } } else null,
        onPopOut = if (LocalWide.current && services.canPopOut) { { sheet.poppedOut = true } } else null,
        onStepFrame = if (playback.canStepFrames) { forward -> playback.stepFrame(forward) } else null,
    )

    // The lock screen, the notification and headphones get the same Next and Previous as the player.
    val nextNow by rememberUpdatedState(actions.onNext)
    val previousNow by rememberUpdatedState(actions.onPrevious)
    val canNext = actions.onNext != null
    val canPrevious = actions.onPrevious != null
    DisposableEffect(playback, canNext, canPrevious) {
        playback.setSkips(
            next = if (canNext) ({ nextNow?.invoke() }) else null,
            previous = if (canPrevious) ({ previousNow?.invoke() }) else null,
        )
        onDispose { playback.setSkips(null, null) }
    }

    // Full screen has the video's own buttons too, as in the service's app: like, dislike, comments,
    // save, share and more, with autoplay along the top and more videos to go on to.
    val itemMenu = LocalItemMenu.current
    var fullSaving by remember { mutableStateOf(false) }
    val page by produceState<VideoPage?>(null, id, sheet.fullscreen) { if (sheet.fullscreen) value = offScreen { services.engine.videoPage(id) } }
    val liked by rememberLibraryPart(id) { it.isLiked(id) }
    val savedHere by rememberLibraryPart(id) { library -> library.isInWatchLater(id) || library.myPlaylists.any { list -> list.videos.any { it.id == id } } }
    val extras = if (!sheet.fullscreen) null else FullscreenExtras(
        title = video.title,
        channel = video.channelName ?: page?.channel?.name,
        liked = liked,
        disliked = sheet.disliked,
        saved = savedHere,
        autoplay = prefs.autoplay,
        onLike = {
            val now = !liked
            services.library.toggleLike(SavedVideo.from(video))
            if (now) sheet.disliked = false
            if (services.engine.signedIn) scope.launch { if (now) services.engine.actions.like(id) else services.engine.actions.unrate(id) }
        },
        onDislike = {
            sheet.disliked = !sheet.disliked
            if (sheet.disliked && liked) services.library.toggleLike(SavedVideo.from(video))
            if (services.engine.signedIn) scope.launch { if (sheet.disliked) services.engine.actions.dislike(id) else services.engine.actions.unrate(id) }
        },
        onComments = { sheet.fullComments = !sheet.fullComments },
        onSave = { fullSaving = true },
        onShare = { services.share("https://youtu.be/$id") },
        onMenu = { itemMenu?.invoke(video) },
        onAutoplay = { services.preferences.update { it.copy(autoplay = !it.autoplay) } },
        more = (sheet.queue + sheet.upNext).filter { it.id != video.id }.distinctBy { it.id }.take(MORE_VIDEOS),
        onOpen = { next -> sheet.open(next) },
        liveChat = page?.chatKey != null && page?.chatReplay == false,
        commentsOpen = sheet.fullComments,
    )
    // On a computer the comments open beside the picture, which makes room; on a phone, over it.
    val wideNow = LocalWide.current
    LaunchedEffect(sheet.fullscreen) { if (!sheet.fullscreen) sheet.fullComments = false }
    var fullFeed: ChatFeed? = null
    var fullList: CommentList? = null
    if (sheet.fullscreen && sheet.fullComments) {
        // A broadcast live now has its chat where the comments would be.
        val chatKey = page?.chatKey?.takeIf { page?.chatReplay == false }
        fullFeed = remember(chatKey) { chatKey?.let { ChatFeed(services.engine.chat, it, replay = false) } }
        fullList = remember(page?.commentsKey) { page?.commentsKey?.let { CommentList(services.engine.comments, it) } }
        val feed = fullFeed
        val list = fullList
        when {
            feed != null -> if (!wideNow) LiveChatSheet(feed, onClose = { sheet.fullComments = false })
            list != null -> if (!wideNow) CommentsSheet(list, onClose = { sheet.fullComments = false })
            // Still being read when asked for, it opens when it comes; a video with no comments has nothing to open.
            page != null -> sheet.fullComments = false
        }
    }
    if (sheet.fullscreen && fullSaving) SaveSheet(SavedVideo.from(video), onDismiss = { fullSaving = false })

    CompositionLocalProvider(LocalEntry provides entry) {
        Stage(navigator, bottomInset, mine, prefs.miniPlayer == MiniPlayer.Floating, pictureInPicture, modifier, storyboard, onMore = { settings = true }) { videoModifier, bare, fill ->
            PlayerBox(
                mine, playback, videoModifier, actions,
                fullscreen = sheet.fullscreen, segments = segments + listOfNotNull(loopPart) + moments, seekSeconds = prefs.seekSeconds, caption = caption,
                chapters = sheet.chapters, upNext = upNext, replays = sheet.replays, mostReplayedMs = sheet.mostReplayedMs,
                bare = bare, fill = fill, holdSpeed = prefs.holdSpeed, storyboard = storyboard, extras = extras,
                locked = sheet.locked && sheet.fullscreen, onUnlock = { sheet.locked = false }, soundOnly = sheet.soundOnly,
            )
        }
        if (!pictureInPicture) {
            skipped?.let { category ->
                Box(Modifier.fillMaxSize().padding(bottom = bottomInset + MiniRoom + 8.dp), contentAlignment = Alignment.BottomCenter) {
                    Row(
                        Modifier.clip(BlazixShapes.pill).background(Blazix.colors.raised).padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Skipped ${SkipKind.of(category)?.skipped ?: category.replace('_', ' ')}", style = Blazix.type.label.copy(color = Blazix.colors.text))
                        // The way back, for a part worth watching after all.
                        Text(
                            "Undo",
                            style = Blazix.type.label.copy(color = Blazix.colors.accent),
                            modifier = Modifier.padding(start = 8.dp).clip(BlazixShapes.pill).clickable { sponsors?.undo() }.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            // A kind that asks first: a button to skip it for as long as it plays, as the service's app offers for ads.
            offered?.let { part ->
                Box(Modifier.fillMaxSize().padding(bottom = bottomInset + MiniRoom + 8.dp, end = 16.dp), contentAlignment = Alignment.BottomEnd) {
                    Text(
                        "Skip ${SkipKind.of(part.category)?.skipped?.substringAfter(' ') ?: "this part"} ▸",
                        style = Blazix.type.label.copy(color = Blazix.colors.onAccent),
                        modifier = Modifier.clip(BlazixShapes.pill).background(Blazix.colors.accent).clickable { sponsors?.skipOffered() }.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
            // On-the-go mode plays only the sound, over everything, until it is left.
            LaunchedEffect(sheet.onTheGo, sheet.soundOnly) { playback.setSoundOnly(sheet.onTheGo || sheet.soundOnly) }
            if (sheet.onTheGo) {
                OnTheGo(mine, video, playback, onPrevious = actions.onPrevious, onNext = actions.onNext, onClose = { sheet.onTheGo = false })
            }
            if (contextMenu) VideoContextMenu(video, sheet, state, onStats = { statsFirst = true; settings = true }, onClose = { contextMenu = false })
            if (settings) {
                PlayerSettingsSheet(
                    state, playback, sheet, prefs.autoplay, { on -> services.preferences.update { it.copy(autoplay = on) } }, onClose = { settings = false },
                    language = language,
                    onCaptionLanguage = { code -> services.preferences.update { it.copy(captionLanguage = code) } },
                    onTogether = services.together?.let { { navigator.togetherOpen = true } },
                    statsFirst = statsFirst.also { statsFirst = false },
                )
            }
        }
        // The comments beside the picture in full screen, in the room the picture makes for them.
        val feed = fullFeed
        val list = fullList
        if (wideNow && (feed != null || list != null)) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.width(fullCommentsRoom(maxWidth)).fillMaxHeight().background(Color.Black).padding(FULL_COMMENTS_MARGIN)) {
                    if (feed != null) {
                        LiveChatPanel(feed, onClose = { sheet.fullComments = false }, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
                    } else if (list != null) {
                        ShortCommentsPanel(list, onClose = { sheet.fullComments = false }, Modifier.fillMaxSize(), onTime = { ms -> playback.seekTo(ms) }, onLink = { link -> navigator.openLink(link) })
                    }
                }
            }
        }
    }
}

/** The room the comments take beside the picture in full screen, in a window this wide: less in a smaller one. */
private fun fullCommentsRoom(width: Dp): Dp = minOf(FULL_COMMENTS_WIDTH + FULL_COMMENTS_MARGIN * 2, width * 0.38f)

/**
 * What a right click on the video offers on a computer, as the service's site does: repeating it, its link, its
 * link from this moment, the picture showing now saved, and the stats for nerds.
 */
@Composable
private fun VideoContextMenu(video: Item.Video, sheet: PlayerSheet, state: PlayerState, onStats: () -> Unit, onClose: () -> Unit) {
    val services = services
    val link = "https://youtu.be/${video.id.value}"
    Popup(popupPositionProvider = remember { BesidePointer() }, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        Column(Modifier.width(280.dp).shadow(12.dp, BlazixShapes.small).clip(BlazixShapes.small).background(Blazix.colors.surface).padding(vertical = 8.dp)) {
            MenuRow(if (sheet.looping) BlazixIcons.Check else BlazixIcons.Refresh, if (sheet.looping) "Loop is on" else "Loop") {
                sheet.looping = !sheet.looping
                onClose()
            }
            MenuRow(BlazixIcons.Link, "Copy video link") {
                services.share(link)
                services.say("Link copied")
                onClose()
            }
            MenuRow(BlazixIcons.Later, "Copy link at this time") {
                services.share("$link?t=${state.positionMs / 1000}")
                services.say("Link copied, from ${durationText(state.positionMs / 1000)}")
                onClose()
            }
            services.saveFrame?.let { save ->
                MenuRow(BlazixIcons.PictureInPicture, "Save this frame") {
                    save(video.title)
                    onClose()
                }
            }
            services.outputPicker?.let { pick ->
                MenuRow(BlazixIcons.Volume, "Sound output") {
                    onClose()
                    pick()
                }
            }
            if (services.canPopOut) {
                MenuRow(BlazixIcons.PictureInPicture, "Picture in picture") {
                    sheet.poppedOut = true
                    onClose()
                }
            }
            MenuRow(BlazixIcons.Chart, "Stats for nerds") {
                onClose()
                onStats()
            }
        }
    }
}

/** Past this far into a video, Previous starts it again rather than going back. */
private const val RESTART_MS = 3_000L

/** How many videos full screen offers to go on to. */
private const val MORE_VIDEOS = 20

/** Where something sits on the stage, and how big it is. */
private data class Spot(val x: Dp, val y: Dp, val width: Dp, val height: Dp) {
    /** The spot [fraction] of the way from this one to [other]. */
    fun towards(other: Spot, fraction: Float) =
        Spot(lerp(x, other.x, fraction), lerp(y, other.y, fraction), lerp(width, other.width, fraction), lerp(height, other.height, fraction))
}

/** How wide the small player is on a computer, as a share of the window, and its least and most. */
private const val WIDE_FLOAT_SHARE = 0.22f
private val WIDE_FLOAT_LEAST = 360.dp
private val WIDE_FLOAT_MOST = 480.dp

/** The player's usual shape, 16:9, the most a video's own shape makes it narrower. */
private const val WIDE_SHAPE = 16f / 9f

/** The gap between the floating mini player and the edges it rests against. */
private val FloatMargin = 12.dp

/** How wide the floating mini player is in a window [width] across, [wide] on a computer. */
private fun floatingWidth(width: Dp, wide: Boolean): Dp =
    if (wide) (width * WIDE_FLOAT_SHARE).coerceIn(WIDE_FLOAT_LEAST, WIDE_FLOAT_MOST) else (width * 0.46f).coerceIn(150.dp, 280.dp)

/**
 * How much of a page's foot the floating mini player covers while it rests at the bottom of a window [width] across:
 * its height and the gap under it, so a page can leave that much room after its end and scroll it out from under it.
 */
fun floatingRoom(width: Dp, wide: Boolean): Dp = floatingWidth(width, wide) * 9f / 16f + FloatMargin

/**
 * The player in whichever form it takes: the open page with the video on top,
 * full screen, the picture-in-picture window, or put away as a floating window
 * or a bar over the tabs. The video is one and the same throughout, only moved
 * and resized, so it never goes black while changing form.
 */
@Composable
private fun Stage(
    navigator: Navigator,
    bottomInset: Dp,
    state: PlayerState,
    floatingAsked: Boolean,
    pictureInPicture: Boolean,
    modifier: Modifier,
    storyboard: Storyboard?,
    onMore: () -> Unit,
    player: @Composable (modifier: Modifier, bare: Boolean, fill: Boolean) -> Unit,
) {
    val sheet = navigator.player
    val video = sheet.video ?: return
    val services = services
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    // How far the floating window has been moved from where it rests.
    val nudge = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var pulled by remember { mutableStateOf(0f) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        val whole = pictureInPicture || sheet.fullscreen
        val p = sheet.collapse.value.coerceIn(0f, 1f)
        val away = p > 0.98f
        // On a computer the window's bar stays across the top, the video sits at the left under it, no taller
        // than most of the window, and the videos to watch next go down the right when there is room.
        val wide = LocalWide.current
        // On a computer a song is put away into the music bar across the window's foot, never a floating window.
        val songBar = wide && video.isSong && !whole
        val floating = floatingAsked && !songBar
        val top = if (wide) WIDE_TOP else statusTop
        val margin = if (wide) WIDE_MARGIN else 0.dp
        val nextWidth = wideNextWidth(width)
        val beside = wide && width - margin * 2 - nextWidth - WIDE_GAP >= WIDE_PAGE_MIN
        val column = if (beside) width - margin * 2 - nextWidth - WIDE_GAP else width - margin * 2
        // As on the service's site the video keeps its shape and fills its column, no taller than leaves a strip
        // under it for the title; where that makes it narrower than its column, the page and the list beside it
        // close in around it, in the middle of the window, rather than leaving bars down its sides.
        // A video wider than 16:9 takes a lower player, as on the service's site, rather than bars above and below it;
        // a narrower one keeps the 16:9 player, with bars at its sides.
        val ratio = if (wide) maxOf(state.aspect ?: WIDE_SHAPE, WIDE_SHAPE) else WIDE_SHAPE
        val shaped = if (wide) minOf(column, (height - top - WIDE_TOP_GAP - WIDE_BELOW).coerceAtLeast(WIDE_LOWEST) * ratio) else width
        // In theater mode the video runs the window's whole width on black, under the bar, and the page goes under it.
        val theater = wide && sheet.theater
        val inset = if (wide && !theater) (column - shaped) / 2 else 0.dp
        val open = if (theater) {
            Spot(0.dp, top, width, minOf(width * 9f / 16f, (height - top - WIDE_THEATER_BELOW).coerceAtLeast(WIDE_LOWEST)))
        } else if (wide) {
            Spot(margin + inset, top + WIDE_TOP_GAP, shaped, shaped / ratio)
        } else {
            Spot(0.dp, statusTop, width, width * 9f / 16f)
        }
        // On a computer the small player is the size the service's site gives its own, larger than a phone's.
        val floatWidth = floatingWidth(width, wide)
        val floatHeight = floatWidth * 9f / 16f
        val floatSpot = Spot(
            if (sheet.floatAtStart) FloatMargin else width - floatWidth - FloatMargin,
            if (sheet.floatAtTop) top + FloatMargin else height - bottomInset - floatHeight - FloatMargin,
            floatWidth,
            floatHeight,
        )
        val dockSpot = Spot(8.dp, height - bottomInset - MiniHeight - 6.dp, MiniHeight * 16f / 9f, MiniHeight)
        // In full screen on a computer the picture makes room beside it for the comments.
        val aside by animateDpAsState(if (wide && sheet.fullscreen && sheet.fullComments) fullCommentsRoom(width) else 0.dp, tween(BlazixMotion.QUICK_MS), label = "room for comments")
        val spot = if (whole) Spot(0.dp, 0.dp, width - aside, height) else open.towards(if (floating) floatSpot else dockSpot, p)
        // On a computer the open video scrolls up with the page under it, behind the window's bar, as on a web page;
        // read only where it is drawn and placed, so a scroll recomposes nothing here.
        val scrolls = wide && !whole
        val scrollLimit = with(density) { (open.y + open.height).toPx() }
        fun scrolled(): Float = if (scrolls) sheet.pageScroll.coerceIn(0f, scrollLimit) * (1f - sheet.collapse.value.coerceIn(0f, 1f)) else 0f
        // Where the video rests in its present form, for a picture-in-picture window to grow out of: told
        // when the form changes, never a frame partway between two, which the window would grow out of wrong.
        val rest = when {
            whole -> Spot(0.dp, 0.dp, width - aside, height)
            sheet.expanded -> open
            floating -> floatSpot
            else -> dockSpot
        }
        services.pictureMoved?.let { told ->
            val bounds = with(density) { Rect(rest.x.toPx(), rest.y.toPx(), (rest.x + rest.width).toPx(), (rest.y + rest.height).toPx()) }
            LaunchedEffect(bounds) { told(bounds) }
        }
        val range = with(density) { (height * 0.6f).toPx() }

        val drag = rememberDraggableState { delta ->
            pulled += delta
            scope.launch { sheet.collapse.snapTo((sheet.collapse.value + delta / range).coerceIn(0f, 1f)) }
        }
        val pullable = Modifier.draggable(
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
                // The state may not have changed, so settle the player where it belongs either way.
                sheet.collapse.animateTo(if (sheet.expanded) 0f else 1f, SettleSpring)
            },
        )

        fun close() {
            services.playback.stop()
            sheet.close()
        }

        // The floating window, let go: dropped over the tabs or past an edge it goes away;
        // anywhere else it glides to the nearest corner.
        fun settle() {
            with(density) {
                val w = floatWidth.toPx()
                val h = floatHeight.toPx()
                val here = Offset(floatSpot.x.toPx(), floatSpot.y.toPx()) + nudge.value
                val middle = here + Offset(w / 2, h / 2)
                val right = width.toPx()
                val bottom = height.toPx()
                if (middle.y > bottom - bottomInset.toPx() * 0.4f || middle.x < 0f || middle.x > right) {
                    scope.launch { nudge.snapTo(Offset.Zero) }
                    close()
                    return
                }
                val atStart = middle.x < right / 2
                val atTop = middle.y < bottom / 2
                val target = Offset(
                    if (atStart) FloatMargin.toPx() else right - w - FloatMargin.toPx(),
                    if (atTop) (statusTop + FloatMargin).toPx() else bottom - bottomInset.toPx() - h - FloatMargin.toPx(),
                )
                scope.launch {
                    sheet.floatAtStart = atStart
                    sheet.floatAtTop = atTop
                    nudge.snapTo(here - target)
                    nudge.animateTo(Offset.Zero, spring(dampingRatio = 0.8f, stiffness = 500f))
                }
            }
        }

        if (whole) {
            // Full screen and picture in picture: the video alone, on black.
            Box(Modifier.fillMaxSize().background(Color.Black))
        } else if (p < 0.999f) {
            // Behind the open page, the app fades out of view, and the page sinks away as the player is put away.
            // On a computer the window's own bar stays in view above it.
            Box(Modifier.fillMaxSize().padding(top = if (wide) top else 0.dp).graphicsLayer { alpha = 1f - p }.background(Blazix.colors.ground))
            if (Blazix.appearance.ambient && !video.isSong && !theater) {
                val playing = services.playback.state
                if (wide) {
                    // On a computer the glow is a soft light around the video, as on the service's site: it fades out
                    // on every side well before its edges, and stops under the window's bar.
                    val glowTop = maxOf(open.y - GLOW_REACH, top)
                    val above = open.y - glowTop
                    Box(Modifier.fillMaxSize().padding(top = top).clipToBounds()) {
                    Box(
                        Modifier
                            .offset { IntOffset((open.x - GLOW_REACH).roundToPx(), (glowTop - top).roundToPx() - scrolled().roundToInt()) }
                            .size(open.width + GLOW_REACH * 2, above + open.height + GLOW_REACH)
                            .graphicsLayer {
                                alpha = (1f - p * 2f).coerceIn(0f, 1f) * 0.85f
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                val sides = GLOW_REACH.toPx() / size.width
                                val upper = above.toPx() / size.height
                                val lower = GLOW_REACH.toPx() / size.height
                                drawRect(Brush.horizontalGradient(0f to Color.Transparent, sides to Color.Black, 1f - sides to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                                drawRect(Brush.verticalGradient(0f to Color.Transparent, upper to Color.Black, 1f - lower to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                            },
                    ) {
                        AmbientGlow(video.id.value, storyboard, { playing.value }, above, open.height, Modifier.fillMaxSize())
                    }
                    }
                } else {
                    AmbientGlow(video.id.value, storyboard, { playing.value }, open.y, open.height, Modifier.fillMaxSize().graphicsLayer { alpha = (1f - p * 2f).coerceIn(0f, 1f) })
                }
            }
            // On a phone the page goes under the video; on a computer it starts beside the video's top, keeping
            // room for it, so the videos to watch next can run down the right from there.
            val pageTop = if (wide) top else open.y + open.height
            Box(
                Modifier
                    .offset(x = margin + inset, y = pageTop)
                    .width(width - (margin + inset) * 2)
                    .height(height - pageTop)
                    .notDrawnWhile { sheet.fullscreen }
                    .graphicsLayer {
                        alpha = (1f - p * 2f).coerceIn(0f, 1f)
                        translationY = p * size.height * 0.3f
                    },
            ) {
                if (sheet.entry != null && !video.isSong) {
                    WatchPage(
                        video,
                        sheet,
                        navigator,
                        Modifier.fillMaxSize(),
                        videoRoom = if (theater) open.height + WIDE_TOP_GAP else if (wide) open.y - top + open.height else 0.dp,
                        nextBeside = beside,
                        nextTop = if (theater) open.height + WIDE_TOP_GAP else if (wide) open.y - top else 0.dp,
                        nextUnder = theater,
                        nextWidth = nextWidth,
                    )
                }
            }
        }
        if (songBar && p > 0.5f) {
            MusicBar(
                video,
                sheet,
                state,
                Modifier
                    .offset(y = height - MusicBarHeight)
                    .graphicsLayer { alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f) },
            )
        } else if (!whole && !floating && p > 0.5f && !sheet.poppedOut) {
            DockBar(
                state,
                video.title,
                video.channelName,
                Modifier
                    .offset(x = 8.dp, y = dockSpot.y)
                    .width(width - 16.dp)
                    .height(MiniHeight)
                    .graphicsLayer { alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f) }
                    .then(pullable),
                onOpen = sheet::expand,
                onClose = ::close,
            )
        }

        // Nothing of the page shows around a picture that has made room in full screen.
        if (wide && sheet.fullscreen && !pictureInPicture) Box(Modifier.fillMaxSize().background(Color.Black))

        // The video: the same one in every form.
        // Rounded on a computer's page as on the service's site; edge to edge on a phone's.
        val corner = if (whole) 0.dp else lerp(if (wide && !theater) WIDE_CORNER else 0.dp, if (floating) 14.dp else 8.dp, p)
        val shape = if (corner > 0.dp) RoundedCornerShape(corner) else RectangleShape
        val moving = floating && away && !whole
        // Cut off under the window's bar on a computer, so a video scrolled up goes behind it and can't be clicked there.
        val cut = if (scrolls) top else 0.dp
        // A song on a computer shows as its music player and bar, never its video, which plays on unseen for the sound.
        // Out in a window of its own, the video shows there alone: the small player here as well made two to close.
        val shownHere = !songBar && !(sheet.poppedOut && !sheet.expanded)
        if (shownHere) Box(Modifier.fillMaxSize().padding(top = cut).then(if (scrolls) Modifier.clipToBounds() else Modifier)) {
        Box(
            Modifier
                .offset {
                    val shift = if (moving) nudge.value else Offset.Zero
                    IntOffset((spot.x.toPx() + shift.x).roundToInt(), ((spot.y - cut).toPx() + shift.y - scrolled()).roundToInt())
                }
                .size(spot.width, spot.height)
                .then(if (floating && !whole && p > 0.5f) Modifier.shadow(10.dp, shape) else Modifier)
                .clip(shape)
                .then(
                    when {
                        whole -> Modifier
                        moving -> Modifier
                            .pointerInput(width, height, bottomInset) {
                                detectDragGestures(
                                    onDrag = { change, amount ->
                                        change.consume()
                                        scope.launch { nudge.snapTo(nudge.value + amount) }
                                    },
                                    onDragEnd = ::settle,
                                    onDragCancel = ::settle,
                                )
                            }
                            .pointingHand()
                            .pointerInput(Unit) { detectTapGestures(onTap = { sheet.expand() }) }
                        p > 0.5f -> pullable.pointingHand().pointerInput(Unit) { detectTapGestures(onTap = { sheet.expand() }) }
                        else -> pullable
                    },
                ),
        ) {
            player(Modifier.fillMaxSize(), pictureInPicture || (!whole && p > 0.5f), !whole && p > 0.5f)
            if (moving) FloatControls(state, services.playback::toggle, ::close)
        }
        }

        // A song shows as a music player over its video, which plays on underneath for the sound and the mini player.
        if (video.isSong && !whole && p < 0.5f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (1f - p * 2f).coerceIn(0f, 1f)
                        translationY = p * size.height * 0.3f
                    }
                    .then(pullable),
            ) {
                if (wide) WideMusicPage(video, sheet, navigator, state, onMore = onMore) else MusicPage(video, sheet, navigator, state, onMore = onMore)
            }
        }
    }
}

/** On a computer: the window's bar across the top, the margin around the page, and the narrowest the page beside the videos to watch next may be. */
private val WIDE_TOP = 56.dp
private val WIDE_MARGIN = 16.dp

/** On a computer, the gap between the window's bar and the video, as on the service's site. */
private val WIDE_TOP_GAP = 12.dp
private val WIDE_PAGE_MIN = 480.dp

/** The strip kept under the open video on a computer, where the title shows, and the least height the video keeps. */
private val WIDE_BELOW = 48.dp
private val WIDE_LOWEST = 360.dp

/** In theater mode, the room kept under the video for its title, as the service's site keeps it. */
private val WIDE_THEATER_BELOW = 113.dp
private val GLOW_REACH = 72.dp
private val WIDE_CORNER = 12.dp

/** Play and close on the floating window, and how far the video has got along its foot. */
@Composable
private fun BoxScope.FloatControls(state: PlayerState, onToggle: () -> Unit, onClose: () -> Unit) {
    Box(
        Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Icon(BlazixIcons.Close, "Close", tint = Color.White, modifier = Modifier.size(15.dp))
    }
    Box(
        Modifier.align(Alignment.BottomStart).padding(6.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(14.dp))
    }
    if (state.durationMs > 0) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.3f))) {
            Box(Modifier.fillMaxWidth((state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
        }
    }
}

/** The bar the mini player sits in over the tabs: room for the picture, the title, play and close. */
@Composable
private fun DockBar(state: PlayerState, title: String, channel: String?, modifier: Modifier, onOpen: () -> Unit, onClose: () -> Unit) {
    val playback = services.playback
    Box(modifier.clip(BlazixShapes.card).background(Blazix.colors.raised).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)) {
        Row(Modifier.fillMaxSize().padding(start = MiniHeight * 16f / 9f), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(state.title ?: title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (state.channelName ?: channel)?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            IconButton(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", playback::toggle)
            IconButton(BlazixIcons.Close, "Close", onClose, tint = Blazix.colors.muted)
        }
        if (state.durationMs > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Blazix.colors.line)) {
                Box(Modifier.fillMaxWidth((state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
            }
        }
    }
}

/**
 * Where to pick a video up again: a little before where it was left, more the
 * longer ago that was, so the thread isn't lost after a break. Left in its last
 * few seconds, it was as good as watched to the end, and starts again from the
 * top, rather than ending as it starts and moving on to the next video.
 */
@OptIn(kotlin.time.ExperimentalTime::class)
private fun resumeAt(saved: SavedVideo, lengthSeconds: Long?): Long {
    val length = lengthSeconds?.takeIf { it > 0 } ?: saved.lengthSeconds?.takeIf { it > 0 }
    if (length != null && saved.positionSeconds >= length - FINISHED_WITHIN_SECONDS) return 0
    val away = kotlin.time.Clock.System.now().toEpochMilliseconds() - saved.at
    val back = when {
        away > 7 * DAY_MS -> 15
        away > DAY_MS -> 10
        away > HOUR_MS -> 5
        else -> 0
    }
    return (saved.positionSeconds - back).coerceAtLeast(0)
}

/** Left this close to its end, a video counts as watched to the end, and plays again from the start. */
private const val FINISHED_WITHIN_SECONDS = 10L

private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24 * HOUR_MS

/** How long the sleep timer takes to fade the sound out at its end, and in how many steps. */
private const val SLEEP_FADE_MS = 30_000L
private const val SLEEP_FADE_STEPS = 30

/** How much faster a practice loop plays each time round, when it speeds up. */
private const val LOOP_SPEED_STEP = 0.05f

/** The video a page describes, as feeds list it, for following a TV to a video the phone hadn't listed. */
private fun com.blazify.video.core.browse.VideoPage.asVideo(): Item.Video = Item.Video(
    id = id, title = title, channelName = channel?.name, channelId = channel?.id, lengthSeconds = null, viewsText = viewsText,
    publishedText = relativeDateText, thumbnails = emptyList(), isLive = false, isShort = false, badges = emptyList(),
    channelPicture = channel?.thumbnails?.lastOrNull()?.url,
)

private val NO_SEGMENTS = MutableStateFlow<VideoSegments?>(null)
private val NOTHING_SKIPPED = MutableStateFlow<String?>(null)
private val NOTHING_OFFERED = MutableStateFlow<Segment?>(null)
