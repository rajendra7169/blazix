package com.blazify.video

import com.blazify.video.core.video.linkForOtherApps
import androidx.media3.exoplayer.SeekParameters
import kotlin.math.pow
import androidx.media3.common.PlaybackParameters
import com.blazify.video.core.net.Diagnostics
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.blazify.video.core.Engine
import com.blazify.video.core.download.LocalMedia
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.streams
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.core.settings.budgetHeight
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.chooseFormats
import com.blazify.video.core.video.levelledVolume
import com.blazify.video.core.video.linksStale
import com.blazify.video.core.video.qualitiesFor
import com.blazify.video.core.video.quality
import com.blazify.video.core.video.qualityForScreen
import com.blazify.video.ui.play.MAX_SOUND_SPEED
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.play.PlaybackStats
import com.blazify.video.ui.play.PlayerState
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import com.blazify.video.core.video.allQualitiesFor
import com.blazify.video.core.video.hdrLabelsFor
import com.blazify.video.core.video.isHdr
import com.blazify.video.core.video.smoothestFor
import com.blazify.video.core.video.anySize
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The Android player behind the shared screens, for the whole app: the engine
 * finds the streams, ExoPlayer plays them, and the state is read out a few
 * times a second for the screens' own controls. It lives as long as the app,
 * so playing carries on in the background, in the popup player and on the
 * lock screen.
 *
 * Starting fast: what was found for a video is kept a while and can be found
 * ahead of time ([prefetch]), the player starts after a second of buffer, and
 * the quality follows the settings for Wi-Fi and mobile data.
 */
@OptIn(UnstableApi::class)
class ExoPlayback(private val context: Context, private val engine: Engine, private val preferences: PreferencesStore) : Playback {

    /** A short video got ready in the player standing by, with what was found for it. */
    private class Standby(val id: String, val player: ExoPlayer, val resolution: Resolution.Playable)

    /**
     * Who holds what, changed all at once so a picture never sees half of a change: the player playing
     * now and the video loaded in it, and the short video standing by ready in the other player.
     */
    private class Holders(val front: ExoPlayer, val frontId: String?, val standby: Standby?)

    // Each player's own loading rules, so the one standing by can be held to a few seconds.
    private val loadRules = mutableMapOf<ExoPlayer, StandbyLoading>()

    /** Told when the player starts, stops or changes what it holds, to read it at once while it ticks slowly. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var holders by mutableStateOf(Holders(newPlayer(), null, null))
    private val fronts = MutableStateFlow(holders.front)

    /** The player playing now. A second one may stand by with the next short video ready, and the two change places when it is played. */
    val player: ExoPlayer get() = holders.front

    /** [player] each time it changes, for the media session to follow. */
    val players: StateFlow<ExoPlayer> = fronts.asStateFlow()

    // The second player, made when first needed, and the short video it was last asked to get ready.
    private var spare: ExoPlayer? = null
    private var wanted: String? = null
    private var readying: Job? = null
    private var swappedAt = 0L

