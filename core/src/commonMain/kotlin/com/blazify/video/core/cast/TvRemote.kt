package com.blazify.video.core.cast

import com.blazify.video.core.net.Http
import com.blazify.video.core.net.str
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.utils.io.readUTF8Line
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Plays to the service's own app on a TV and controls it, as the service's phone app does: a link
 * that stays open, over which the phone sends what to play, play, pause, seek and loudness, and
 * the TV says what it is doing. The TV holds the queue, so it plays on with the phone locked or away.
 * The link is made again by itself when it drops, and the TV's pass renewed when it runs out.
 */
internal class TvRemote(
    private val http: Http,
    private val links: TvLinks,
    tv: LinkedTv,
    /** What the TV shows this phone as. */
    private val remoteName: String,
    /** This phone's lasting id, so the TV knows it again. */
    private val remoteId: String,
    private val now: () -> Long,
    private val scope: CoroutineScope,
    /** Told when the TV's pass is renewed, so the linked TV is saved with the new one. */
    private val renewed: (LinkedTv) -> Unit,
) : CastRemote {

    var tv: LinkedTv = tv
        private set

    private val playingNow = MutableStateFlow(CastState())
    override val state: StateFlow<CastState> = playingNow.asStateFlow()

    private val linkNow = MutableStateFlow(CastLink.Connecting)
    override val link: StateFlow<CastLink> = linkNow.asStateFlow()

    /** The name the TV's app gives itself, once it has said. */
    val screenName = MutableStateFlow<String?>(null)

    private class Session(val sid: String, val gsession: String)

    private val session = MutableStateFlow<Session?>(null)
    private var lastEvent = 0
    private var requestNumber = 1
    private var offset = 0
    private val sending = Mutex()
    private val binding = Mutex()
    private var listening: Job? = null
    private var delivering: Job? = null
    private var polling: Job? = null

    private class Command(val name: String, val args: List<Pair<String, String>>)

    private val outbox = Channel<Command>(Channel.UNLIMITED)

    override suspend fun open(): Boolean {
        if (!bind()) {
            linkNow.value = CastLink.Gone
            return false
        }
        listening = scope.launch { listen() }
        delivering = scope.launch { for (command in outbox) deliver(command) }
        return true
    }

    override fun play(video: CastVideo, startSeconds: Long, queue: List<String>) {
        val now = playingNow.value
        if (now.videoId == video.id) {
            // Already on the TV, as when the phone follows what the TV moved on to: it keeps playing.
            if (startSeconds > 0 && abs(now.positionAt(now()) - startSeconds * 1000) > SEEK_SLACK_MS) seekTo(startSeconds * 1000)
            if (!now.playing) resume()
            return
        }
        val ids = (listOf(video.id) + queue.filter { it != video.id }).take(QUEUE_KEPT)
        playingNow.update {
            CastState(
                videoId = video.id, playing = true, loading = true, positionMs = startSeconds * 1000, saidAtMs = now(),
                volume = it.volume, muted = it.muted, speed = it.speed, autoplay = it.autoplay, queue = ids, hasNext = ids.size > 1,
            )
        }
        send(
            "setPlaylist",
            "videoId" to video.id,
            "currentTime" to startSeconds.toString(),
            "currentIndex" to "0",
            "videoIds" to ids.joinToString(","),
            "listId" to "",
            "audioOnly" to "false",
        )
    }

    override fun resume() {
        playingNow.update { it.copy(playing = true, positionMs = it.positionAt(now()), saidAtMs = now()) }
        send("play")
    }

    override fun pause() {
        playingNow.update { it.copy(playing = false, positionMs = it.positionAt(now()), saidAtMs = now()) }
        send("pause")
    }

    override fun seekTo(positionMs: Long) {
        playingNow.update { it.copy(positionMs = positionMs.coerceAtLeast(0), saidAtMs = now(), ended = false) }
        send("seekTo", "newTime" to seconds(positionMs))
    }

    override fun setVolume(level: Int) {
        val volume = level.coerceIn(0, 100)
        playingNow.update { it.copy(volume = volume, muted = false) }
        send("setVolume", "volume" to volume.toString())
    }

    override fun setMuted(muted: Boolean) {
        playingNow.update { it.copy(muted = muted) }
        send("setVolume", "volume" to playingNow.value.volume.toString(), "muted" to muted.toString())
    }

    override fun setSpeed(speed: Float) {
        playingNow.update { it.copy(speed = speed, positionMs = it.positionAt(now()), saidAtMs = now()) }
        send("setPlaybackSpeed", "playbackSpeed" to speed.toString())
    }

    override fun setAutoplay(on: Boolean) {
        if (playingNow.value.autoplay == on) return
        playingNow.update { it.copy(autoplay = on) }
        send("setAutoplayMode", "autoplayMode" to if (on) "ENABLED" else "DISABLED")
    }

    override fun addToQueue(videoId: String) {
        playingNow.update { it.copy(queue = it.queue.filter { id -> id != videoId } + videoId, hasNext = true) }
        send("addVideo", "videoId" to videoId)
    }

    override fun stopVideo() {
        playingNow.update { it.copy(playing = false, loading = false) }
        send("stopVideo")
    }

    override fun close(stopPlaying: Boolean) {
        val leaving = session.value
        listening?.cancel()
        polling?.cancel()
        delivering?.cancel()
        outbox.close()
        linkNow.value = CastLink.Gone
        // Saying goodbye is not waited for: the TV forgets a silent phone soon enough.
        scope.launch {
            if (leaving == null) return@launch
            if (stopPlaying) quietly { request(leaving, Command("stopVideo", emptyList())) }
            quietly {
                http.client.submitForm(
                    LOUNGE + "bc/bind",
                    Parameters.build {
                        append("ui", "")
                        append("TYPE", "terminate")
                        append("clientDisconnectReason", "MDX_SESSION_DISCONNECT_REASON_DISCONNECTED_BY_USER")
                    },
                ) {
                    url {
                        common(leaving)
                        parameters.append("RID", (++requestNumber).toString())
                        parameters.append("CVER", "1")
                        parameters.append("auth_failure_option", "send_error")
                    }
                }
            }
        }
    }

    private fun send(name: String, vararg args: Pair<String, String>) {
        outbox.trySend(Command(name, args.toList()))
    }

    /** Opens the link: the TV answers with the link's ids and what it is doing. */
    private suspend fun bind(): Boolean = binding.withLock {
        for (attempt in 0..1) {
            val answer = quietly {
                val reply = http.client.submitForm(
                    LOUNGE + "bc/bind",
                    Parameters.build {
                        append("app", APP)
                        append("mdx-version", "3")
                        append("name", remoteName)
                        append("id", remoteId)
                        append("device", "REMOTE_CONTROL")
                        append("capabilities", "que,dsdtr,atp")
                        append("magnaKey", "cloudPairedDevice")
                        append("ui", "false")
                        append("theme", "cl")
                        append("loungeIdToken", tv.token)
                    },
                ) {
                    url {
                        parameters.append("RID", "1")
                        parameters.append("VER", "8")
                        parameters.append("CVER", "1")
                        parameters.append("auth_failure_option", "send_error")
                    }
                }
                reply.status.value to reply.bodyAsText()
            } ?: return@withLock false
            val (status, text) = answer
            if (status == 401 && attempt == 0) {
                renew() ?: return@withLock false
                continue
            }
            if (status !in 200..299) return@withLock false
            requestNumber = 1
            offset = 0
            lastEvent = 0
            var sid: String? = null
            var gsession: String? = null
            for (event in readAllEvents(text)) {
                when (event.type) {
                    "c" -> sid = (event.args.firstOrNull() as? JsonPrimitive)?.content
                    "S" -> gsession = (event.args.firstOrNull() as? JsonPrimitive)?.content
                    else -> handle(event)
                }
                lastEvent = maxOf(lastEvent, event.id)
            }
            session.value = Session(sid ?: return@withLock false, gsession ?: return@withLock false)
            linkNow.value = CastLink.Connected
            return@withLock true
        }
        false
    }

    private enum class Poll { Ended, SessionGone, PassExpired, Failed, ScreenGone }

    /** Listens to the TV for as long as the link is wanted, making it again whenever it drops. */
    private suspend fun listen() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val open = session.value
            if (open == null) {
                linkNow.value = CastLink.Reconnecting
                if (bind()) {
                    failures = 0
                    continue
                }
                failures++
                if (failures >= GIVE_UP_AFTER) {
                    linkNow.value = CastLink.Gone
                    return
                }
                delay(backoff(failures))
                continue
            }
            val outcome = try {
                scope.async { poll(open) }.also { polling = it }.await()
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                Poll.SessionGone
            }
            when (outcome) {
                Poll.Ended -> failures = 0
                Poll.SessionGone -> session.compareAndSet(open, null)
                Poll.PassExpired -> {
                    renew()
                    session.compareAndSet(open, null)
                }
                Poll.Failed -> {
                    failures++
                    linkNow.value = CastLink.Reconnecting
                    delay(backoff(failures))
                    if (failures >= FRESH_LINK_AFTER) session.compareAndSet(open, null)
                }
                Poll.ScreenGone -> {
                    linkNow.value = CastLink.Gone
                    return
                }
            }
        }
    }

    /** One long wait for what the TV says, read as it comes, until the service ends it. */
    private suspend fun poll(open: Session): Poll = try {
        http.client.prepareGet(LOUNGE + "bc/bind") {
            url {
                common(open)
                parameters.append("RID", "rpc")
                parameters.append("CI", "0")
                parameters.append("TYPE", "xmlhttp")
                parameters.append("AID", lastEvent.toString())
            }
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = POLL_SILENCE_MS
            }
        }.execute { answer ->
            when (answer.status.value) {
                in 200..299 -> {
                    linkNow.value = CastLink.Connected
                    val body = answer.bodyAsChannel()
                    val reader = ChunkReader()
                    while (true) {
                        val line = body.readUTF8Line() ?: break
                        for (chunk in reader.feed(line)) {
                            for (event in readEvents(chunk)) {
                                lastEvent = maxOf(lastEvent, event.id)
                                if (!handle(event)) return@execute Poll.ScreenGone
                            }
                        }
                    }
                    Poll.Ended
                }
                400, 404, 410 -> Poll.SessionGone
                401 -> Poll.PassExpired
                else -> Poll.Failed
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Poll.Failed
    }

    /** Sends one command, waiting for the link when it is being made again. */
    private suspend fun deliver(command: Command) {
        repeat(2) {
            val open = session.filterNotNull().first()
            when (quietly { request(open, command) }) {
                in 200..299 -> return
                null -> delay(RETRY_MS)
                400, 404, 410 -> dropSession(open)
                401 -> {
                    renew()
                    dropSession(open)
                }
                else -> return
            }
        }
    }

    private suspend fun request(open: Session, command: Command): Int = sending.withLock {
        http.client.submitForm(
            LOUNGE + "bc/bind",
            Parameters.build {
                append("count", "1")
                append("ofs", (offset++).toString())
                append("req0__sc", command.name)
                command.args.forEach { (key, value) -> append("req0_$key", value) }
            },
        ) {
            url {
                common(open)
                parameters.append("RID", (++requestNumber).toString())
                parameters.append("AID", lastEvent.toString())
            }
        }.status.value
    }

    /** Forgets a link the service no longer knows, so the listener makes a new one. */
    private fun dropSession(open: Session) {
        if (session.compareAndSet(open, null)) polling?.cancel()
    }

    private suspend fun renew(): LinkedTv? = links.forScreen(tv.screenId, tv.name)?.also {
        tv = it
        renewed(it)
    }

    private fun URLBuilder.common(open: Session) {
        parameters.append("name", remoteName)
        parameters.append("loungeIdToken", tv.token)
        parameters.append("SID", open.sid)
        parameters.append("gsessionid", open.gsession)
        parameters.append("device", "REMOTE_CONTROL")
        parameters.append("app", APP)
        parameters.append("VER", "8")
        parameters.append("v", "2")
    }

    /** Takes in one thing the TV said; false once the TV's app has gone away. */
    private fun handle(event: LoungeEvent): Boolean {
        val data = event.args.firstOrNull() as? JsonObject
        when (event.type) {
            "loungeStatus" -> screenName.value = screenNameIn(data) ?: screenName.value
            "nowPlaying" -> nowPlaying(data)
            "onStateChange" -> if (data != null) playingNow.update { it.told(data, now()) }
            "onVolumeChanged" -> if (data != null) {
                playingNow.update {
                    it.copy(volume = data.str("volume")?.toIntOrNull() ?: it.volume, muted = data.str("muted") == "true")
                }
            }
            "onAutoplayModeChanged" -> data?.str("autoplayMode")?.let { mode -> playingNow.update { it.copy(autoplay = mode == "ENABLED") } }
            "onHasPreviousNextChanged" -> if (data != null) {
                playingNow.update { it.copy(hasNext = data.str("hasNext") == "true", hasPrevious = data.str("hasPrevious") == "true") }
            }
            "onPlaybackSpeedChanged" -> data?.str("playbackSpeed")?.toFloatOrNull()?.let { speed -> playingNow.update { it.copy(speed = speed) } }
            "loungeScreenDisconnected" -> return false
        }
        return true
    }

    private fun nowPlaying(data: JsonObject?) {
        val id = data?.str("videoId")
        if (data == null || id == null) {
            // Nothing plays: the person left the video on the TV, or the queue ran out.
            playingNow.update { it.copy(playing = false, loading = false) }
            return
        }
        playingNow.update { before ->
            val fresh = if (before.videoId == id) before else before.copy(videoId = id, positionMs = 0, durationMs = 0, bufferedMs = 0, ended = false)
            val queue = data.str("mdxExpandedReceiverVideoIdList")?.split(',')?.filter { it.isNotEmpty() }
            fresh.told(data, now()).copy(queue = queue ?: fresh.queue)
        }
    }

    private fun screenNameIn(data: JsonObject?): String? {
        val devices = data?.str("devices") ?: return null
        val list = runCatching { com.blazify.video.core.net.EngineJson.parseToJsonElement(devices) }.getOrNull() as? JsonArray ?: return null
        return list.firstOrNull { (it as? JsonObject)?.str("type") == "LOUNGE_SCREEN" }?.str("name")
    }

    companion object {
        /** What this app is called on the link. */
        private const val APP = "blazix"

        /** How long the TV may say nothing before the wait is counted as lost; it says something at least every half minute. */
        private const val POLL_SILENCE_MS = 90_000L
        private const val RETRY_MS = 1_000L
        private const val GIVE_UP_AFTER = 8
        private const val FRESH_LINK_AFTER = 3

        /** A jump the TV is asked for only when it is this far from where the phone wants it. */
        private const val SEEK_SLACK_MS = 3_000L

        /** How many videos are lined up on the TV at once. */
        private const val QUEUE_KEPT = 50

        private fun backoff(failures: Int): Long = (1_000L shl (failures - 1).coerceIn(0, 5)).coerceAtMost(30_000L)

        private fun seconds(ms: Long): String = (ms.coerceAtLeast(0) / 1000.0).toString()
    }
}

/** The state codes the TV's player reports. */
private const val STARTING = -1
private const val ENDED = 0
private const val PLAYING = 1
private const val PAUSED = 2
private const val BUFFERING = 3
private const val CUED = 5

/** This state with what the TV said in [data] at [at]: where it is, how long the video is, and whether it plays. */
internal fun CastState.told(data: JsonObject, at: Long): CastState {
    var next = this
    data.str("currentTime")?.toDoubleOrNull()?.let { next = next.copy(positionMs = (it * 1000).toLong(), saidAtMs = at) }
    data.str("duration")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { next = next.copy(durationMs = (it * 1000).toLong()) }
    data.str("loadedTime")?.toDoubleOrNull()?.let { next = next.copy(bufferedMs = (it * 1000).toLong()) }
    val code = data.str("state")?.toIntOrNull() ?: return next
    return when (code) {
        PLAYING -> next.copy(playing = true, loading = false, ended = false)
        PAUSED, CUED -> next.copy(playing = false, loading = false, ended = false)
        STARTING, BUFFERING -> next.copy(playing = true, loading = true, ended = false)
        ENDED -> next.copy(playing = false, loading = false, ended = true)
        // Anything else, such as an advert playing before the video.
        else -> next.copy(loading = true)
    }
}
