package com.blazify.video.desktop

import com.blazify.video.core.download.LocalMedia
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.blazify.video.core.Engine
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.streams
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.VideoCodec
import com.blazify.video.core.video.levelledVolume
import com.blazify.video.core.video.allQualitiesFor
import com.blazify.video.core.video.anySize
import com.blazify.video.core.video.chooseFormats
import com.blazify.video.core.video.quality
import com.blazify.video.core.video.qualityForScreen
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.play.PlayerSheet
import com.blazify.video.ui.play.PlaybackStats
import com.blazify.video.ui.play.PlayerState
import java.awt.GraphicsEnvironment
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.factory.discovery.strategy.NativeDiscoveryStrategy
import uk.co.caprica.vlcj.factory.discovery.strategy.WindowsNativeDiscoveryStrategy
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.State
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat

/**
 * The desktop's player: VLC, already on the computer, plays the streams the engine finds, and each
 * picture it decodes is drawn into the app's own screens, so the shared controls, captions and
 * gestures sit over it as on the phones. The picture and the sound come as two streams, which VLC
 * plays together.
 */
class VlcPlayback private constructor(
    private val engine: Engine,
    private val preferences: PreferencesStore,
    private val factory: MediaPlayerFactory,
) : Playback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    private val watching = Executors.newSingleThreadExecutor { work -> Thread(work, "vlc-watch").apply { isDaemon = true } }.asCoroutineDispatcher()

    /** Told when a video is loaded, moved or starts playing, so a watch slowed while paused reads it again at once. */
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val current = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = current.asStateFlow()

    private val player: EmbeddedMediaPlayer = factory.mediaPlayers().newEmbeddedMediaPlayer()

    /**
     * Where a video kept on this computer is, as downloads give it: picture and sound in files of their own. The
     * picture plays in [player] and the sound in [sound], a second player kept in step with it, since VLC loses
     * the place of a second stream played with the first on every jump.
     */
    var onDevice: (String) -> LocalMedia? = { null }
    private val soundMade = lazy { factory.mediaPlayers().newMediaPlayer() }
    private val sound: MediaPlayer by soundMade
    @Volatile private var paired = false

    /** The video asked for: what plays, from where, and whether it repeats. */
    private data class Ask(val id: String, val startSeconds: Long, val loop: Boolean)

    @Volatile private var asked: Ask? = null
    @Volatile private var playing: Resolution.Playable? = null
    @Volatile private var loading: Job? = null
    @Volatile private var picked: Int? = null
    @Volatile private var soundOnly = false
    private var looping = false
    private var retried: String? = null
    /** True while the video plays from its list of pieces rather than from files. */
    @Volatile private var listed = false

    /** What was found for each video lately, kept half an hour, so a video found ahead starts at once. */
    private val found = HashMap<String, Pair<Resolution.Playable, Long>>()

    /** The videos being got ready to start at once, oldest first, as the next short videos are. Used on the window's thread. */
    private val warming = LinkedHashMap<String, Job>()

    // The picture, as VLC hands it over on its own thread: drawn into one of two bitmaps in turn, the other shown
    // meanwhile. The screen picks up the newest at each of its own frames, so nothing on VLC's thread touches
    // the screens' state.
    @Volatile private var newest: Frame? = null
    private val pictures = MutableStateFlow(0)
    @Volatile private var count = 0
    private val frame = mutableStateOf<Frame?>(null)

    /**
     * The video's id and the picture it was picked by, already fetched for its card: shown at once while the video
     * starts, rather than the small one, with the larger ones laid over it as they come.
     */
    var cover by mutableStateOf<Pair<String, String>?>(null)
    private val drawn = mutableIntStateOf(0)
    private var frames: Array<Frame> = emptyArray()
    private var next = 0

    /** Whether two pictures of the same size look the same, from a few thousand of their pixels: quicker than comparing all. */
    private fun sameAs(first: java.nio.ByteBuffer, second: java.nio.ByteBuffer): Boolean {
        val size = minOf(first.capacity(), second.limit())
        var at = 0
        while (at + 4 <= size) {
            if (first.getInt(at) != second.getInt(at)) return false
            at += SAME_PICTURE_STEP
        }
        return true
    }

    private class Frame(val bitmap: Bitmap, val image: ImageBitmap, val width: Int, val height: Int) {
        /** The bitmap's own memory, for each frame to be copied straight into. */
        val pixels: java.nio.ByteBuffer = bitmap.peekPixels()!!.addr.let { com.sun.jna.Pointer(it).getByteBuffer(0, width * height * 4L) }
        /** The part of the picture that shows: decoders pad its height to a multiple of 16, such as 1080 to 1088. */
        @Volatile var shownWidth = width
        @Volatile var shownHeight = height
    }

    private var scale = 1f
    /** The volume asked for, and this video's own share of it, as Even volume sets it. */
    private var fade = 1f
    private var gain = 1f
    @Volatile private var leveledFor: String? = null
    private var soundWatch: Job? = null
    @Volatile private var sized = false

    /**
     * Whether pictures VLC hands over are taken. Off from the moment another video is asked for until the new one's
     * first picture is sized: VLC can still hand over a picture or two of the one before after it was told to stop,
     * which showed the last video under the new one's title.
     */
    @Volatile private var taking = false

    /**
     * Where a jump was asked to, until the video moves on from there. VLC holds the last picture and the time it
     * was asked for while it fetches from the new place, which looked stuck; meanwhile the player shows it loading.
     */
    @Volatile private var jumpingTo: Long? = null
    @Volatile private var jumpedAt = 0L

    /**
     * Where the video was when another quality was asked for. The new one starts at the nearest piece before it, as
     * much as ten seconds back, and VLC tells no time until it plays, which reset the bar to the start: until it plays
     * the bar keeps this place, showing it loading, and then the video is put here exactly.
     */
    @Volatile private var switchingTo: Long? = null
    private var lastTime = 0L

    /** Since when the video has stood still while playing, 0 while it moves, and which video it was. */
    private var standingSince = 0L
    private var standingOf: String? = null

    init {
        player.videoSurface().set(
            factory.videoSurfaces().newVideoSurface(
                object : BufferFormatCallback {
                    override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat {
                        // A picture taller than 1080p is drawn at 1080p: copying each one costs less, and a
                        // window seldom shows more. The scale is the shown picture's, so a 1080p one is copied as
                        // it is and a 4K one at exactly half.
                        scale = minOf(1f, MAX_DRAWN_HEIGHT.toFloat() / shownSide(minOf(sourceWidth, sourceHeight)).coerceAtLeast(1))
                        val width = (sourceWidth * scale).roundToInt().coerceAtLeast(2) and 1.inv()
                        val height = (sourceHeight * scale).roundToInt().coerceAtLeast(2) and 1.inv()
                        val info = ImageInfo.makeN32(width, height, ColorAlphaType.OPAQUE)
                        frames = Array(2) {
                            val bitmap = Bitmap().apply { allocPixels(info) }
                            Frame(bitmap, bitmap.asComposeImageBitmap(), width, height)
                        }
                        sized = false
                        taking = true
                        return RV32BufferFormat(width, height)
                    }

                    override fun newFormatSize(bufferWidth: Int, bufferHeight: Int, displayWidth: Int, displayHeight: Int) = Unit

                    override fun allocatedBuffers(buffers: Array<ByteBuffer>) = Unit
                },
                object : RenderCallback {
                    override fun lock(mediaPlayer: MediaPlayer) = Unit

                    override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<ByteBuffer>, bufferFormat: BufferFormat, displayWidth: Int, displayHeight: Int) {
                        if (!taking) return
                        val target = frames.getOrNull(next) ?: return
                        // The size that shows, asked of VLC once for each new format, as the buffer's may be padded.
                        if (!sized) {
                            mediaPlayer.video().videoDimension()?.let { shown ->
                                frames.forEach { frame ->
                                    frame.shownWidth = (shown.width * scale).roundToInt().coerceIn(1, frame.width)
                                    frame.shownHeight = (shown.height * scale).roundToInt().coerceIn(1, frame.height)
                                }
                                sized = true
                            }
                        }
                        val buffer = nativeBuffers[0]
                        buffer.rewind()
                        if (buffer.remaining() < target.pixels.capacity()) return
                        // Straight into the picture's own memory: one copy of each frame, not two through an array.
                        // Paused, VLC hands over the same picture again about twelve times a second. Only a different
                        // one, as after a jump or a step of a frame, is worth drawing the window again for.
                        val before = newest
                        if (!current.value.playing && before != null && before !== target && before.width == target.width && sameAs(before.pixels, buffer)) return
                        target.pixels.clear()
                        buffer.limit(target.pixels.capacity())
                        target.pixels.put(buffer)
                        target.bitmap.notifyPixelsChanged()
                        next = 1 - next
                        // Another video was asked for during the copy: this picture is of the one before.
                        if (!taking) return
                        if (PLAY_LOG && before == null) {
                            println("PLAY ${asked?.id} first picture ${target.shownWidth}x${target.shownHeight}, ${(System.nanoTime() - askedAtNs) / 1_000_000} ms after it was asked for")
                        }
                        newest = target
                        pictures.value = ++count
                    }

                    override fun unlock(mediaPlayer: MediaPlayer) = Unit
                },
                true,
            ),
        )
        player.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            // VLC's own thread tells of these; what they change is done on the app's. While it stops they are about the
            // video gone, whose pieces are being refused, and would pass for the end or the failure of the one coming.
            override fun finished(mediaPlayer: MediaPlayer) {
                if (LocalStreams.vlcIsStopping) return
                scope.launch { current.update { it.copy(ended = !looping, playing = false) } }
            }

            override fun error(mediaPlayer: MediaPlayer) {
                if (LocalStreams.vlcIsStopping) return
                scope.launch { failedWhilePlaying() }
            }

            // The sound server gives each new stream the last volume and mute it had, so the video's own are set
            // again the moment its sound starts: a muted preview otherwise began aloud for a moment.
            override fun playing(mediaPlayer: MediaPlayer) {
                wake.trySend(Unit)
                mediaPlayer.submit { applySound() }
            }
        })
        // Where it is, read four times a second while something is loaded. On a thread of its own: VLC answers nothing
        // about where it is while it is stopping, which froze the window as a preview gave way, for seconds at a time.
        // Paused, or with nothing loaded, once a second, until playing, a move or a new video wakes it.
        scope.launch(watching) {
            var idle = false
            while (isActive) {
                if (idle) withTimeoutOrNull(IDLE_TICK_MS) { wake.receive() } else delay(TICK_MS)
                if (asked == null) {
                    idle = true
                    continue
                }
                val status = player.status()
                val nowPlaying = status.isPlaying
                // The sound of a video on this computer, put back in step with its picture when it drifts.
                if (paired && nowPlaying) {
                    val apart = sound.status().time() - status.time()
                    if (kotlin.math.abs(apart) > IN_STEP_MS) sound.controls().setTime(status.time())
                }
                val time = status.time().coerceAtLeast(0)
                val length = status.length()
                val vlc = status.state()
                switchingTo?.let { target ->
                    if (nowPlaying && time > 0) {
                        switchingTo = null
                        if (kotlin.math.abs(time - target) > SWITCH_SLACK_MS) seekTo(target)
                    } else if (System.currentTimeMillis() - jumpedAt > JUMP_PATIENCE_MS) {
                        switchingTo = null
                    }
                }
                jumpingTo?.let { target ->
                    // Moving again from where it was put, paused there, or given up on: moving on from somewhere else
                    // first, as a new quality's stream does from the piece before, isn't there yet.
                    val moved = time != target && time > lastTime && time >= target - SWITCH_SLACK_MS
                    if (moved || !nowPlaying || System.currentTimeMillis() - jumpedAt > JUMP_PATIENCE_MS) jumpingTo = null
                }
                // Playing yet standing still, as when its next piece is slow to come: VLC still says it plays, so the picture
                // just froze. It shows as loading after a moment, and is noted for Report a problem, with how it ended.
                val now = System.currentTimeMillis()
                if (nowPlaying && time > 0 && time == lastTime && jumpingTo == null && switchingTo == null) {
                    if (standingSince == 0L) {
                        standingSince = now
                        standingOf = asked?.id
                    }
                } else if (standingSince != 0L) {
                    val ms = now - standingSince
                    standingSince = 0L
                    if (ms >= STOOD_NOTED_MS && standingOf == asked?.id) {
                        val how = when {
                            jumpingTo != null -> "until it was moved along"
                            !nowPlaying -> "until it was paused or ended"
                            else -> "then went on"
                        }
                        Diagnostics.warn("video", "$standingOf stood still for $ms ms at ${lastTime / 1000} s, playing ${if (listed) "its list of pieces" else "files"}, $how")
                    }
                }
                val stood = standingSince != 0L && now - standingSince >= STOOD_SHOWN_MS
                lastTime = time
                if (nowPlaying && !soundOnly && jumpingTo == null && switchingTo == null && time > 0) lookAtPictures(time) else pictureCount = null
                if (PLAY_LOG) runCatching {
                    val stats = player.media().info().statistics()
                    println("PLAY decoded ${stats.decodedVideo()} shown ${stats.picturesDisplayed()} lost ${stats.picturesLost()} late $count time $time at ${current.value.quality} ahead ${loadedAhead()}")
                }
                // The volume once more as each video's sound gets going: the sound server gives a new stream the
                // app's last volume, which undid this video's own share of it.
                val id = asked?.id
                if (nowPlaying && time > 0 && id != leveledFor) {
                    leveledFor = id
                    applySound()
                }
                current.update {
                    it.copy(
                        playing = nowPlaying,
                        // Still being found, or VLC opening it and waiting for its first pieces, or for its first picture, or
                        // standing still partway.
                        loading = loading?.isActive == true || vlc == State.OPENING || vlc == State.BUFFERING || jumpingTo != null || switchingTo != null || stood ||
                            (newest == null && !soundOnly && vlc != State.ERROR && vlc != State.ENDED && vlc != State.STOPPED),
                        positionMs = switchingTo ?: jumpingTo ?: if (it.loading && time == 0L) it.positionMs else time,
                        bufferedMs = if (listed) LocalStreams.loadedTo(switchingTo ?: jumpingTo ?: time) else 0,
                        durationMs = if (length > 0) length else it.durationMs,
                    )
                }
                idle = !nowPlaying && !current.value.loading && jumpingTo == null && switchingTo == null
            }
        }
    }

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        looping = loop
        wake.trySend(Unit)
        if (asked?.id == id && current.value.problem == null) {
            player.controls().setRepeat(loop)
            play()
            return
        }
        asked = Ask(id, startSeconds, loop)
        picked = null
        retried = null
        find(id, startSeconds * 1000)
    }

    /** When the video playing was last asked for, for BLAZIX_PLAY_LOG to tell how long its first picture took. */
    @Volatile private var askedAtNs = 0L

    /** Finds [id]'s streams, the ones found lately if any, and plays them from [atMs]. */
    private fun find(id: String, atMs: Long, fresh: Boolean = false) {
        askedAtNs = System.nanoTime()
        loading?.cancel()
        taking = false
        stopVlc()
        paired = false
        playing = null
        newest = null
        frame.value = null
        // The same video found again, at another quality, keeps its shape, so the player doesn't jump.
        val aspect = current.value.aspect.takeIf { current.value.id == id }
        current.value = PlayerState(id = id, loading = true, speed = current.value.speed, muted = current.value.muted, aspect = aspect)
        leveledFor = null
        watchSoundStart()
        onDevice(id)?.let { local -> return playLocal(local, atMs) }
        loading = scope.launch {
            val wish = wishNow()
            val kept = found[id]?.takeIf { !fresh && System.currentTimeMillis() - it.second < KEPT_MS }?.first
            // The links are tried as they play rather than checked first, which takes a second or two; should they
            // fail, the video is found again the slower way, checking each.
            val resolution = kept ?: withContext(Dispatchers.IO) {
                runCatching { if (fresh || soundOnly) engine.resolve(id, wish, audioOnly = soundOnly) else engine.resolveStreaming(id, wish) }.getOrNull()
            }
            if (asked?.id != id) return@launch
            loading = null
            when (resolution) {
                is Resolution.Playable -> {
                    found[id] = resolution to System.currentTimeMillis()
                    val choice = if (picked != null) chooseFormats(resolution.info.streams, wish.anySize().copy(maxHeight = picked)) ?: resolution.choice else resolution.choice
                    start(resolution, choice, atMs)
                }
                is Resolution.Live -> startLive(resolution)
                is Resolution.Refused -> fail(resolution.reason)
                else -> fail("This video can't be played right now.")
            }
        }
    }

    /** Plays a video kept on this computer: its picture here, its sound in the player kept in step beside it. */
    private fun playLocal(local: LocalMedia, atMs: Long) {
        listed = false
        val from = if (atMs > 0) arrayOf(":start-time=${atMs / 1000.0}") else emptyArray()
        // How loud a download was mastered isn't kept with it.
        level(null)
        val video = local.videoFile
        if (video != null && !soundOnly) paired = true
        onVlc {
            player.controls().setRepeat(looping)
            if (video == null || soundOnly) {
                player.media().play(local.audioFile, *from)
            } else {
                player.media().play(video, ":no-audio", *from)
                sound.media().play(local.audioFile, ":no-video", *from)
                sound.audio().setMute(current.value.muted)
            }
            applyNow()
        }
        current.update { it.copy(problem = null, ended = false, positionMs = atMs) }
    }

    /**
     * VLC's starts and stops, one after another on a thread of their own. Stopping a video VLC is still opening
     * took over a second, and done on the window's thread it froze the window: a scroll stalled, then jumped.
     */
    private val control = Executors.newSingleThreadExecutor { work -> Thread(work, "vlc-control").apply { isDaemon = true } }

    private fun onVlc(action: () -> Unit) {
        runCatching { control.execute { runCatching(action) } }
    }

    /** Stops what VLC plays, the sound kept beside it too, in turn with its other starts and stops. */
    private fun stopVlc() {
        val both = paired
        LocalStreams.vlcStopping()
        LocalStreams.letGo()
        onVlc {
            try {
                player.controls().stop()
                if (both) sound.controls().stop()
            } finally {
                LocalStreams.vlcStopped()
            }
        }
    }

    /** [action] for the sound kept in step too, while a video on this computer plays in two. */
    private inline fun alsoSound(action: (MediaPlayer) -> Unit) {
        if (paired) runCatching { action(sound) }
    }

    private fun start(resolution: Resolution.Playable, choice: FormatChoice, atMs: Long) {
        playing = resolution
        val manifest = resolution.info.hlsManifestUrl
        if (manifest == null || soundOnly) return startFiles(resolution, choice, atMs)
        // The video's list of short pieces, cut to the quality wanted, plays the picture and the sound as one, so
        // jumps land at once; should it fail to come, the files play instead.
        val wish = wishNow()
        val most = picked ?: listMost(resolution, wish)
        val codecs = wish.videoCodecs.map { HLS_CODECS.getValue(it) }
        loading = scope.launch {
            val listing = withContext(Dispatchers.IO) { runCatching { LocalStreams.list(manifest, resolution.userAgent, most, codecs, atMs) }.getOrNull() }
            if (playing !== resolution) return@launch
            loading = null
            if (listing == null) return@launch startFiles(resolution, choice, atMs)
            listed = true
            val options = buildList {
                add(":http-user-agent=${resolution.userAgent}")
                add(":network-caching=$LIST_CACHING_MS")
                add(":adaptive-logic=highest")
                if (atMs > 0) add(":start-time=${atMs / 1000.0}")
            }
            onVlc {
                // Moved on from already, as a key held down does: not started only to be stopped.
                if (playing !== resolution) return@onVlc
                player.controls().setRepeat(looping)
                player.media().play(listing.address, *options.toTypedArray())
                applyNow()
            }
            showing(resolution, listing.quality, atMs)
        }
    }

    /** The picture and the sound as files, each from its own address, for a video with no list of pieces. */
    private fun startFiles(resolution: Resolution.Playable, choice: FormatChoice, atMs: Long) {
        listed = false
        // Described to VLC as one where the files allow it, so jumps land in the sound as well as the picture.
        if (!soundOnly) together(resolution, choice)?.let { address ->
            listed = true
            val options = buildList {
                add(":http-user-agent=${resolution.userAgent}")
                add(":network-caching=$CACHING_MS")
                if (atMs > 0) add(":start-time=${atMs / 1000.0}")
            }
            onVlc {
                player.controls().setRepeat(looping)
                player.media().play(address.first, *options.toTypedArray())
                applyNow()
            }
            showing(resolution, address.second, atMs)
            return
        }
        // Through the relay on this computer, which fetches in pieces at full speed rather than as slowly as the
        // service sends one long request; a stream whose length isn't known goes to VLC as it is.
        val links = choice.streams().mapNotNull { stream ->
            val url = (stream.link as? StreamLink.Plain)?.url ?: return@mapNotNull null
            val size = stream.sizeBytes
            if (size != null && size > 0) LocalStreams.address(url, size, stream.mimeType.substringBefore(';'), resolution.userAgent) else LocalStreams.direct(url, resolution.userAgent)
        }
        val main = links.firstOrNull() ?: return fail("This video can't be played right now.")
        val options = buildList {
            add(":http-user-agent=${resolution.userAgent}")
            add(":network-caching=$CACHING_MS")
            if (atMs > 0) add(":start-time=${atMs / 1000.0}")
            // The sound comes as its own stream beside the picture's.
            if (choice is FormatChoice.Separate) links.getOrNull(1)?.let { add(":input-slave=$it") }
            if (soundOnly) add(":no-video")
        }
        onVlc {
            player.controls().setRepeat(looping)
            player.media().play(main, *options.toTypedArray())
            applyNow()
        }
        showing(resolution, choice.quality, atMs)
    }

    /**
     * The video's picture and sound in the kind of file VLC can play as one, with the address of the description
     * that joins them, and the picture's height; null when the files the service gave don't allow it. The files
     * chosen are kept to where their links are plain, so a door whose links need solving keeps to its own choice.
     */
    private fun together(resolution: Resolution.Playable, choice: FormatChoice): Pair<String, Int?>? {
        val streams = resolution.info.streams.filter { it.link is StreamLink.Plain && it.container == "mp4" && it.initRange != null && it.indexRange != null }
        val most = (choice.quality ?: picked ?: wishNow().maxHeight ?: Int.MAX_VALUE)
        val pictures = streams.filter { it.kind == StreamKind.VIDEO && !it.isHdr && (it.height ?: 0) > 0 }
        val ofCodec = pictures.filter { stream -> stream.codecs.any { it.startsWith("avc1") } }.ifEmpty { pictures }
        val video = ofCodec.filter { minOf(it.width ?: 0, it.height ?: 0) <= most }.maxByOrNull { (it.height ?: 0) * 1000 + (it.fps ?: 0) }
            ?: ofCodec.minByOrNull { it.height ?: 0 } ?: return null
        val sounds = streams.filter { it.kind == StreamKind.AUDIO && !it.isDrc }
        val audio = (sounds.filter { it.audioTrack == null || it.audioTrack?.isDefault == true }.ifEmpty { sounds }).maxByOrNull { it.bitrate ?: 0 } ?: return null
        val length = resolution.info.lengthSeconds * 1000
        val address = LocalStreams.together(video, audio, resolution.userAgent, length) ?: return null
        return address to minOf(video.width ?: 0, video.height ?: 0).takeIf { it > 0 }
    }

    private fun showing(resolution: Resolution.Playable, quality: Int?, atMs: Long) {
        // The service's measure, or the one in the video's list of pieces when the door gave none.
        level(resolution.info.loudnessDb ?: resolution.info.hlsManifestUrl?.let(LocalStreams::loudness))
        // The picture's shape, as the streams give it, known before its first picture so the player takes it at once.
        val shape = resolution.info.streams.firstOrNull { (it.width ?: 0) > 0 && (it.height ?: 0) > 0 }?.let { it.width!!.toFloat() / it.height!! }
        current.update {
            it.copy(
                aspect = shape ?: it.aspect,
                title = resolution.info.title,
                channelName = resolution.info.channelName,
                durationMs = resolution.info.lengthSeconds * 1000,
                qualities = allQualitiesFor(resolution.info.streams, wishNow()),
                quality = quality,
                qualityPicked = picked != null,
                problem = null,
                ended = false,
                positionMs = atMs,
            )
        }
    }

    private fun startLive(live: Resolution.Live) {
        onVlc {
            player.controls().setRepeat(false)
            player.media().play(LocalStreams.playable(live.manifest, live.userAgent), ":http-user-agent=${live.userAgent}", ":network-caching=$CACHING_MS")
            applyNow()
        }
        level(live.info.loudnessDb)
        current.update { it.copy(title = live.info.title, channelName = live.info.channelName, live = true, problem = null) }
    }

    /** The speed and sound asked for, again on the new stream. */
    private fun applyNow() {
        val now = current.value
        player.controls().setRate(now.speed)
        player.audio().setMute(now.muted)
    }

    private fun fail(reason: String) {
        loading = null
        current.update { it.copy(loading = false, playing = false, problem = reason) }
    }

    /** The stream stopped working while it played: found again once, from where it was, before the person is told. */
    private fun failedWhilePlaying() {
        val ask = asked ?: return
        Diagnostics.warn("video", "VLC stopped ${ask.id} at ${current.value.positionMs} ms, playing ${if (listed) "its list of pieces" else "files"}")
        if (retried == ask.id) return fail("This video stopped playing. Try again.")
        retried = ask.id
        find(ask.id, current.value.positionMs, fresh = true)
    }

    /**
     * The sharpest picture in [resolution]'s list of pieces worth playing, by its shorter side, as [wish] allows. An
     * upright video, a short, never shows wider than it is at the screen's full height, so it is held to the quality
     * that fills that: each picture VLC decodes is copied and drawn on its way to the screen, and a short sent 1080 wide
     * shows some 600 wide on a screen 1080 tall, more than twice the work for nothing to see. A quality chosen in
     * Settings is played as chosen.
     */
    private fun listMost(resolution: Resolution.Playable, wish: PlaybackWish): Int {
        val most = wish.maxHeight ?: Int.MAX_VALUE
        if (preferences.current.qualityOnWifi.maxHeight != null) return most
        val picture = resolution.info.streams.filter { it.kind == StreamKind.VIDEO }.maxByOrNull { it.height ?: 0 } ?: return most
        val wide = picture.width ?: return most
        val tall = picture.height ?: return most
        if (tall <= wide) return most
        val screen = runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode }.getOrNull() ?: return most
        val shownWide = minOf(screen.width.toLong(), screen.height.toLong() * wide / tall).toInt()
        return minOf(most, qualityForScreen(shownWide))
    }

    /** What the settings ask for: as sharp as this screen shows, at most, unless a quality is chosen in Settings. */
    private fun wishNow(): PlaybackWish {
        val prefs = preferences.current
        val screen = runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.let { minOf(it.width, it.height) }
        }.getOrDefault(1080)
        val height = prefs.qualityOnWifi.maxHeight ?: minOf(qualityForScreen(screen), keepsUpTo?.takeIf { Computer.weak || steppedDownFor == asked?.id } ?: Int.MAX_VALUE, if (Computer.weak) WEAK_QUALITY else Int.MAX_VALUE)
        return PlaybackWish(
            maxHeight = height,
            // VLC decodes all three; VP9 gives the most picture for the data, and, measured, costs no more than H.264.
            videoCodecs = listOf(VideoCodec.VP9, VideoCodec.H264, VideoCodec.AV1),
            originalAudio = prefs.originalAudio,
        )
    }

    override fun toggle() = if (player.status().isPlaying) pause() else play()

    override fun play() {
        wake.trySend(Unit)
        val now = current.value
        if (now.ended) {
            seekTo(0)
            current.update { it.copy(ended = false) }
        }
        onVlc {
            player.controls().play()
            alsoSound { it.controls().play() }
        }
    }

    override fun pause() {
        onVlc {
            player.controls().setPause(true)
            alsoSound { it.controls().setPause(true) }
        }
    }

    override fun seekTo(positionMs: Long) {
        jumpingTo = positionMs.coerceAtLeast(0)
        jumpedAt = System.currentTimeMillis()
        wake.trySend(Unit)
        onVlc {
            player.controls().setTime(positionMs.coerceAtLeast(0))
            alsoSound { it.controls().setTime(positionMs.coerceAtLeast(0)) }
        }
        current.update { it.copy(positionMs = positionMs.coerceAtLeast(0), ended = false) }
    }

    override fun retry() {
        val ask = asked ?: return
        retried = null
        find(ask.id, ask.startSeconds * 1000, fresh = true)
    }

    /** The video's list of pieces, picture and sound together, for a player such as mpv or VLC to play. */
    override fun linkForOtherApps(): String? = playing?.info?.hlsManifestUrl

    override val canStepFrames: Boolean get() = true

    /** One picture on, as VLC steps; one back by the length of a picture, as VLC can't step backwards. */
    override fun stepFrame(forward: Boolean) {
        if (player.status().isPlaying) onVlc { player.controls().setPause(true) }
        if (forward) {
            onVlc { player.controls().nextFrame() }
        } else {
            val fps = (playing?.choice?.streams()?.firstOrNull()?.fps ?: DEFAULT_FPS).coerceAtLeast(1)
            seekTo(player.status().time() - 1000L / fps)
        }
    }

    override fun setSpeed(speed: Float) {
        onVlc {
            player.controls().setRate(speed)
            alsoSound { it.controls().setRate(speed) }
        }
        current.update { it.copy(speed = speed) }
    }

    override fun setMuted(muted: Boolean) {
        current.update { it.copy(muted = muted) }
        applySound()
    }

    /** How loud, from 0 to past 1, as far as half again as loud: VLC turns the sound up past the video's own. */
    override fun setFade(level: Float) {
        fade = level.coerceIn(0f, PlayerSheet.LOUDEST)
        applyVolume()
    }

    /** This video's own share of the volume, from how loud it was mastered, while Even volume is on. */
    private fun level(loudnessDb: Double?) {
        gain = if (preferences.current.evenVolume) levelledVolume(loudnessDb) else 1f
        applyVolume()
    }

    private fun applyVolume() {
        // Muted, the volume is nothing too, so a mute the sound server undid still makes no sound.
        val volume = if (current.value.muted) 0 else (fade * gain * 100).roundToInt()
        player.audio().setVolume(volume)
        alsoSound { it.audio().setVolume(volume) }
    }

    /**
     * Puts the sound wanted on a video's stream the moment VLC has one, checking often through its first seconds:
     * VLC drops a mute asked for before its sound output exists, and the sound server starts each new stream at its
     * last volume and mute, so a muted preview began aloud for a second or more.
     */
    private fun watchSoundStart() {
        soundWatch?.cancel()
        soundWatch = scope.launch(Dispatchers.IO) {
            val until = System.currentTimeMillis() + SOUND_WATCH_MS
            while (isActive && System.currentTimeMillis() < until) {
                val muted = current.value.muted
                val wanted = if (muted) 0 else (fade * gain * 100).roundToInt()
                val volume = player.audio().volume()
                // Below nothing, there is no sound output yet to set.
                if (volume >= 0 && (volume != wanted || player.audio().isMute != muted)) applySound()
                delay(SOUND_CHECK_MS)
            }
        }
    }

    /** Whether there is sound, and how loud, set again on the stream playing now. */
    private fun applySound() {
        val muted = current.value.muted
        player.audio().setMute(muted)
        alsoSound { it.audio().setMute(muted) }
        applyVolume()
    }

    /** Pictures shown and lost so far, at a moment of the video, for telling whether the computer is keeping up. */
    private class PictureCount(val at: Long, val time: Long, val shown: Int, val lost: Int)

    @Volatile private var pictureCount: PictureCount? = null

    /**
     * The quality this computer was found to keep up with: on a weak one for as long as the app is open; on any other,
     * only for the video it happened in, as something else busy on the computer most likely did it.
     */
    @Volatile private var keepsUpTo: Int? = null
    @Volatile private var steppedDownFor: String? = null
    private var badStretches = 0

    /**
     * A computer that can't keep up with a video loses pictures, and what plays looks broken. Left to choose for itself,
     * the app steps down a quality when too many are lost, rather than ask the person to find out why it stutters.
     */
    private fun lookAtPictures(time: Long) {
        val stats = runCatching { player.media().info().statistics() }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val shown = stats.picturesDisplayed()
        val lost = stats.picturesLost()
        val from = pictureCount
        // A new stream counts from nothing. Its first seconds lose a few while its clock settles, so they don't count.
        if (from == null) {
            pictureCount = PictureCount(now + SETTLE_MS, time, shown, lost)
            return
        }
        if (now < from.at) {
            pictureCount = PictureCount(from.at, time, shown, lost)
            return
        }
        if (now - from.at < KEEP_UP_WINDOW_MS) return
        pictureCount = PictureCount(now, time, shown, lost)
        // Waiting on the network loses nothing to the computer, so only time that moved on as it should is judged.
        if (time - from.time < (now - from.at) * MOVED_ON_SHARE) return
        val lostNow = lost - from.lost
        val all = shown - from.shown + lostNow
        if (all <= 0 || lostNow.toFloat() / all < TOO_MANY_LOST) {
            badStretches = 0
            return
        }
        if (++badStretches < if (Computer.weak) 1 else BAD_STRETCHES) return
        badStretches = 0
        if (picked != null || preferences.current.qualityOnWifi.maxHeight != null) return
        val lower = STEPS_DOWN.firstOrNull { it < (current.value.quality ?: return) } ?: return
        keepsUpTo = lower
        steppedDownFor = asked?.id
        scope.launch { setQuality(null) }
    }

    override fun setQuality(height: Int?) {
        val ask = asked ?: return
        picked = height
        val resolution = playing ?: return
        val at = current.value.positionMs
        val wish = wishNow().let { if (height != null) it.anySize().copy(maxHeight = height) else it }
        val choice = chooseFormats(resolution.info.streams, wish) ?: return
        if (ask.id != resolution.info.id.value) return
        loading?.cancel()
        LocalStreams.letGo()
        switchingTo = at
        jumpedAt = System.currentTimeMillis()
        current.update { it.copy(qualityPicked = height != null, loading = true, positionMs = at) }
        start(resolution, choice, at)
        // A new stream, with the sound server's last volume: the video's own sound is set on it again.
        leveledFor = null
        watchSoundStart()
    }

    override fun setSoundOnly(on: Boolean) {
        if (soundOnly == on) return
        soundOnly = on
        val ask = asked ?: return
        find(ask.id, current.value.positionMs)
    }

    override fun setLooping(loop: Boolean) {
        looping = loop
        player.controls().setRepeat(loop)
    }

    override fun stop() {
        loading?.cancel()
        loading = null
        asked = null
        playing = null
        taking = false
        stopVlc()
        paired = false
        newest = null
        frame.value = null
        current.value = PlayerState(speed = current.value.speed, muted = current.value.muted)
    }

    override fun prefetch(id: String) {
        if (asked?.id == id || found[id]?.let { System.currentTimeMillis() - it.second < KEPT_MS } == true) return
        val wish = wishNow()
        scope.launch {
            val resolution = withContext(Dispatchers.IO) {
                runCatching { engine.resolveStreaming(id, wish) }.getOrNull()?.also { found ->
                    val manifest = (found as? Resolution.Playable)?.info?.hlsManifestUrl
                    if (manifest != null) runCatching { LocalStreams.fetchAhead(manifest, found.userAgent) }
                }
            }
            if (resolution is Resolution.Playable) found[id] = resolution to System.currentTimeMillis()
        }
    }

    /**
     * Gets [id] ready to start the moment it plays: its streams found, and the lists VLC will play and their first pieces
     * fetched and kept on this computer, as for the next two short videos. Fetching those once a short was swiped to
     * was nearly all of its wait, up to four seconds from a far server. They share the connection only while what plays
     * can spare it.
     */
    override fun preload(id: String) {
        if (soundOnly || asked?.id == id || onDevice(id) != null) return
        warming.values.removeAll { !it.isActive }
        if (id in warming) return
        while (warming.size >= WARMING_MOST) warming.remove(warming.keys.first())?.cancel()
        val wish = wishNow()
        warming[id] = scope.launch {
            val kept = found[id]?.takeIf { System.currentTimeMillis() - it.second < KEPT_MS }?.first
            val resolution = kept
                ?: withContext(Dispatchers.IO) { runCatching { engine.resolveStreaming(id, wish) }.getOrNull() } as? Resolution.Playable
                ?: return@launch
            if (kept == null) found[id] = resolution to System.currentTimeMillis()
            val manifest = resolution.info.hlsManifestUrl ?: return@launch
            // Cut as it will be when it plays, so what is got ready is what VLC asks for.
            val most = listMost(resolution, wish)
            val codecs = wish.videoCodecs.map { HLS_CODECS.getValue(it) }
            withContext(Dispatchers.IO) { runCatching { LocalStreams.warm(manifest, resolution.userAgent, most, codecs, ::loadedAhead) } }
        }
    }

    /**
     * The next short video, got ready as [preload] does. Any other being got ready is no longer wanted next and stops,
     * though what it has fetched stays kept, as the short before may be swiped back to.
     */
    override fun ready(id: String?) {
        warming.keys.filter { it != id }.forEach { warming.remove(it)?.cancel() }
        if (id != null) preload(id)
    }

    /**
     * How much of what plays now is here to play on from, for other videos to be fetched only while it can spare the line:
     * on a slow one, the next video's first pieces took it from the one that had just started, which froze for seconds on
     * end. Below nothing while that can't be told, as it starts or jumps; no limit when it has nothing left to wait for.
     */
    private fun loadedAhead(): Long {
        val now = current.value
        return when {
            now.loading -> -1
            now.id == null || now.ended || !listed -> Long.MAX_VALUE
            now.durationMs > 0 && now.bufferedMs + WHOLE_WITHIN_MS >= now.durationMs -> Long.MAX_VALUE
            else -> now.bufferedMs - now.positionMs
        }
    }

    override fun stats(): PlaybackStats? {
        if (playing == null && current.value.id?.let(onDevice) != null) return PlaybackStats(listOf("Playing from" to "This computer", "Player" to "Built in, ${factory.application().version()}"))
        val resolution = playing ?: return null
        val choice = resolution.choice
        val streams = choice.streams()
        return PlaybackStats(
            listOfNotNull(
                "Found through" to resolution.door.key,
                "Streamed as" to if (listed) "a list of pieces" else "files",
                "Video" to (streams.firstOrNull()?.let { "${it.width}×${it.height} ${it.codecs.firstOrNull().orEmpty()}" } ?: "none"),
                (choice as? FormatChoice.Separate)?.audio?.let { "Sound" to "${it.codecs.firstOrNull().orEmpty()} ${it.bitrate?.div(1000) ?: "?"} kbps" },
                frame.value?.let { "Drawn at" to "${it.width}×${it.height}" },
                "Player" to "Built in, ${factory.application().version()}",
            ),
        )
    }

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) = Drawn(modifier, fill, standIns = true)

    /**
     * The moving picture, and with [standIns] the video's own pictures in its place until its first frame comes. A short
     * lays its cover over the picture until then, so there they would be fetched and read at full size, from the network
     * and on the processor the short needs to start, for nothing anyone sees.
     */
    @Composable
    private fun Drawn(modifier: Modifier, fill: Boolean, standIns: Boolean) {
        // Each new picture VLC draws is taken up at the screen's next frame.
        // Only when there is one: asking for each of the screen's frames to look kept the whole window being drawn
        // again some 65 times a second, while paused too, which held most of a laptop's graphics chip busy.
        LaunchedEffect(Unit) {
            // Set straight away: waiting for the screen's next frame first asked for one frame more, so each picture
            // was drawn twice, 120 times a second for a 60 fps video.
            pictures.collect { now ->
                if (now != drawn.intValue) {
                    frame.value = newest
                    drawn.intValue = now
                }
            }
        }
        Box(modifier.background(Color.Black)) {
            // Until its first frame is drawn, the video's own picture stands in for it, rather than black: the card's
            // when it's sharp, else the 480 one, its bands above and below cut away; then 720p and the full size over
            // it, each where the video has one.
            //
            // Each is read at its own full size and scaled smoothly. Sized to the player as it first appeared, a
            // picture first shown in the small floating player stayed that small when the player grew, stretched
            // into blocks with dotted edges.
            val id = state.collectAsState().value.id
            if (standIns && frame.value == null && id != null && !soundOnly) {
                val context = LocalPlatformContext.current
                val crop = if (fill) ContentScale.Crop else ContentScale.Fit
                val card = cover?.takeIf { it.first == id }?.second
                val whole = { url: String -> ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).build() }
                AsyncImage(
                    whole(card ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"), null, Modifier.fillMaxSize(),
                    contentScale = if (card != null) crop else ContentScale.Crop, filterQuality = FilterQuality.Medium,
                )
                for (picture in covers(id)) {
                    // The 640 one is 4:3 with bands above and below, cut away as the 480 one's are.
                    val scale = if (picture.endsWith("/sddefault.jpg")) ContentScale.Crop else crop
                    AsyncImage(whole(picture), null, Modifier.fillMaxSize(), contentScale = scale, filterQuality = FilterQuality.Medium)
                }
            }
            // On a layer of its own, so a new picture records only this and not the controls over it.
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                // Read here, so each new picture redraws only this, not the screens around it.
                drawn.intValue
                val shown = frame.value ?: return@Canvas
                if (soundOnly) return@Canvas
                val sourceWidth = shown.shownWidth
                val sourceHeight = shown.shownHeight
                val scale = if (fill) maxOf(size.width / sourceWidth, size.height / sourceHeight) else minOf(size.width / sourceWidth, size.height / sourceHeight)
                val width = (sourceWidth * scale).roundToInt()
                val height = (sourceHeight * scale).roundToInt()
                drawImage(
                    shown.image,
                    srcSize = IntSize(sourceWidth, sourceHeight),
                    dstOffset = IntOffset(((size.width - width) / 2).roundToInt(), ((size.height - height) / 2).roundToInt()),
                    dstSize = IntSize(width, height),
                )
            }
        }
    }

    @Composable
    override fun PictureOf(id: String, modifier: Modifier, fill: Boolean, cover: @Composable () -> Unit) {
        // Followed, not read once: the short's cover shows until its first picture is drawn, then the video.
        val now by state.collectAsState()
        if (now.id != id) return cover()
        Box(modifier) {
            Drawn(Modifier.fillMaxSize(), fill, standIns = false)
            if (frame.value == null) cover()
        }
    }

    /**
     * The computer's sound outputs, as id and name, for choosing speakers or headphones: as VLC lists them, or, where
     * it lists none, as PulseAudio or PipeWire does, whose outputs VLC plays to by name.
     */
    fun outputs(): List<Pair<String, String>> {
        val own = runCatching { player.audio().outputDevices().map { it.deviceId to it.longName } }.getOrDefault(emptyList())
        if (own.isNotEmpty()) return own
        return runCatching {
            val process = ProcessBuilder("pactl", "list", "sinks").redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().readText()
            process.waitFor()
            val names = Regex("^\\s*Name: (.+)$", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1].trim() }.toList()
            val described = Regex("^\\s*Description: (.+)$", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1].trim() }.toList()
            names.mapIndexed { at, name -> name to (described.getOrNull(at) ?: name) }
        }.getOrDefault(emptyList())
    }

    /** The output chosen in the app, or null for the computer's own choice. */
    fun output(): String? = chosenOutput ?: runCatching { player.audio().outputDevice() }.getOrNull()
    @Volatile private var chosenOutput: String? = null

    /** Plays the sound through the output [id], the sound of a video on this computer too. */
    fun useOutput(id: String) {
        chosenOutput = id
        runCatching { player.audio().setOutputDevice(null, id) }
        alsoSound { it.audio().setOutputDevice(null, id) }
    }

    /** Saves the picture showing now to [file] as a PNG, only the part that shows; false when there is none. */
    fun saveFrame(file: File): Boolean = runCatching {
        val shown = newest ?: return false
        val part = Bitmap()
        if (!shown.bitmap.extractSubset(part, IRect.makeWH(shown.shownWidth, shown.shownHeight))) return false
        // Copied at once, before VLC draws into the same bitmap again two pictures on.
        val data = Image.makeFromBitmap(part).encodeToData(EncodedImageFormat.PNG) ?: return false
        file.parentFile?.mkdirs()
        file.writeBytes(data.bytes)
        true
    }.getOrDefault(false)

    /** Lets go of VLC, as the app closes. */
    fun close() {
        stop()
        // Let go once the stops queued before have run.
        runCatching { control.submit {}.get(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS) }
        control.shutdown()
        if (soundMade.isInitialized()) runCatching { sound.release() }
        player.release()
        factory.release()
    }

    companion object {
        /**
         * The video's larger pictures, smallest first, for standing in for it in a big player: 640 wide, which nearly
         * every video has, then 720p and the full size where it has them.
         */
        fun covers(id: String): List<String> = listOf(
            "https://i.ytimg.com/vi/$id/sddefault.jpg",
            "https://i.ytimg.com/vi/$id/hq720.jpg",
            "https://i.ytimg.com/vi/$id/maxresdefault.jpg",
        )

        /** A player when VLC's engine can be found; null when it can't, for the app to say so. */
        fun createOrNull(engine: Engine, preferences: PreferencesStore): VlcPlayback? {
            // The copy inside the app comes first, as on Windows; otherwise the one the computer has, as apt brings on Linux.
            val inside = System.getProperty("compose.application.resources.dir")?.let { File(it, "vlc") }?.takeIf { File(it, "libvlc.dll").isFile }
            val discovery = if (inside != null) NativeDiscovery(EngineInsideApp(inside)) else NativeDiscovery()
            if (!runCatching { discovery.discover() }.getOrDefault(false)) return null
            // Pictures are made smaller with a plain bilinear filter: the finer one VLC uses by default can't keep
            // up with 4K at 60 pictures a second, and showed about 37 of them. No proxy is given to VLC, which goes
            // around one for the service's lists anyway: while one is in use, VLC fetches through the relay here.
            // The decoder keeps its pictures in its own memory rather than the screen's: at the start and after a
            // jump the screen holds them all while the clock gets going, the decoder found none free, lost a picture
            // the next ones are built on, and the video broke into grey blocks for seconds. A picture that is still
            // broken isn't shown. BLAZIX_VLC_LOG=1 (or 2, for everything) shows VLC's own messages, to look into one.
            val log = System.getenv("BLAZIX_VLC_LOG")?.let { "--verbose=$it" } ?: "--quiet"
            val options = listOf(log, "--no-video-title-show", "--avcodec-hw=none", "--no-avcodec-dr", "--no-avcodec-corrupted", "--swscale-mode=1")
            val factory = runCatching { MediaPlayerFactory(*options.toTypedArray()) }.getOrNull() ?: return null
            return VlcPlayback(engine, preferences, factory)
        }

        private const val TICK_MS = 250L
        private const val IDLE_TICK_MS = 1_000L
        /** The most a weak computer plays by itself. A quality picked by hand still plays as picked. */
        private const val WEAK_QUALITY = 720
        private val STEPS_DOWN = listOf(1080, 720, 480, 360)
        private const val SETTLE_MS = 2_000L
        private const val KEEP_UP_WINDOW_MS = 5_000L
        private const val MOVED_ON_SHARE = 0.8f
        /** Past this share of pictures lost, it plainly stutters; the odd late picture goes unnoticed. */
        private const val TOO_MANY_LOST = 0.2f
        /** How many stretches in a row a computer that isn't weak must lose them for: quality is the last thing to give up. */
        private const val BAD_STRETCHES = 3
        /** How long quitting waits for VLC's queued stops before letting go of it. */
        private const val CLOSE_WAIT_MS = 1_500L
        /** How long a new video's sound is watched for, and how often, to set it before it is heard. */
        private const val SOUND_WATCH_MS = 4_000L
        private const val SOUND_CHECK_MS = 20L
        /** How far apart the picture and the sound of a video on this computer may drift before they are put in step. */
        private const val IN_STEP_MS = 150L
        /** The pictures a second taken for stepping back when the video doesn't say. */
        private const val DEFAULT_FPS = 30
        /** How far from the moment left a new quality may start before it is put back there. */
        private const val SWITCH_SLACK_MS = 1_500L
        /** The longest a jump shows as loading, should VLC never say it has moved on. */
        private const val JUMP_PATIENCE_MS = 20_000L
        private const val KEPT_MS = 30 * 60 * 1000L
        /** How many videos are got ready at most: the next two shorts, and a little room for the cards pointed at. */
        private const val WARMING_MOST = 4
        private const val CACHING_MS = 800
        /** Less for a list: its pieces are fetched ahead anyway, and VLC starts sooner on it. */
        private const val LIST_CACHING_MS = 300
        /** How near the end all a video's pieces may stop: their lengths don't quite add up to the length VLC gives. */
        private const val WHOLE_WITHIN_MS = 1_000L
        /** How a list of pieces names each codec. */
        private val HLS_CODECS = mapOf(VideoCodec.VP9 to "vp09", VideoCodec.H264 to "avc1", VideoCodec.AV1 to "av01")
        private const val MAX_DRAWN_HEIGHT = 1080
        private const val SAME_PICTURE_STEP = 2_048
        /** BLAZIX_PLAY_LOG=1 prints how the video is keeping up, to look into a slow computer. */
        private val PLAY_LOG = System.getenv("BLAZIX_PLAY_LOG") != null
        /** VLC moves the time on about once a second, so standing still longer than that is waiting. */
        private const val STOOD_SHOWN_MS = 2_000L
        private const val STOOD_NOTED_MS = 3_000L
        private val STANDARD_SIDES = listOf(4320, 2880, 2160, 1440, 1080)
        /** How many rows a decoder may add to a picture, to a multiple of 64 at most. */
        private const val PADDING_MOST = 63

        /**
         * The shorter side of the picture that shows, from its size as VLC gives it: with the rows the decoder pads
         * it with, such as 1088 for 1080 or 2176 for 2160. Scaling by the padded size squeezed a 1080p picture to
         * 1906 wide, a resize of every picture for nothing.
         */
        internal fun shownSide(padded: Int): Int = STANDARD_SIDES.firstOrNull { it <= padded && padded - it <= PADDING_MOST } ?: padded
    }
}

/** Finds VLC's engine in [folder], inside the app, and tells it where its parts are the way the usual Windows search does. */
private class EngineInsideApp(private val folder: File) : NativeDiscoveryStrategy {
    override fun supported() = true
    override fun discover(): String = folder.path
    override fun onFound(path: String) = true
    override fun onSetPluginPath(path: String) = WindowsNativeDiscoveryStrategy().onSetPluginPath(path)
}