    private fun newPlayer(): ExoPlayer {
        val rules = StandbyLoading(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, RESTART_BUFFER_MS)
                // What was just played is kept a little while, from the picture it starts from, so a jump back, or on
                // to a moment already loaded, plays from memory at once instead of throwing it away and loading again.
                .setBackBuffer(BACK_BUFFER_MS, true)
                .build(),
            metered = {
                (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
            },
        )
        return ExoPlayer.Builder(context)
            .setLoadControl(rules)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            // Only while playing: the phone and its Wi-Fi stay awake, so a video heard with the screen off doesn't
            // stall as the Wi-Fi dozes. Paused or stopped, the player lets go.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { made ->
                loadRules[made] = rules
                listenTo(made)
            }
    }

    // Something going wrong with one video must never stop the app: it is logged and shown on that video.
    private val scope = MainScope() + CoroutineExceptionHandler { _, e ->
        Log.e(LOG_TAG, "playback problem", e)
        current.update { it.copy(problem = "This video can't be played right now.", playing = false, loading = false) }
    }
    private val baseWish by lazy { PlaybackWish(videoCodecs = deviceVideoCodecs(), decodeLimits = deviceDecodeLimits(), hdrCodecs = deviceHdrCodecs(context)) }

    /** What the quality menu offers: what this device plays, in HDR where the setting and the screen allow. */
    /** Every HDR version this phone can decode, offered in the menu even where Auto keeps to the ordinary picture. */
    private val hdrDecoders by lazy { deviceHdrDecoders() }

    private fun menuWish(): PlaybackWish = baseWish.copy(allowHdr = preferences.current.hdrVideo, hdrCodecs = hdrDecoders)
    private val current = MutableStateFlow(PlayerState())
    private var loading: Job? = null
    private var asked: Ask? = null

    /**
     * Whether the person wants the video to play, as they last said: by opening it, Play or Pause, in the app or
     * from the notification, headphones or a watch. A video found or opened again later plays only if they still do,
     * so a pause from anywhere is never undone by the app itself.
     */
    private var wantsPlay = true
    private var askedAt = 0L

    /** When playing stopped to wait for data partway through, for the problem report. */
    private var stalledAt = 0L
    private var playing: Resolution.Playable? = null

    /** When the links [playing] plays were found, to tell when they are too old to count on. */
    private var playingFoundAt = 0L

    /**
     * While a downloaded video plays from the device, its streams found online, when there is a connection,
     * so every quality is offered: picking another one goes on from the same moment by streaming it.
     */
    private var online: Resolution.Playable? = null
    // The last video tried again after an error, and when, so a video that keeps failing is tried once.
    private var retriedId: String? = null
    private var retriedAt = 0L

    // Media is fetched with the same kind of client as the engine's: it tries a host's IPv6 and IPv4
    // addresses side by side, so a network with broken IPv6 doesn't stall the video.
    private val media = OkHttpClient.Builder()
        .connectTimeout(MEDIA_CONNECT_S, TimeUnit.SECONDS)
        .readTimeout(MEDIA_READ_S, TimeUnit.SECONDS)
        .build()
    // The volume this video plays at when not muted: lower for one mastered louder than the rest.
    private var gain = 1f
    private val found = LinkedHashMap<String, Found>()
    private val finding = mutableMapOf<String, Deferred<Resolution?>>()

    private data class Ask(val id: String, val startSeconds: Long, val loop: Boolean)
    private data class Found(val resolution: Resolution.Playable, val atMs: Long)

    override val state: StateFlow<PlayerState> = current.asStateFlow()

    /** Hears from [made] while it is the one playing; while it stands by, only that what it holds can't be played. */
    private fun listenTo(made: ExoPlayer) {
        // Frames the screen missed, for Stats for nerds.
        made.addAnalyticsListener(object : AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                if (made === player) dropped += droppedFrames
            }
        })
        made.addListener(object : Player.Listener {
            // How long from asking to the first picture, for checking start-up speed on a device.
            override fun onRenderedFirstFrame() {
                if (made !== player) return
                val asked = askedAt
                if (asked > 0) {
                    val ms = System.currentTimeMillis() - asked
                    Log.i(LOG_TAG, "first frame of ${current.value.id} after $ms ms")
                    if (ms > SLOW_START_MS) Diagnostics.warn("playback", "${current.value.id}: first picture after $ms ms") else Diagnostics.info("playback", "${current.value.id}: first picture after $ms ms")
                }
                askedAt = 0
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (made !== player) return
                val asked = askedAt
                if (playbackState == Player.STATE_READY && asked > 0) Log.i(LOG_TAG, "ready after ${System.currentTimeMillis() - asked} ms")
                // A wait for data partway through, for the problem report when it is long enough to notice.
                if (playbackState == Player.STATE_BUFFERING && asked == 0L && player.playWhenReady) stalledAt = System.currentTimeMillis()
                if (playbackState == Player.STATE_READY && stalledAt > 0) {
                    val ms = System.currentTimeMillis() - stalledAt
                    if (ms > STALL_NOTED_MS) Diagnostics.warn("playback", "${current.value.id}: stopped to load for $ms ms at ${player.currentPosition / 1000} s")
                    stalledAt = 0
                }
            }

            override fun onEvents(changed: Player, events: Player.Events) {
                if (made !== player) return
                if (events.containsAny(
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_PLAYER_ERROR,
                    )
                ) {
                    wake.trySend(Unit)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (made !== player || !isPlaying || swappedAt == 0L) return
                Log.i(LOG_TAG, "playing ${holders.frontId} after ${System.currentTimeMillis() - swappedAt} ms, got ready ahead")
                swappedAt = 0
            }

            override fun onPlayerError(error: PlaybackException) {
                if (made !== player) {
                    // What stood by can't be played: it is found again the usual way when its turn comes.
                    holders.standby?.takeIf { it.player === made }?.let { gone ->
                        Log.w(LOG_TAG, "getting ${gone.id} ready failed (${error.errorCodeName})")
                        Diagnostics.info("playback", "getting ${gone.id} ready ahead failed: ${error.errorCodeName}")
                        found.remove(gone.id)
                        holders = Holders(holders.front, holders.frontId, null)
                    }
                    return
                }
                val ask = asked
                Diagnostics.problem("playback", "${ask?.id ?: current.value.id}: ${error.errorCodeName} at ${player.currentPosition / 1000} s: ${error.cause?.message?.take(160) ?: error.message}")
                ask?.let { found.remove(it.id) }
                // A dropped connection or a link gone stale: the video is found again and carries on from
                // the same moment, once, before the person is told.
                val now = System.currentTimeMillis()
                if (ask != null && error.errorCode in IO_ERRORS && (ask.id != retriedId || now - retriedAt > RETRY_GAP_MS)) {
                    retriedId = ask.id
                    retriedAt = now
                    val seconds = player.currentPosition.coerceAtLeast(0) / 1000
                    Log.w(LOG_TAG, "playing ${ask.id} failed (${error.errorCodeName}), trying again from $seconds s")
                    // Streamed, it goes on at the quality picked, and a video that was paused, as one left a while
                    // and moved along, stays paused.
                    if (playing != null) {
                        reopen(play = player.playWhenReady, why = error.errorCodeName)
                    } else {
                        // Opened again as it was: a video paused stays paused.
                        wantsPlay = player.playWhenReady
                        current.value = PlayerState()
                        open(ask.id, seconds, ask.loop, preview = isPreviewing, again = true)
                    }
                    return
                }
                // Before saying only that it stopped, the service is asked once more, so a video taken down, made
                // private or kept from this country while it played says so, as it would have on opening.
                current.update { it.copy(playing = false, loading = true) }
                val stopped = ask?.id ?: current.value.id
                loading?.cancel()
                loading = scope.launch {
                    val why = stopped?.let { refusal(it) }
                    if (current.value.id != stopped) return@launch
                    current.update { it.copy(problem = why ?: "This video stopped playing.", playing = false, loading = false) }
                }
            }
        })
    }

    /** What the service says when it won't give [id] now, such as that it is private, or null when it isn't refused. */
    private suspend fun refusal(id: String): String? {
        found.remove(id)
        return (runCatching { find(id).await() }.getOrNull() as? Resolution.Refused)?.reason
    }

    init {
        // Skip silence follows its setting at once, for the video playing too.
        scope.launch {
            preferences.preferences.map { it.skipSilence }.distinctUntilChanged().collect { on -> player.skipSilenceEnabled = on }
        }
        // So does the pitch, moved by semitones or following the speed.
        scope.launch {
            preferences.preferences.map { it.pitchSemitones to it.pitchFollowsSpeed }.distinctUntilChanged().collect { (semitones, follows) ->
                pitchSemitones = semitones
                pitchFollowsSpeed = follows
                player.playbackParameters = PlaybackParameters(player.playbackParameters.speed, pitchAt(player.playbackParameters.speed))
            }
        }
        // Read four times a second while a video plays or loads; paused or with nothing open, once a second, or at
        // once when the player says something changed, such as playing started from the notification.
        scope.launch {
            while (isActive) {
                readPlayer()
                val now = current.value
                if (now.playing || now.loading || player.playWhenReady) {
                    delay(TICK_MS)
                } else {
                    withTimeoutOrNull(IDLE_TICK_MS) { wake.receive() }
                }
            }
        }
    }

    private fun readPlayer() {
        val now = current.value
        if (now.id == null || now.problem != null) return
        // A live broadcast has no end: its moving window is not a length to show. Where the window reaches
        // back far enough, it can be rewound within it, counted from its start, behind the live edge.
        val live = player.isCurrentMediaItemLive
        val window = if (live && !player.currentTimeline.isEmpty) player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window()) else null
        val rewindable = window?.takeIf { it.isSeekable && it.durationMs != C.TIME_UNSET && it.durationMs >= MIN_LIVE_WINDOW_MS }
        current.value = now.copy(
            playing = player.isPlaying,
            loading = loading?.isActive == true || player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = if (live) 0 else player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: now.durationMs,
            live = live || now.live,
            liveWindowMs = rewindable?.durationMs ?: 0,
            behindLiveMs = rewindable?.let { (it.defaultPositionMs - player.currentPosition).coerceAtLeast(0) } ?: 0,
            bufferedMs = player.bufferedPosition.coerceAtLeast(0),
            ended = player.playbackState == Player.STATE_ENDED,
            speed = player.playbackParameters.speed,
            muted = player.volume == 0f,
        )
    }

    /** The quality the settings ask for on the network in use now. */
    private fun wishNow(): PlaybackWish {
        val prefs = preferences.current
        val metered = (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        // Auto plays as sharp as this screen shows, no sharper.
        val screen = context.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) }
        val chosen = (if (metered) prefs.qualityOnMobile else prefs.qualityOnWifi).maxHeight ?: qualityForScreen(screen)
        // Low on battery, a smaller picture costs less to fetch and to decode; and on mobile data, the
        // picture shrinks as the month's data budget runs out.
        val battery = BATTERY_SAVING_HEIGHT.takeIf { prefs.saveBattery && savingBattery() }
        val budget = if (metered) budgetHeight(context.app.dataUsage.thisMonth, prefs.dataBudgetMb) else null
        return baseWish.copy(
            maxHeight = listOfNotNull(chosen, battery, budget).min(),
            originalAudio = prefs.originalAudio,
            allowHdr = prefs.hdrVideo,
        )
    }

    // Bytes fetched since they were last counted, added to the month's mobile data when the phone is on it.
    private val uncounted = java.util.concurrent.atomic.AtomicLong()
    private val meter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) uncounted.addAndGet(bytesTransferred.toLong())
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            val bytes = uncounted.getAndSet(0)
            val metered = (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
            if (metered && bytes > 0) synchronized(this) { context.app.dataUsage.add(bytes) }
        }
    }

    /**
     * True while the battery saver is on and the phone isn't charging. A low battery alone doesn't count: the
     * picture dropping for it every day, on good Wi-Fi, read as Auto being stuck low.
     */
    private fun savingBattery(): Boolean {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        if (battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) return false
        return (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
    }

    /** The audio track the person picked for the video playing, kept when the quality changes. */
    private var audioPicked: String? = null

    /** What to play the video now playing at: the settings, with the quality and track picked for it. */
    private fun wishHere(): PlaybackWish {
        val now = current.value
        val picked = now.quality?.takeIf { now.qualityPicked }
        return wishNow().copy(audioTrackId = audioPicked).let { if (picked != null) it.anySize().copy(maxHeight = picked, hdrCodecs = hdrDecoders) else it }
    }

    override fun setAudioTrack(id: String?) {
        val resolution = playing ?: return
        audioPicked = id
        val choice = chooseFormats(resolution.info.streams, wishHere()) ?: return
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        start(resolution, choice, position)
        player.playWhenReady = wasPlaying
        current.update { it.copy(audioTrack = trackOf(choice)) }
    }

    /** The id of the audio track [choice] plays. */
    private fun trackOf(choice: FormatChoice): String? = when (choice) {
        is FormatChoice.Separate -> choice.audio.audioTrack?.id
        is FormatChoice.AudioOnly -> choice.audio.audioTrack?.id
        is FormatChoice.Combined -> choice.stream.audioTrack?.id
    }

    /** The different audio tracks among [streams], when there is more than one. */
    private fun tracksOf(streams: List<com.blazify.video.core.video.Stream>) =
        streams.mapNotNull { it.audioTrack }.filter { it.id != null }.distinctBy { it.id }.takeIf { it.size > 1 }.orEmpty()

    /** Finds the streams for [id] once, sharing a search already under way and keeping the answer a while. */
    private fun find(id: String): Deferred<Resolution?> {
        val now = System.currentTimeMillis()
        found[id]?.takeIf { now - it.atMs < KEEP_FOUND_MS }?.let { return scope.async { it.resolution } }
        finding[id]?.let { return it }
        val search = scope.async {
            // Finding the streams can mean solving the service's challenge, which is real work: off the main thread.
            val began = System.currentTimeMillis()
            // A search that fails answers "can't play" instead of failing whoever waits for it,
            // and is never kept, so asking again searches again.
            val resolution = try {
                withContext(Dispatchers.Default) { engine.resolve(id, wishNow()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "finding $id failed", e)
                null
            } finally {
                finding.remove(id)
            }
            val door = (resolution as? Resolution.Playable)?.door ?: (resolution as? Resolution.Live)?.door
            Log.i(LOG_TAG, "found $id in ${System.currentTimeMillis() - began} ms through ${door?.key}")
            if (resolution is Resolution.Playable) {
                found[id] = Found(resolution, System.currentTimeMillis())
                while (found.size > KEEP_FOUND) found.remove(found.keys.first())
            }
            resolution
        }
        finding[id] = search
        return search
    }

    override fun prefetch(id: String) {
        if (current.value.id != id) find(id)
    }

    // What was played or fetched ahead, kept on the device, so the next short video, a rewatch or
    // a jump back starts from here instead of the network.
    private val cache by lazy {
        SimpleCache(File(context.cacheDir, "media"), LeastRecentlyUsedCacheEvictor(MEDIA_CACHE_BYTES), StandaloneDatabaseProvider(context))
    }

    /** Media through the cache, fetched in ranges with [userAgent] where the cache doesn't have it. */
    private fun cached(userAgent: String): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setCacheKeyFactory(::fileKey)
        .setUpstreamDataSourceFactory(ChunkedDataSource.Factory(OkHttpDataSource.Factory(media).setUserAgent(userAgent).setTransferListener(meter)))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /**
     * What a media file is kept under: the file, not the link to it. A link is made afresh every time a video is
     * opened, so under the link nothing kept was ever found again and a second watch fetched the whole video once
     * more (the same 40 seconds watched twice: 21 MB, then 21 MB again; now 21 MB, then 9 MB). The format, its size and the moment it was last changed name one file whichever link leads to it.
     */
    private fun fileKey(spec: DataSpec): String {
        spec.key?.let { return it }
        val uri = spec.uri
        val format = uri.getQueryParameter("itag")
        val size = uri.getQueryParameter("clen")
        val changed = uri.getQueryParameter("lmt")
        return if (format != null && size != null && changed != null) "file/$format/$size/$changed/${uri.getQueryParameter("xtags").orEmpty()}" else uri.toString()
    }

    private val preloaded = mutableSetOf<String>()

    override fun preload(id: String) {
        if (current.value.id == id || !preloaded.add(id)) return
        scope.launch {
            val playable = find(id).await() as? Resolution.Playable
            if (playable == null) {
                preloaded.remove(id)
                return@launch
            }
            withContext(Dispatchers.IO) {
                playable.choice.streams().forEach { stream ->
                    val url = (stream.link as? StreamLink.Plain)?.url ?: return@forEach
                    val bytes = if (stream.kind == StreamKind.AUDIO) PRELOAD_AUDIO_BYTES else PRELOAD_VIDEO_BYTES
                    val first = DataSpec.Builder().setUri(url).setPosition(0).setLength(bytes).build()
                    runCatching { CacheWriter(cached(playable.userAgent).createDataSource(), first, null, null).cache() }
                }
            }
            Log.i(LOG_TAG, "preloaded the start of $id")
        }
    }

    override fun load(id: String, startSeconds: Long, loop: Boolean) = open(id, startSeconds, loop, preview = false)

    // A preview is told apart from a video watched before anything changes in the player, so the lock screen,
    // the notification and the system's media controls never see it, not even for a moment.
    override fun preview(id: String) {
        previewing(true)
        setMuted(true)
        open(id, 0, loop = false, preview = true)
    }

    /** True while what plays is a silent preview in a feed rather than a video watched. */
    var isPreviewing = false
        private set

    /** Told at once as a preview starts, or a video watched takes its place, for the media session to follow. */
    var onPreviewChanged: (() -> Unit)? = null

    private fun previewing(on: Boolean) {
        if (on == isPreviewing) return
        isPreviewing = on
        onPreviewChanged?.invoke()
    }

    /**
     * [startSeconds], or the very start when that falls in the video's last seconds, where it would end as soon as it
     * started and move on to the next; not for a video opened [again] where it stopped working.
     */
    private fun startAt(startSeconds: Long, lengthSeconds: Long?, again: Boolean): Long =
        if (!again && startSeconds > 0 && lengthSeconds != null && lengthSeconds > 0 && startSeconds >= lengthSeconds - NEAR_END_S) 0 else startSeconds

    private fun open(id: String, startSeconds: Long, loop: Boolean, preview: Boolean, again: Boolean = false) {
        // A preview is hidden from the system before the player takes it; a video watched is shown once the one
        // before it has gone, so a preview being replaced never shows either.
        if (preview) previewing(true)
        if (!again) wantsPlay = true
        val now = current.value
        if (now.id == id && now.problem == null) {
            previewing(preview)
            player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            // Opened again after it played to its end, it starts again from the top rather than ending at once.
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
            return
        }
        holders.standby?.takeIf { it.id == id && startSeconds == 0L }?.let { ready ->
            swapIn(ready, loop)
            return
        }
        // Played before it was ready: it is found and started here instead, the usual way.
        if (wanted == id) {
            readying?.cancel()
            wanted = null
        }
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        asked = Ask(id, startSeconds, loop)
        askedAt = System.currentTimeMillis()
        loading?.cancel()
        player.stop()
        player.clearMediaItems()
        previewing(preview)
        playing = null
        audioPicked = null
        holders = Holders(player, id, holders.standby)
        current.value = PlayerState(id = id, loading = true, speed = now.speed, muted = now.muted)
        // Downloaded videos play from the device, with no connection.
        online = null
        context.app.downloads.local(id)?.let { local ->
            playLocal(id, local, startAt(startSeconds, context.app.downloads.state(id)?.lengthSeconds, again) * 1000)
            // Online, the video's streams are found as well, quietly, for its other qualities.
            loading = scope.launch {
                val found = runCatching { find(id).await() }.getOrNull() as? Resolution.Playable ?: return@launch
                if (asked?.id != id || playing != null) return@launch
                online = found
                val kept = context.app.downloads.state(id)?.height?.takeIf { it > 0 }
                val menu = menuWish()
                current.update {
                    it.copy(
                        qualities = (allQualitiesFor(found.info.streams, menu) + listOfNotNull(kept)).distinct().sortedDescending(),
                        smoothUpTo = smoothestFor(found.info.streams, menu),
                        qualityLabels = hdrLabelsFor(found.info.streams, menu),
                    )
                }
            }
            return
        }
        loading = scope.launch {
            when (val resolution = find(id).await()) {
                is Resolution.Playable -> {
                    playing = resolution
                    playingFoundAt = found[id]?.atMs ?: System.currentTimeMillis()
                    val choice = resolution.choice
                    start(resolution, choice, startAt(startSeconds, resolution.info.lengthSeconds, again) * 1000)
                    val menu = menuWish()
                    current.update {
                        it.copy(
                            title = resolution.info.title,
                            channelName = resolution.info.channelName,
                            durationMs = resolution.info.lengthSeconds * 1000,
                            qualities = allQualitiesFor(resolution.info.streams, menu),
                            smoothUpTo = smoothestFor(resolution.info.streams, menu),
                            qualityLabels = hdrLabelsFor(resolution.info.streams, menu),
                            quality = choice.quality,
                            hdr = choice.isHdr,
                            qualityPicked = false,
                            audioTracks = tracksOf(resolution.info.streams),
                            audioTrack = trackOf(choice),
                        )
                    }
                }
                is Resolution.Live -> {
                    startLive(resolution)
                    current.update { it.copy(title = resolution.info.title, channelName = resolution.info.channelName, live = true) }
                }
                is Resolution.Refused -> current.update { it.copy(problem = resolution.reason, loading = false) }
                else -> current.update { it.copy(problem = "This video can't be played right now.", loading = false) }
            }
        }
    }

    private fun start(resolution: Resolution.Playable, choice: FormatChoice, positionMs: Long) {
        streaming = choice
        dropped = 0
        level(resolution.info.loudnessDb)
        player.setMediaSource(sourceFor(resolution, choice), positionMs)
        player.prepare()
        player.playWhenReady = wantsPlay
        if (askedAt > 0) Log.i(LOG_TAG, "streams set after ${System.currentTimeMillis() - askedAt} ms: ${choice.describe()}")
    }

    /** The streams [choice] picks from what was found, read through the cache. */
    private fun sourceFor(resolution: Resolution.Playable, choice: FormatChoice): MediaSource {
        val progressive = ProgressiveMediaSource.Factory(cached(resolution.userAgent))
        val info = resolution.info
        val about = MediaMetadata.Builder()
            .setTitle(info.title)
            .setArtist(info.channelName)
            .setArtworkUri(info.thumbnails.firstOrNull()?.url?.let(Uri::parse))
            .build()

        fun source(stream: Stream): MediaSource = progressive.createMediaSource(
            MediaItem.Builder().setUri((stream.link as StreamLink.Plain).url).setMediaId(info.id.value).setMediaMetadata(about).build(),
        )

        return when (choice) {
            is FormatChoice.Separate -> MergingMediaSource(source(choice.video), source(choice.audio))
            is FormatChoice.Combined -> source(choice.stream)
            is FormatChoice.AudioOnly -> source(choice.audio)
        }
    }

    override fun ready(id: String?) {
        if (id == wanted) return
        readying?.cancel()
        wanted = id
        holders.standby?.let { gone ->
            gone.player.stop()
            gone.player.clearMediaItems()
            holders = Holders(holders.front, holders.frontId, null)
        }
        if (id == null || id == holders.frontId) return
        readying = scope.launch {
            val playable = find(id).await() as? Resolution.Playable ?: return@launch
            val ready = spare ?: newPlayer().also { spare = it }
            loadRules[ready]?.standingBy = true
            ready.repeatMode = Player.REPEAT_MODE_ONE
            ready.setMediaSource(sourceFor(playable, playable.choice))
            // Paused, it still draws its first picture, and fetches its first seconds.
            ready.playWhenReady = false
            ready.prepare()
            holders = Holders(holders.front, holders.frontId, Standby(id, ready, playable))
            Log.i(LOG_TAG, "getting $id ready ahead")
        }
    }

    /** Plays the short video standing by: the two players change places, the one that played left to stand by next. */
    private fun swapIn(ready: Standby, loop: Boolean) {
        wantsPlay = true
        val before = current.value
        val gone = player
        loading?.cancel()
        readying?.cancel()
        wanted = null
        gone.stop()
        gone.clearMediaItems()
        loadRules[gone]?.standingBy = true
        loadRules[ready.player]?.standingBy = false
        spare = gone
        holders = Holders(ready.player, ready.id, null)
        fronts.value = ready.player
        previewing(false)
        asked = Ask(ready.id, 0, loop)
        askedAt = 0
        swappedAt = System.currentTimeMillis()
        playing = ready.resolution
        playingFoundAt = found[ready.id]?.atMs ?: System.currentTimeMillis()
        audioPicked = null
        val info = ready.resolution.info
        val choice = ready.resolution.choice
        streaming = choice
        dropped = 0
        ready.player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        ready.player.setPlaybackSpeed(before.speed)
        gain = if (preferences.current.evenVolume) levelledVolume(info.loudnessDb) else 1f
        ready.player.volume = if (before.muted) 0f else gain * fade
        current.value = PlayerState(
            id = ready.id,
            title = info.title,
            channelName = info.channelName,
            durationMs = info.lengthSeconds * 1000,
            speed = before.speed,
            muted = before.muted,
            qualities = allQualitiesFor(info.streams, menuWish()),
            smoothUpTo = smoothestFor(info.streams, menuWish()),
            qualityLabels = hdrLabelsFor(info.streams, menuWish()),
            quality = choice.quality,
            hdr = choice.isHdr,
            audioTracks = tracksOf(info.streams),
            audioTrack = trackOf(choice),
        )
        ready.player.playWhenReady = true
        readPlayer()
    }

    /** A broadcast that is live now, joined at its live edge; the player picks the quality as the network allows. */
    private fun startLive(resolution: Resolution.Live) {
        val http = OkHttpDataSource.Factory(media).setUserAgent(resolution.userAgent)
        val info = resolution.info
        val about = MediaMetadata.Builder()
            .setTitle(info.title)
            .setArtist(info.channelName)
            .setArtworkUri(info.thumbnails.firstOrNull()?.url?.let(Uri::parse))
            .build()
        val item = MediaItem.Builder()
            .setUri(resolution.manifest)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setMediaId(info.id.value)
            .setMediaMetadata(about)
            .build()
        level(info.loudnessDb)
        player.setMediaSource(HlsMediaSource.Factory(http).createMediaSource(item))
        player.prepare()
        player.playWhenReady = wantsPlay
        if (askedAt > 0) Log.i(LOG_TAG, "live stream set after ${System.currentTimeMillis() - askedAt} ms")
    }

    /** Sets this video's volume from how loud it is, when the setting asks for an even level. */
    private fun level(loudnessDb: Double?) {
        gain = if (preferences.current.evenVolume) levelledVolume(loudnessDb) else 1f
        if (player.volume != 0f) player.volume = gain * fade
    }

    private fun playLocal(id: String, local: LocalMedia, positionMs: Long) {
        val item = context.app.downloads.state(id)
        val files = DefaultDataSource.Factory(context)
        val progressive = ProgressiveMediaSource.Factory(files)
        val about = MediaMetadata.Builder()
            .setTitle(item?.title)
            .setArtist(item?.channelName)
            .setArtworkUri(item?.picture?.let(Uri::parse))
            .build()

        fun source(path: String): MediaSource =
            progressive.createMediaSource(MediaItem.Builder().setUri(Uri.fromFile(File(path))).setMediaId(id).setMediaMetadata(about).build())

        val source = local.videoFile?.let { MergingMediaSource(source(it), source(local.audioFile)) } ?: source(local.audioFile)
        level(null)
        player.setMediaSource(source, positionMs)
        player.prepare()
        player.playWhenReady = wantsPlay
        val kept = item?.height?.takeIf { h -> h > 0 }
        // Gone back to from streaming, the menu keeps the qualities found online beside the downloaded one.
        val streams = online?.info?.streams
        current.update {
            it.copy(
                title = item?.title,
                channelName = item?.channelName,
                durationMs = (item?.lengthSeconds ?: 0) * 1000,
                qualities = ((streams?.let { found -> allQualitiesFor(found, menuWish()) } ?: emptyList()) + listOfNotNull(kept)).distinct().sortedDescending(),
                quality = kept,
                qualityPicked = true,
                downloadedHeight = kept,
                loading = false,
            )
        }
    }

    /**
     * With [on], the picture is no longer fetched, only the sound, as when the app is
     * left to keep playing the sound: it saves data and battery. Off, the picture comes back.
     */
    override fun setSoundOnly(on: Boolean) = soundOnly(on)

    /** Whether only the sound is fetched and played now, the picture turned off. */
    val soundOnlyNow: Boolean get() = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)

    fun soundOnly(on: Boolean) {
        val now = player.trackSelectionParameters
        if (now.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO) == on) return
        player.trackSelectionParameters = now.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on).build()
    }

    // What Stats for nerds shows: the streams playing and the frames dropped since they started.
    private var streaming: FormatChoice? = null
    private var dropped = 0

    override fun goLive() {
        if (player.isCurrentMediaItemLive) player.seekToDefaultPosition()
    }

    override fun stats(): PlaybackStats? {
        val id = current.value.id ?: return null
        val lines = mutableListOf("Video" to id)
        playing?.let { lines += "Found through" to "${it.door.key}${if (it.wholeFile) "" else ", links that stop partway"}" }
        if (playing == null && context.app.downloads.local(id) != null) lines += "Playing from" to "This device"
        val choice = streaming.takeIf { playing != null }
        val video = player.videoFormat
        if (video != null) {
            val stream = (choice as? FormatChoice.Separate)?.video ?: (choice as? FormatChoice.Combined)?.stream
            lines += "Picture" to listOfNotNull(
                "${video.width}×${video.height}",
                (stream?.fps ?: video.frameRate.takeIf { it > 0 }?.roundToInt())?.let { "$it fps" },
                stream?.codecs?.firstOrNull() ?: video.codecs ?: video.sampleMimeType,
                (stream?.bitrate ?: video.bitrate.takeIf { it > 0 })?.let { rateText(it.toLong()) },
                stream?.itag?.let { "itag $it" },
            ).joinToString(" · ")
        }
        val audio = player.audioFormat
        if (audio != null) {
            val stream = (choice as? FormatChoice.Separate)?.audio ?: (choice as? FormatChoice.AudioOnly)?.audio
            lines += "Sound" to listOfNotNull(
                stream?.codecs?.firstOrNull() ?: audio.codecs ?: audio.sampleMimeType,
                audio.sampleRate.takeIf { it > 0 }?.let { "${it / 1000f} kHz" },
                audio.channelCount.takeIf { it > 0 }?.let { if (it == 1) "mono" else if (it == 2) "stereo" else "$it channels" },
                (stream?.bitrate ?: audio.bitrate.takeIf { it > 0 })?.let { rateText(it.toLong()) },
                stream?.itag?.let { "itag $it" },
                stream?.audioTrack?.name,
            ).joinToString(" · ")
        }
        lines += "Buffered ahead" to "%.1f s".format((player.bufferedPosition - player.currentPosition).coerceAtLeast(0) / 1000f)
        lines += "Dropped frames" to dropped.toString()
        lines += "Connection" to rateText(DefaultBandwidthMeter.getSingletonInstance(context).bitrateEstimate)
        if (preferences.current.evenVolume) lines += "Even volume" to "${(gain * 100).roundToInt()}%"
        val budget = preferences.current.dataBudgetMb
        if (budget > 0) lines += "Mobile data" to "${context.app.dataUsage.thisMonth / (1024 * 1024)} MB of $budget MB this month"
        return PlaybackStats(lines)
    }

    /** 2400000 bits a second as "2.4 Mbps". */
    private fun rateText(bitsPerSecond: Long): String =
        if (bitsPerSecond >= 1_000_000) "%.1f Mbps".format(bitsPerSecond / 1_000_000f) else "${bitsPerSecond / 1000} kbps"

    /** What Next and Previous do outside the app, set by the player on screen. */
    class Skips(val next: (() -> Unit)?, val previous: (() -> Unit)?)

    private val skipsNow = MutableStateFlow(Skips(null, null))
    val skips: StateFlow<Skips> = skipsNow.asStateFlow()

    override fun setSkips(next: (() -> Unit)?, previous: (() -> Unit)?) {
        skipsNow.value = Skips(next, previous)
    }

    override fun setQuality(height: Int?) {
        val id = current.value.id
        val kept = id?.let { context.app.downloads.state(it)?.height }?.takeIf { it > 0 }
        // Streaming a video that is also downloaded, its downloaded quality goes back to the copy on the device,
        // from the same moment, playing or paused as it was.
        if (playing != null && height != null && height == kept) {
            val local = context.app.downloads.local(id) ?: return
            val position = player.currentPosition.coerceAtLeast(0)
            wantsPlay = player.playWhenReady
            online = playing
            playing = null
            playLocal(id, local, position)
            return
        }
        // Playing the downloaded copy, its own quality stays on it; any other streams from where it is.
        if (playing == null) {
            if (height == null || height == kept) return
            online?.let { found ->
                playing = found
                playingFoundAt = current.value.id?.let { this.found[it]?.atMs } ?: System.currentTimeMillis()
                online = null
                current.update { it.copy(durationMs = found.info.lengthSeconds * 1000, audioTracks = tracksOf(found.info.streams)) }
            }
        }
        val resolution = playing ?: return
        // A quality picked by hand plays even past what the decoder says it keeps up with, as in the service's app.
        val wish = wishNow().copy(audioTrackId = audioPicked).let { if (height != null) it.anySize().copy(maxHeight = height, hdrCodecs = hdrDecoders) else it }
        val choice = chooseFormats(resolution.info.streams, wish) ?: return
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        start(resolution, choice, position)
        player.playWhenReady = wasPlaying
        current.update { it.copy(quality = choice.quality, hdr = choice.isHdr, qualityPicked = height != null) }
    }

    override fun toggle() {
        wantsPlay = !player.isPlaying
        when {
            player.isPlaying -> player.pause()
            linksTooOld() -> reopen(play = true, why = "Play on links too old to count on")
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            else -> player.play()
        }
        readPlayer()
    }

    override fun play() {
        wantsPlay = true
        if (linksTooOld()) return reopen(play = true, why = "Play on links too old to count on")
        player.play()
        readPlayer()
    }

    /**
     * Back in the app: a paused video whose links grew too old while it was away is found afresh now, at the
     * same moment and quality and still paused, so Play goes on at once rather than failing as it fetches again.
     */
    fun cameBack() {
        if (!player.playWhenReady && linksTooOld()) reopen(play = false, why = "back with links too old to count on")
    }

    /** Whether the video playing streams links too old to count on, after a long pause. */
    private fun linksTooOld(): Boolean {
        val now = playing ?: return false
        if (asked == null || loading?.isActive == true || player.isCurrentMediaItemLive || current.value.problem != null) return false
        return linksStale(now.info.linksValidForSeconds, (System.currentTimeMillis() - playingFoundAt) / 1000)
    }

    /**
     * Opens the video playing again from where it stands, its links found afresh, at the quality picked and with
     * the sound track picked, playing on or staying paused as told: for links gone stale or a connection that failed.
     */
    private fun reopen(play: Boolean, why: String) {
        val ask = asked ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0)
        val state = current.value
        val picked = state.quality.takeIf { state.qualityPicked }
        Diagnostics.info("playback", "${ask.id}: opened again at ${positionMs / 1000} s, ${if (play) "playing" else "paused"}: $why")
        wantsPlay = play
        found.remove(ask.id)
        loading?.cancel()
        player.playWhenReady = false
        current.update { it.copy(loading = true, playing = false) }
        loading = scope.launch {
            val answer = find(ask.id).await()
            if (asked?.id != ask.id) return@launch
            val fresh = answer as? Resolution.Playable
            if (fresh == null) {
                // Refused now, as when it was taken down or made private while it played: the service's words.
                val why = (answer as? Resolution.Refused)?.reason ?: "This video stopped playing."
                current.update { it.copy(problem = why, playing = false, loading = false) }
                return@launch
            }
            playing = fresh
            playingFoundAt = found[ask.id]?.atMs ?: System.currentTimeMillis()
            val wish = wishNow().copy(audioTrackId = audioPicked).let { if (picked != null) it.anySize().copy(maxHeight = picked, hdrCodecs = hdrDecoders) else it }
            val choice = chooseFormats(fresh.info.streams, wish) ?: fresh.choice
            // Paused meanwhile, from anywhere, it stays paused.
            start(fresh, choice, positionMs)
            current.update { it.copy(quality = choice.quality, hdr = choice.isHdr, qualityPicked = picked != null) }
        }
        readPlayer()
    }

    override fun pause() {
        wantsPlay = false
        player.pause()
        readPlayer()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
        readPlayer()
    }

    override fun setSpeed(speed: Float) {
        // The player's sound stops at 8×; faster than that the picture runs on alone, at the speed asked,
        // where leaving the sound in would hold the whole video to 8×.
        val silent = speed > MAX_SOUND_SPEED
        if (silent != soundDropped) {
            soundDropped = silent
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, silent).build()
        }
        player.playbackParameters = PlaybackParameters(speed, pitchAt(speed))
        readPlayer()
    }

    private var pitchSemitones = 0
    private var pitchFollowsSpeed = false

    override val canShiftPitch: Boolean get() = true

    override val canStepFrames: Boolean get() = true

    override fun linkForOtherApps(): String? =
        playing?.let { now -> now.info.linkForOtherApps((now.choice as? FormatChoice.Combined)?.stream) }

    // One frame is as long as the video's own frame rate says, 30 a second when it doesn't say.
    override fun stepFrame(forward: Boolean) {
        player.pause()
        val rate = player.videoFormat?.frameRate?.takeIf { it > 0 } ?: DEFAULT_FRAME_RATE
        val frameMs = (1000 / rate).toLong().coerceAtLeast(1)
        val to = (player.currentPosition + if (forward) frameMs else -frameMs).coerceIn(0, player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(to)
        readPlayer()
    }

    /**
     * The pitch for [speed]: natural, or rising and falling with the speed like a record, then moved
     * by the semitones chosen, each a twelfth of an octave.
     */
    private fun pitchAt(speed: Float): Float =
        ((if (pitchFollowsSpeed) speed else 1f) * 2.0.pow(pitchSemitones / 12.0).toFloat()).coerceIn(MIN_PITCH, MAX_PITCH)

    /** The sound is left out for a speed above 8×. */
    private var soundDropped = false

    override fun setMuted(muted: Boolean) {
        player.volume = if (muted) 0f else gain * fade
        readPlayer()
    }

    // How far the sleep timer has faded the sound; never quite silent, which would read as muted.
    private var fade = 1f

    override fun setFade(level: Float) {
        fade = level.coerceIn(0.02f, 1f)
        if (player.volume != 0f) player.volume = gain * fade
    }

    override fun setLooping(loop: Boolean) {
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    override fun retry() {
        val again = asked ?: return
        found.remove(again.id)
        // A search still under way may be the one that hung, as it can on a connection that went quiet: tried again,
        // the streams are searched for afresh rather than waited on with it.
        finding.remove(again.id)
        preloaded.remove(again.id)
        current.value = PlayerState()
        load(again.id, again.startSeconds, again.loop)
    }

    override fun stop() {
        loading?.cancel()
        player.stop()
        player.clearMediaItems()
        previewing(false)
        playing = null
        asked = null
        holders = Holders(player, null, holders.standby)
        current.value = PlayerState()
    }

    // Every picture showing the video, the newest last. Only the newest is given it; when that one
    // goes, as when the popup player closes and the app comes back, the one before takes it back.
    private val pictures = mutableStateListOf<Any>()

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) = PictureOn(modifier, fill, PICTURE_SURFACE)

    // A surface is drawn by the screen apart from the app, so no shape the app clips to cuts it: a shaped
    // picture, such as the round popup, is drawn on a texture instead, which costs a little more but obeys the shape.
    @Composable
    override fun ShapedPicture(modifier: Modifier, fill: Boolean) = PictureOn(modifier, fill, SURFACE_TYPE_TEXTURE_VIEW)

    @Composable
    private fun PictureOn(modifier: Modifier, fill: Boolean, surface: Int) {
        val me = remember { Any() }
        DisposableEffect(me) {
            pictures.add(me)
            onDispose { pictures.remove(me) }
        }
        val showing = pictures.lastOrNull() === me
        ContentFrame(player = if (showing) holders.front else null, modifier = modifier, surfaceType = surface, contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
    }

    // Each short video's own picture: the player standing by draws the next one's first picture on its page,
    // and when it is swiped to, the same player plays on in the same picture, so nothing has to be drawn anew.
    // A texture, unlike a surface, shows nothing until it has a picture, so the cover shows instead.
    @Composable
    override fun PictureOf(id: String, modifier: Modifier, fill: Boolean, cover: @Composable () -> Unit) {
        val now = holders
        val holder = when (id) {
            // While the popup player shows the video, it has the player; this picture takes it back after.
            now.frontId -> now.front.takeIf { pictures.isEmpty() }
            now.standby?.id -> now.standby?.player
            else -> null
        }
        ContentFrame(
            player = holder,
            modifier = modifier,
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
            shutter = cover,
        )
    }

    fun release() {
        scope.cancel()
        setOfNotNull(player, spare, holders.standby?.player).forEach(ExoPlayer::release)
    }

    private companion object {
        const val LOG_TAG = "Blazix"

        /** With the battery saver on, videos play at this at most. */
        private const val BATTERY_SAVING_HEIGHT = 720
        const val TICK_MS = 250L
        const val IDLE_TICK_MS = 1_000L

        // Playback starts after one second of buffer instead of the default two and a half.
        const val MIN_BUFFER_MS = 20_000
        const val MAX_BUFFER_MS = 50_000
        const val START_BUFFER_MS = 1_000
        const val RESTART_BUFFER_MS = 2_000

        /**
         * How much already played is kept for jumping back to: about 5 to 10 MB at 1080p. It shares the player's one
         * memory limit with what is loaded ahead, so the most the player holds doesn't grow.
         */
        const val BACK_BUFFER_MS = 20_000

        /** Asked to start this close to its end, a video starts from the top instead. */
        const val NEAR_END_S = 10L

        /** Stream links stay valid for hours; half an hour is well inside that. */
        const val KEEP_FOUND_MS = 30 * 60 * 1000L
        const val KEEP_FOUND = 40
    }
}

/**
 * The player's own loading rules, except while it stands by with a short video ready: then only
 * its first seconds are fetched, enough to start at once, so swiping past it costs little. Every
 * call goes to the same call of the rules, written out, as Kotlin hands on none of a Java
 * interface's default ones by itself.
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
private class StandbyLoading(private val rules: LoadControl, private val metered: () -> Boolean) : LoadControl {
    var standingBy = false

    // On mobile data less is loaded ahead: what is ahead is thrown away by a jump to somewhere else, and at
    // 50 seconds a viewer who skipped about paid for far more than they watched (720p, fifteen long jumps:
    // 136 MB with it, 123 MB at 25 seconds). Loading rests at
    // METERED_BUFFER_US and starts again at METERED_RESUME_US, in one run, so the phone's radio is not kept
    // awake by a trickle.
    private var resting = false
    private var meteredNow = false
    private var meteredAskedAt = 0L

    private fun onMobileData(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - meteredAskedAt > METERED_ASK_MS) {
            meteredNow = runCatching(metered).getOrDefault(false)
            meteredAskedAt = now
        }
        return meteredNow
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (!rules.shouldContinueLoading(parameters)) return false
        if (standingBy && parameters.bufferedDurationUs >= STANDBY_BUFFER_US) return false
        if (!onMobileData()) {
            resting = false
            return true
        }
        if (parameters.bufferedDurationUs >= METERED_BUFFER_US) resting = true
        else if (parameters.bufferedDurationUs < METERED_RESUME_US) resting = false
        return !resting
    }

    override fun getAllocator(playerId: PlayerId): Allocator = rules.getAllocator(playerId)
    override fun onPrepared(playerId: PlayerId) = rules.onPrepared(playerId)
    override fun onPrepared() = rules.onPrepared()
    override fun onTracksSelected(parameters: LoadControl.Parameters, trackGroups: TrackGroupArray, trackSelections: Array<out ExoTrackSelection>) =
        rules.onTracksSelected(parameters, trackGroups, trackSelections)
    override fun onTracksSelected(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        renderers: Array<out Renderer>,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection>,
    ) = rules.onTracksSelected(playerId, timeline, mediaPeriodId, renderers, trackGroups, trackSelections)
    override fun onTracksSelected(
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        renderers: Array<out Renderer>,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection>,
    ) = rules.onTracksSelected(timeline, mediaPeriodId, renderers, trackGroups, trackSelections)
    override fun onTracksSelected(renderers: Array<out Renderer>, trackGroups: TrackGroupArray, trackSelections: Array<out ExoTrackSelection>) =
        rules.onTracksSelected(renderers, trackGroups, trackSelections)
    override fun onStopped(playerId: PlayerId) = rules.onStopped(playerId)
    override fun onStopped() = rules.onStopped()
    override fun onReleased(playerId: PlayerId) = rules.onReleased(playerId)
    override fun onReleased() = rules.onReleased()
    override fun getBackBufferDurationUs(playerId: PlayerId): Long = rules.getBackBufferDurationUs(playerId)
    override fun getBackBufferDurationUs(): Long = rules.getBackBufferDurationUs()
    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = rules.retainBackBufferFromKeyframe(playerId)
    override fun retainBackBufferFromKeyframe(): Boolean = rules.retainBackBufferFromKeyframe()
    override fun shouldContinueLoading(playbackPositionUs: Long, bufferedDurationUs: Long, playbackSpeed: Float): Boolean =
        rules.shouldContinueLoading(playbackPositionUs, bufferedDurationUs, playbackSpeed)
    override fun shouldContinuePreloading(playerId: PlayerId, timeline: Timeline, mediaPeriodId: MediaSource.MediaPeriodId, bufferedDurationUs: Long): Boolean =
        rules.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean = rules.shouldStartPlayback(parameters)
    override fun shouldStartPlayback(
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
        playbackSpeed: Float,
        rebuffering: Boolean,
        targetLiveOffsetUs: Long,
    ): Boolean = rules.shouldStartPlayback(timeline, mediaPeriodId, bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs)
    override fun shouldStartPlayback(bufferedDurationUs: Long, playbackSpeed: Float, rebuffering: Boolean, targetLiveOffsetUs: Long): Boolean =
        rules.shouldStartPlayback(bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs)
}

/** How much of a short video standing by is fetched: a little more than playing starts with. */
private const val STANDBY_BUFFER_US = 4_000_000L
private const val METERED_BUFFER_US = 25_000_000L
private const val METERED_RESUME_US = 12_000_000L
private const val METERED_ASK_MS = 5_000L

/** Which streams were chosen, for the log. */
private fun FormatChoice.describe(): String = when (this) {
    is FormatChoice.Separate -> "video ${video.itag} ${video.quality}p${if (video.isHdr) " HDR" else ""} ${video.container}, audio ${audio.itag} ${audio.container}"
    is FormatChoice.Combined -> "combined ${stream.itag} ${stream.quality}p"
    is FormatChoice.AudioOnly -> "audio ${audio.itag}"
}

/**
 * What the picture is drawn into. Before Android 10 a surface view shows its video by
 * clearing what was drawn under it in the window, which wiped the player page's
 * background to black; a texture view draws like any other view, so it is used there.
 */
private val PICTURE_SURFACE = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW

/** The errors of getting the video's bytes, worth one more try: no connection, a timeout, a refused link. */
private val IO_ERRORS = setOf(
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
)

/** A video that failed again within this long after being tried again is left with its message. */
private const val RETRY_GAP_MS = 30_000L

/** A broadcast whose window reaches back less than this can only be watched at its live edge. */
private const val MIN_LIVE_WINDOW_MS = 60_000L

/** A start slower than this, or a wait for data longer than that, is noted for the problem report. */
private const val SLOW_START_MS = 5_000L
private const val STALL_NOTED_MS = 1_000L

private const val MEDIA_CONNECT_S = 8L
private const val MEDIA_READ_S = 15L

/** How much media is kept on the device for starting again quickly. */
private const val MEDIA_CACHE_BYTES = 256L * 1024 * 1024

/** How much of each stream is fetched ahead: a few seconds of picture, and more of the much smaller sound. */
private const val PRELOAD_VIDEO_BYTES = 1_500_000L
private const val PRELOAD_AUDIO_BYTES = 300_000L

// How far the pitch can go, down or up, before the sound breaks apart.
private const val MIN_PITCH = 0.25f
private const val MAX_PITCH = 4f

/** Frames a second when a video doesn't say. */
private const val DEFAULT_FRAME_RATE = 30f
