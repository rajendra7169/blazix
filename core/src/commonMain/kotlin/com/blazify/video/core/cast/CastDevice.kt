package com.blazify.video.core.cast

import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The platform's secure connection to a cast device: bytes go out with [send], and what comes back goes to its listener. */
interface CastSocket {
    fun send(bytes: ByteArray)

    fun close()
}

/** Told what a [CastSocket] receives, and when it closes. */
interface CastSocketListener {
    fun received(bytes: ByteArray)

    fun closed()
}

/**
 * Opens [CastSocket]s to cast devices. Each platform gives one. It must accept the device's own
 * certificate, because cast devices have none that a public authority signed.
 */
fun interface CastSockets {
    /** Opens a connection to the cast device at [address] and [port], or gives null when it can't. */
    fun open(address: String, port: Int, listener: CastSocketListener): CastSocket?
}

/** An app running on a cast device, and its address there for messages. */
internal data class CastApp(val appId: String, val sessionId: String, val transportId: String)

/**
 * A connection to a cast device, a Chromecast, a TV with one built in, or a speaker, in the
 * protocol those devices speak: JSON messages in named channels over a secure socket. It starts apps
 * on the device, the service's own TV app or the plain media player, and sets the device's loudness.
 */
internal class CastDevice(
    private val address: String,
    private val port: Int,
    private val sockets: CastSockets,
    private val scope: CoroutineScope,
) : CastSocketListener {

    class Heard(val namespace: String, val source: String, val json: JsonObject)

    private var socket: CastSocket? = null
    private val framer = CastFramer()
    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)

    // Everything sent goes out in order from one place off the main thread, as sockets block.
    private val outbox = Channel<ByteArray>(Channel.UNLIMITED)
    private val requestIds = MutableStateFlow(0)
    private val jobs = mutableListOf<Job>()

    /** Everything the device says, as it says it. */
    val heard = MutableSharedFlow<Heard>(extraBufferCapacity = 64)

    private val volumeNow = MutableStateFlow<Pair<Float, Boolean>?>(null)

    /** The device's own loudness, 0 to 1, and whether it is muted, once it has said. */
    val volume: StateFlow<Pair<Float, Boolean>?> = volumeNow.asStateFlow()

    private val closedNow = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = closedNow.asStateFlow()

    /** Connects and asks how the device is; false when it can't be reached. */
    suspend fun connect(): Boolean {
        val opened = withContext(Dispatchers.IO) {
            try {
                sockets.open(address, port, this@CastDevice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } ?: return false
        socket = opened
        jobs += scope.launch { for (bytes in inbox) framer.feed(bytes).forEach { take(it) } }
        jobs += scope.launch(Dispatchers.IO) {
            for (bytes in outbox) {
                try {
                    opened.send(bytes)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    closed()
                }
            }
        }
        send(CONNECTION, RECEIVER, CONNECT)
        jobs += scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                send(HEARTBEAT, RECEIVER, PING)
            }
        }
        val status = request(RECEIVER_NAMESPACE, RECEIVER, buildJsonObject { put("type", "GET_STATUS") })
        if (status == null) {
            close()
            return false
        }
        return true
    }

    override fun received(bytes: ByteArray) {
        inbox.trySend(bytes)
    }

    override fun closed() {
        closedNow.value = true
        inbox.close()
    }

    /** Starts the app [appId] on the device, or finds it already running, and connects to it; null when the device refuses. */
    suspend fun launch(appId: String): CastApp? {
        val running = withTimeoutOrNull(REQUEST_MS) {
            heard.onSubscription { send(RECEIVER_NAMESPACE, RECEIVER, withId(buildJsonObject { put("type", "GET_STATUS") })) }
                .first { it.json.str("type") == "RECEIVER_STATUS" }
        }?.json?.obj("status")?.let { appIn(it, appId) }
        val app = running ?: withTimeoutOrNull(LAUNCH_MS) {
            heard.onSubscription { send(RECEIVER_NAMESPACE, RECEIVER, withId(buildJsonObject { put("type", "LAUNCH"); put("appId", appId) })) }
                .first { heard ->
                    val type = heard.json.str("type")
                    type == "LAUNCH_ERROR" || (type == "RECEIVER_STATUS" && heard.json.obj("status")?.let { appIn(it, appId) } != null)
                }
        }?.json?.obj("status")?.let { appIn(it, appId) } ?: return null
        send(CONNECTION, app.transportId, CONNECT)
        return app
    }

    /** The service's TV app on the device, started when it isn't running, and its screen id for the TV link. */
    suspend fun youTubeScreenId(): String? {
        val app = launch(YOUTUBE_APP) ?: return null
        // The app takes a moment after starting before it answers, so it is asked a few times.
        repeat(SCREEN_ASKS) {
            val answer = withTimeoutOrNull(SCREEN_WAIT_MS) {
                heard.onSubscription { send(MDX, app.transportId, buildJsonObject { put("type", "getMdxSessionStatus") }.toString()) }
                    .first { it.namespace == MDX && it.json.str("type") == "mdxSessionStatus" }
            }
            answer?.json?.obj("data")?.str("screenId")?.let { return it }
        }
        return null
    }

    /** Sends [body] with a request number and waits for the answer with the same number. */
    suspend fun request(namespace: String, destination: String, body: JsonObject, timeoutMs: Long = REQUEST_MS): JsonObject? {
        val id = requestIds.updateAndGet { it + 1 }
        val message = JsonObject(body + ("requestId" to JsonPrimitive(id))).toString()
        return withTimeoutOrNull(timeoutMs) {
            heard.onSubscription { send(namespace, destination, message) }
                .first { (it.json["requestId"] as? JsonPrimitive)?.content == id.toString() }
        }?.json
    }

    /** Sends [body] with a request number, without waiting for the answer. */
    fun tell(namespace: String, destination: String, body: JsonObject) = send(namespace, destination, withId(body))

    fun setVolume(level: Float) = tell(
        RECEIVER_NAMESPACE, RECEIVER,
        buildJsonObject {
            put("type", "SET_VOLUME")
            putJsonObject("volume") { put("level", level.coerceIn(0f, 1f).toDouble()) }
        },
    )

    fun setMuted(muted: Boolean) = tell(
        RECEIVER_NAMESPACE, RECEIVER,
        buildJsonObject {
            put("type", "SET_VOLUME")
            putJsonObject("volume") { put("muted", muted) }
        },
    )

    /** Stops [app] on the device, back to its own screen. */
    fun stop(app: CastApp) = tell(RECEIVER_NAMESPACE, RECEIVER, buildJsonObject { put("type", "STOP"); put("sessionId", app.sessionId) })

    fun close() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        runCatching { socket?.close() }
        socket = null
        closedNow.value = true
    }

    private fun withId(body: JsonObject): String =
        JsonObject(body + ("requestId" to JsonPrimitive(requestIds.updateAndGet { it + 1 }))).toString()

    private fun send(namespace: String, destination: String, payload: String) {
        if (socket == null) return
        outbox.trySend(CastWire.encode(CastMessage(SENDER, destination, namespace, payload)))
    }

    private fun take(message: CastMessage) {
        val json = runCatching { EngineJson.parseToJsonElement(message.payload) }.getOrNull() as? JsonObject ?: return
        when (message.namespace) {
            HEARTBEAT -> if (json.str("type") == "PING") send(HEARTBEAT, message.source, PONG)
            CONNECTION -> if (json.str("type") == "CLOSE" && message.source == RECEIVER) closed()
            RECEIVER_NAMESPACE -> json.obj("status")?.obj("volume")?.let { volume ->
                val level = (volume["level"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: volumeNow.value?.first ?: 1f
                val muted = (volume["muted"] as? JsonPrimitive)?.booleanOrNull ?: volumeNow.value?.second ?: false
                volumeNow.value = level to muted
            }
        }
        heard.tryEmit(Heard(message.namespace, message.source, json))
    }

    private fun appIn(status: JsonObject, appId: String): CastApp? {
        val app = status.arr("applications")?.firstOrNull { it.str("appId") == appId } ?: return null
        return CastApp(appId, app.str("sessionId") ?: return null, app.str("transportId") ?: return null)
    }

    companion object {
        const val SENDER = "sender-0"
        const val RECEIVER = "receiver-0"
        const val CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        const val HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        const val RECEIVER_NAMESPACE = "urn:x-cast:com.google.cast.receiver"
        const val MEDIA = "urn:x-cast:com.google.cast.media"
        const val MDX = "urn:x-cast:com.google.youtube.mdx"

        /** The service's own TV app on cast devices. */
        const val YOUTUBE_APP = "233637DE"

        /** The plain media player every cast device has, for sound sent as a link. */
        const val MEDIA_PLAYER_APP = "CC1AD845"

        private const val CONNECT = """{"type":"CONNECT"}"""
        private const val PING = """{"type":"PING"}"""
        private const val PONG = """{"type":"PONG"}"""
        private const val HEARTBEAT_MS = 5_000L
        private const val REQUEST_MS = 8_000L
        private const val LAUNCH_MS = 25_000L
        private const val SCREEN_ASKS = 4
        private const val SCREEN_WAIT_MS = 4_000L
    }
}

/** A link to a video's sound that a speaker can play by itself. */
data class CastAudio(val url: String, val mimeType: String)

/**
 * Plays to a speaker, or any cast device without the service's app, through the plain media player
 * every cast device has: the phone finds the video's sound and hands the speaker its link, which the
 * speaker fetches itself. The phone keeps the queue and sends each next song.
 */
internal class SpeakerRemote(
    private val device: CastDevice,
    private val findAudio: suspend (String) -> CastAudio?,
    private val now: () -> Long,
    private val scope: CoroutineScope,
) : CastRemote {

    private val playingNow = MutableStateFlow(CastState())
    override val state: StateFlow<CastState> = playingNow.asStateFlow()

    private val linkNow = MutableStateFlow(CastLink.Connecting)
    override val link: StateFlow<CastLink> = linkNow.asStateFlow()

    /** Why the last song couldn't be played there, for the person. */
    val problem = MutableStateFlow<String?>(null)

    private var app: CastApp? = null
    private var mediaSession: Long? = null
    private var loading: Job? = null
    private val jobs = mutableListOf<Job>()

    override suspend fun open(): Boolean {
        if (!device.connect()) return false.also { linkNow.value = CastLink.Gone }
        app = device.launch(CastDevice.MEDIA_PLAYER_APP) ?: return false.also {
            device.close()
            linkNow.value = CastLink.Gone
        }
        jobs += scope.launch {
            device.heard.collect { heard ->
                if (heard.namespace == CastDevice.MEDIA && heard.json.str("type") == "MEDIA_STATUS") mediaStatus(heard.json)
            }
        }
        jobs += scope.launch {
            device.volume.collect { volume ->
                if (volume != null) playingNow.value = playingNow.value.copy(volume = (volume.first * 100).toInt(), muted = volume.second)
            }
        }
        jobs += scope.launch {
            device.closed.first { it }
            linkNow.value = CastLink.Gone
        }
        linkNow.value = CastLink.Connected
        return true
    }

    override fun play(video: CastVideo, startSeconds: Long, queue: List<String>) {
        if (playingNow.value.videoId == video.id && mediaSession != null) {
            if (!playingNow.value.playing) resume()
            return
        }
        problem.value = null
        playingNow.value = playingNow.value.copy(
            videoId = video.id, playing = true, loading = true, ended = false, positionMs = startSeconds * 1000, durationMs = 0, saidAtMs = now(),
        )
        loading?.cancel()
        loading = scope.launch {
            val target = app ?: return@launch
            val audio = findAudio(video.id)
            if (audio == null) {
                problem.value = "This one couldn't be sent to the speaker."
                playingNow.value = playingNow.value.copy(playing = false, loading = false)
                return@launch
            }
            val answer = device.request(
                CastDevice.MEDIA, target.transportId,
                buildJsonObject {
                    put("type", "LOAD")
                    put("autoplay", true)
                    put("currentTime", startSeconds.toDouble())
                    putJsonObject("media") {
                        put("contentId", audio.url)
                        put("contentUrl", audio.url)
                        put("streamType", "BUFFERED")
                        put("contentType", audio.mimeType)
                        putJsonObject("metadata") {
                            put("metadataType", MUSIC_TRACK)
                            put("title", video.title)
                            video.channel?.let { put("artist", it) }
                            video.artwork?.let { picture ->
                                put("images", kotlinx.serialization.json.buildJsonArray { add(buildJsonObject { put("url", picture) }) })
                            }
                        }
                    }
                },
                LOAD_MS,
            )
            if (answer == null || answer.str("type") == "LOAD_FAILED" || answer.str("type") == "LOAD_CANCELLED") {
                problem.value = "The speaker couldn't play this one."
                playingNow.value = playingNow.value.copy(playing = false, loading = false)
                return@launch
            }
            mediaStatus(answer)
        }
    }

    override fun resume() = control("PLAY") { playingNow.value = playingNow.value.copy(playing = true, positionMs = playingNow.value.positionAt(now()), saidAtMs = now()) }

    override fun pause() = control("PAUSE") { playingNow.value = playingNow.value.copy(playing = false, positionMs = playingNow.value.positionAt(now()), saidAtMs = now()) }

    override fun seekTo(positionMs: Long) {
        val session = mediaSession ?: return
        val target = app ?: return
        playingNow.value = playingNow.value.copy(positionMs = positionMs.coerceAtLeast(0), saidAtMs = now(), ended = false)
        device.tell(
            CastDevice.MEDIA, target.transportId,
            buildJsonObject {
                put("type", "SEEK")
                put("mediaSessionId", session)
                put("currentTime", positionMs.coerceAtLeast(0) / 1000.0)
            },
        )
    }

    override fun setVolume(level: Int) {
        playingNow.value = playingNow.value.copy(volume = level.coerceIn(0, 100), muted = false)
        device.setVolume(level.coerceIn(0, 100) / 100f)
    }

    override fun setMuted(muted: Boolean) {
        playingNow.value = playingNow.value.copy(muted = muted)
        device.setMuted(muted)
    }

    override fun setSpeed(speed: Float) {
        val session = mediaSession ?: return
        val target = app ?: return
        playingNow.value = playingNow.value.copy(speed = speed, positionMs = playingNow.value.positionAt(now()), saidAtMs = now())
        device.tell(CastDevice.MEDIA, target.transportId, buildJsonObject { put("type", "SET_PLAYBACK_RATE"); put("mediaSessionId", session); put("playbackRate", speed.toDouble()) })
    }

    // The phone keeps the queue for a speaker and sends each song in turn.
    override fun setAutoplay(on: Boolean) = Unit

    override fun addToQueue(videoId: String) = Unit

    override fun stopVideo() = control("STOP") { playingNow.value = playingNow.value.copy(playing = false, loading = false) }

    override fun close(stopPlaying: Boolean) {
        loading?.cancel()
        jobs.forEach { it.cancel() }
        if (stopPlaying) app?.let(device::stop)
        device.close()
        linkNow.value = CastLink.Gone
    }

    private fun control(type: String, change: () -> Unit) {
        val session = mediaSession ?: return
        val target = app ?: return
        change()
        device.tell(CastDevice.MEDIA, target.transportId, buildJsonObject { put("type", type); put("mediaSessionId", session) })
    }

    private fun mediaStatus(json: JsonObject) {
        val status = json.arr("status")?.firstOrNull() as? JsonObject ?: return
        status["mediaSessionId"]?.jsonPrimitive?.content?.toLongOrNull()?.let { mediaSession = it }
        val position = (status["currentTime"] as? JsonPrimitive)?.doubleOrNull
        val duration = (status.obj("media")?.get("duration") as? JsonPrimitive)?.doubleOrNull
        var next = playingNow.value
        if (position != null) next = next.copy(positionMs = (position * 1000).toLong(), saidAtMs = now())
        if (duration != null && duration > 0) next = next.copy(durationMs = (duration * 1000).toLong())
        next = when (status.str("playerState")) {
            "PLAYING" -> next.copy(playing = true, loading = false, ended = false)
            "PAUSED" -> next.copy(playing = false, loading = false, ended = false)
            "BUFFERING", "LOADING" -> next.copy(playing = true, loading = true, ended = false)
            "IDLE" -> when (status.str("idleReason")) {
                "FINISHED" -> next.copy(playing = false, loading = false, ended = true)
                "ERROR" -> next.copy(playing = false, loading = false).also { problem.value = "The speaker couldn't play this one." }
                else -> next.copy(playing = false, loading = false)
            }
            else -> next
        }
        playingNow.value = next
    }

    private companion object {
        /** The kind of description a song gets on the device's screen and in its app. */
        const val MUSIC_TRACK = 3
        const val LOAD_MS = 25_000L
    }
}
