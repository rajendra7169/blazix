package com.blazify.video.core.together

import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.platformEngine
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Watching together: one person hosts a room and everyone in it watches the same video at the same
 * moment, the host choosing what plays, playing, pausing and moving through it. It talks to the
 * watch-together server over a web socket, in its protocol buffers, and keeps the room as it
 * stands: who is in it, who asks to come in, and where the video is. What each player does with
 * that is worked out by [TogetherRules], so both platforms follow the room alike.
 */
class WatchTogether internal constructor(
    engine: HttpClientEngine,
    private val server: String = SERVER,
    private val agent: String = AGENT,
    private val clock: () -> Long = ::wallClock,
) {
    /** One on the platform's own connection, for the apps. */
    constructor() : this(platformEngine())

    private val client = HttpClient(engine) {
        install(WebSockets) { pingIntervalMillis = SOCKET_PING_MS }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow<TogetherState>(TogetherState.Idle)
    private val _playback = MutableStateFlow(RoomPlayback.nothing)
    private val _asking = MutableStateFlow<List<TogetherMember>>(emptyList())

    /** Where watching together stands. */
    val state: StateFlow<TogetherState> = _state.asStateFlow()

    /** Where the room's video is. */
    val playback: StateFlow<RoomPlayback> = _playback.asStateFlow()

    /** People asking the host to let them in, for the host to answer. */
    val asking: StateFlow<List<TogetherMember>> = _asking.asStateFlow()

    private var waiting = Channel<ByteArray>(Channel.UNLIMITED)
    private var connection: Job? = null
    private var name = ""
    private var session: String? = null
    private var offsetMs = 0L
    private var pingSequence = 0L

    /** The time now on the server's clock, as the pings have measured the difference. */
    fun serverNow(): Long = clock() + offsetMs

    /** Starts a room with this person as its host, shown to others as [name]. */
    fun create(name: String) = open(name) { send("create_room", WireWriter().string(1, name)) }

    /** Asks to come into the room [code], shown to its host as [name]. */
    fun join(code: String, name: String) {
        val room = TogetherRules.tidyCode(code)
        open(name) {
            _state.value = TogetherState.Asking(room)
            send("join_room", WireWriter().string(1, room).string(2, name))
        }
    }

    /** Leaves the room, or stops asking to come in. */
    fun leave() {
        if (_state.value is TogetherState.InRoom) send("leave_room", null)
        close(TogetherState.Idle)
    }

    /** As the host, lets [userId] into the room. */
    fun letIn(userId: String) {
        send("approve_join", WireWriter().string(1, userId))
        _asking.value = _asking.value.filter { it.id != userId }
    }

    /** As the host, turns [userId] away. */
    fun turnAway(userId: String) {
        send("reject_join", WireWriter().string(1, userId).string(2, "The host didn't let you in"))
        _asking.value = _asking.value.filter { it.id != userId }
    }

    /** As the host, takes [userId] out of the room. */
    fun remove(userId: String) = send("kick_user", WireWriter().string(1, userId).string(2, "The host took you out of the room"))

    /** As the host, hands choosing what plays to [userId]. */
    fun makeHost(userId: String) = send("transfer_host", WireWriter().string(1, userId))

    /** As the host, plays [video] for everyone, from its start. */
    fun share(video: TogetherVideo) {
        _playback.value = RoomPlayback(video, playing = false, positionMs = 0, atServerMs = serverNow(), revision = _playback.value.revision)
        action("change_track") { it.string(2, video.id).message(4, video.wire()) }
    }

    /** As the host, plays from [positionMs]. */
    fun play(positionMs: Long) {
        _playback.value = _playback.value.copy(playing = true, positionMs = positionMs, atServerMs = serverNow())
        action("play") { it.string(2, _playback.value.video?.id.orEmpty()).long(3, positionMs) }
    }

    /** As the host, pauses at [positionMs]. */
    fun pause(positionMs: Long) {
        _playback.value = _playback.value.copy(playing = false, positionMs = positionMs, atServerMs = serverNow())
        action("pause") { it.string(2, _playback.value.video?.id.orEmpty()).long(3, positionMs) }
    }

    /** As the host, moves everyone to [positionMs]. */
    fun seek(positionMs: Long) {
        _playback.value = _playback.value.copy(positionMs = positionMs, atServerMs = serverNow())
        action("seek") { it.string(2, _playback.value.video?.id.orEmpty()).long(3, positionMs) }
    }

    /** As a guest, says the video [videoId] is open and ready, so the room can go on. */
    fun ready(videoId: String) = send("buffer_ready", WireWriter().string(1, videoId))

    /** Asks the server where the room is, as after coming back to the app. */
    fun askWhereItIs() {
        if (_state.value is TogetherState.InRoom) send("request_sync", null)
    }

    /**
     * Calls [onChange] with the state, the room's video and who is asking to come in, now and on
     * every change, until the returned handle is closed. For the iPhone app; calls come off the main thread.
     */
    fun watch(onChange: (TogetherState, RoomPlayback, List<TogetherMember>) -> Unit): AutoCloseable {
        val job = scope.launch { combine(state, playback, asking) { s, p, a -> Triple(s, p, a) }.collect { (s, p, a) -> onChange(s, p, a) } }
        return AutoCloseable { job.cancel() }
    }

    private fun action(name: String, fields: (WireWriter) -> WireWriter) {
        val payload = fields(WireWriter().string(1, name)).long(11, serverNow())
        send("playback_action", payload)
    }

    private fun send(type: String, payload: WireWriter?) {
        waiting.trySend(envelope(type, payload))
    }

    /** Opens a connection, unless one is open, then runs [start] once the server knows what this app speaks. */
    private fun open(name: String, start: () -> Unit) {
        this.name = name.trim().ifBlank { "Someone" }
        connection?.cancel()
        waiting = Channel(Channel.UNLIMITED)
        session = null
        _playback.value = RoomPlayback.nothing
        _asking.value = emptyList()
        _state.value = TogetherState.Connecting
        // The first word to the server says what this app speaks: protocol buffers, never squeezed.
        send("client_capabilities", WireWriter().bool(1, true).bool(2, false).string(3, CLIENT_VERSION))
        start()
        connection = scope.launch { stayConnected() }
    }

    private fun close(to: TogetherState) {
        connection?.cancel()
        connection = null
        session = null
        _state.value = to
        _playback.value = RoomPlayback.nothing
        _asking.value = emptyList()
    }

    /** Keeps the connection up while in a room, coming back into the room after a drop with the session kept. */
    private suspend fun stayConnected() {
        var wait = RETRY_FIRST_MS
        while (scope.isActive) {
            val ended = runCatching { connectOnce() }.exceptionOrNull()
            val now = _state.value
            if (now is TogetherState.Ended || now is TogetherState.Idle) return
            val token = session
            if (token == null) {
                close(TogetherState.Ended(if (ended != null) "Couldn't reach the watch-together server" else "The room closed"))
                return
            }
            Diagnostics.info("together", "connection dropped, coming back in ${wait / 1000} s")
            delay(wait)
            wait = (wait * 2).coerceAtMost(RETRY_MOST_MS)
            waiting = Channel(Channel.UNLIMITED)
            send("client_capabilities", WireWriter().bool(1, true).bool(2, false).string(3, CLIENT_VERSION))
            send("reconnect", WireWriter().string(1, token))
        }
    }

    private suspend fun connectOnce() {
        client.webSocket(server, request = { header(HttpHeaders.UserAgent, agent) }) {
            val writer = launch { for (bytes in waiting) send(Frame.Binary(true, bytes)) }
            val pinger = launch {
                while (isActive) {
                    waiting.trySend(envelope("ping", WireWriter().long(1, clock()).long(2, ++pingSequence)))
                    delay(CLOCK_PING_MS)
                }
            }
            try {
                for (frame in incoming) {
                    if (frame is Frame.Binary) receive(frame.readBytes())
                }
            } finally {
                writer.cancel()
                pinger.cancel()
            }
        }
    }

    private fun receive(bytes: ByteArray) {
        val envelope = WireReader(bytes)
        // Squeezed payloads are never asked for; one that comes anyway is skipped rather than misread.
        if (envelope.bool(3)) return
        val type = envelope.string(1)
        val p = WireReader(envelope.bytes(2))
        when (type) {
            "room_created" -> {
                session = p.string(3)
                val me = p.string(2)
                _state.value = TogetherState.InRoom(p.string(1), me, me, listOf(TogetherMember(me, name, isHost = true, connected = true)))
                Diagnostics.info("together", "room started")
            }
            "join_request" -> {
                val asker = TogetherMember(p.string(1), p.string(2), isHost = false, connected = true)
                _asking.value = _asking.value.filter { it.id != asker.id } + asker
            }
            "join_approved" -> {
                session = p.string(3)
                enter(p.string(1), p.string(2), p.message(4))
                Diagnostics.info("together", "let into a room")
            }
            "reconnected" -> enter(p.string(1), p.string(2), p.message(3))
            "join_rejected" -> close(TogetherState.Ended(p.string(1).ifBlank { "The host didn't let you in" }))
            "kicked" -> close(TogetherState.Ended(p.string(1).ifBlank { "The host took you out of the room" }))
            "user_joined", "user_reconnected" -> members { list ->
                list.filter { it.id != p.string(1) } + TogetherMember(p.string(1), p.string(2), isHost = false, connected = true)
            }
            "user_left" -> members { list -> list.filter { it.id != p.string(1) } }
            "user_disconnected" -> members { list -> list.map { if (it.id == p.string(1)) it.copy(connected = false) else it } }
            "host_changed" -> {
                val room = _state.value as? TogetherState.InRoom ?: return
                val host = p.string(1)
                _state.value = room.copy(hostId = host, members = room.members.map { it.copy(isHost = it.id == host) })
            }
            "sync_playback" -> followAction(p)
            "sync_state" -> _playback.value = RoomPlayback(
                video = p.message(1)?.video(),
                playing = p.bool(2),
                positionMs = p.long(3),
                atServerMs = p.long(4),
                revision = p.long(7),
            )
            "pong" -> {
                // The server sends back when the ping left, so the round trip needs nothing kept here.
                val sent = p.long(1)
                val back = clock()
                // The server's clock, against the middle of the ping's round trip.
                val serverMiddle = (p.long(2) + p.long(3)) / 2
                if (back - sent < PING_TRUSTED_MS) offsetMs = serverMiddle - (sent + back) / 2
            }
            "error" -> {
                val code = p.string(1)
                Diagnostics.warn("together", "the server said $code")
                if (code in ROOM_GONE) close(TogetherState.Ended(roomGoneWords(code)))
                // A video the server wouldn't take is forgotten here too, so the host's player shares it again.
                if (code in VIDEO_REFUSED) _playback.value = RoomPlayback.nothing
            }
        }
    }

    private fun enter(code: String, me: String, state: WireReader?) {
        val users = state?.messages(3).orEmpty().map { TogetherMember(it.string(1), it.string(2), it.bool(3), it.bool(4)) }
        val host = state?.string(2).orEmpty().ifBlank { users.firstOrNull { it.isHost }?.id.orEmpty() }
        _state.value = TogetherState.InRoom(code, me, host, users.ifEmpty { listOf(TogetherMember(me, name, isHost = host == me, connected = true)) })
        if (state != null) {
            _playback.value = RoomPlayback(
                video = state.message(4)?.video(),
                playing = state.bool(5),
                positionMs = state.long(6),
                atServerMs = state.long(7),
                revision = state.long(10),
            )
        }
    }

    private fun members(change: (List<TogetherMember>) -> List<TogetherMember>) {
        val room = _state.value as? TogetherState.InRoom ?: return
        _state.value = room.copy(members = change(room.members))
    }

    /** What the host did, as the server passes it on: the room's video moved to match. */
    private fun followAction(p: WireReader) {
        val at = p.long(9)
        val now = _playback.value
        _playback.value = when (p.string(1)) {
            "change_track" -> RoomPlayback(p.message(4)?.video(), playing = false, positionMs = 0, atServerMs = at, revision = p.long(10))
            "play" -> now.copy(playing = true, positionMs = p.long(3), atServerMs = at, revision = p.long(10))
            "pause" -> now.copy(playing = false, positionMs = p.long(3), atServerMs = at, revision = p.long(10))
            "seek" -> now.copy(positionMs = p.long(3), atServerMs = at, revision = p.long(10))
            else -> return
        }
    }

    private companion object {
        /** The watch-together server, shared with Blazify. */
        const val SERVER = "wss://blazify-together.onrender.com/ws"

        /** The name this app gives the server, one it lets host rooms. */
        const val AGENT = "com.blazify.music"

        const val CLIENT_VERSION = "blazix-1"
        const val SOCKET_PING_MS = 20_000L
        const val CLOCK_PING_MS = 15_000L
        const val PING_TRUSTED_MS = 3_000L
        const val RETRY_FIRST_MS = 2_000L
        const val RETRY_MOST_MS = 30_000L

        /** What the server says when the video shared didn't reach the room. */
        val VIDEO_REFUSED = setOf("invalid_track_info", "missing_track_info", "no_track")

        /** What the server says when the room can't be come back to. */
        val ROOM_GONE = setOf(
            "room_not_found", "room_invalid", "room_full", "room_limit_reached", "session_expired", "session_not_found",
            "invalid_room_code", "host_not_allowed", "too_many_pending", "server_error",
        )

        fun roomGoneWords(code: String) = when (code) {
            "room_not_found", "invalid_room_code" -> "There's no room with that code"
            "room_full" -> "That room is full"
            "room_limit_reached", "server_error" -> "The watch-together server is busy; try again in a little while"
            "host_not_allowed" -> "This app can't start rooms on that server"
            "too_many_pending" -> "Too many people are asking to come in; try again in a little while"
            else -> "The room has ended"
        }
    }
}

/** A message ready to send: its type and what it carries. */
internal fun envelope(type: String, payload: WireWriter?): ByteArray =
    WireWriter().string(1, type).apply { payload?.let { bytes(2, it.toBytes()) } }.toBytes()

internal fun TogetherVideo.wire(): WireWriter =
    WireWriter().string(1, id).string(2, title).string(3, channel).long(5, durationMs).string(6, picture)

internal fun WireReader.video(): TogetherVideo? =
    string(1).takeIf { it.isNotBlank() }?.let { TogetherVideo(it, string(2), string(3), long(5), string(6)) }

@OptIn(ExperimentalTime::class)
private fun wallClock(): Long = Clock.System.now().toEpochMilliseconds()
