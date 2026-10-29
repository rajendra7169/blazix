package com.blazify.video.desktop

import androidx.compose.runtime.snapshotFlow
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.desktop.signin.AppFolder
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.play.Playback
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What plays, shown to friends on Discord as the status under the person's name: the video's title and channel,
 * its picture, and how far along it is, the way a game shows itself there. It talks to the Discord app on this
 * computer, so nothing goes anywhere while Discord isn't running, and it stays off until the person turns it on.
 * Incognito keeps it empty.
 */
internal class DiscordStatus(
    private val navigator: Navigator,
    private val playback: Playback,
    private val preferences: PreferencesStore,
    private val scope: CoroutineScope,
) {
    private val memory = WindowMemory(File(AppFolder.dir, "discord.properties"))
    private val turnedOn = MutableStateFlow(memory.flag(ON) == true)
    private var running: Job? = null

    /** Whether the person wants it, as Settings shows. */
    val on: StateFlow<Boolean> = turnedOn

    fun set(on: Boolean) {
        memory.keep(mapOf(ON to on))
        turnedOn.value = on
        if (on) start() else stop()
    }

    fun start() {
        if (!turnedOn.value || running?.isActive == true) return
        running = scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { connect()?.use { link -> keepTelling(link) } }
                // Discord isn't running, or it closed: looked for again a little later.
                delay(LOOK_AGAIN_MS)
            }
        }
    }

    fun stop() {
        running?.cancel()
        running = null
    }

    /** What the status says now; null when it should be empty. */
    private data class Shown(val id: String, val title: String, val channel: String?, val paused: Boolean, val live: Boolean, val startedAt: Long?, val endsAt: Long?)

    private suspend fun keepTelling(link: Link) {
        val pid = ProcessHandle.current().pid()
        // Answers Discord's pings and notices it closing, while the status is told below.
        val listening = scope.launch(Dispatchers.IO) {
            runCatching {
                while (isActive) {
                    val (op, body) = link.receive()
                    when (op) {
                        PING -> link.send(PONG, body)
                        CLOSE -> break
                    }
                }
            }
            link.close()
        }
        try {
            val states = combine(playback.state, snapshotFlow { navigator.player.video }, preferences.preferences) { state, video, prefs ->
                if (video == null || prefs.incognito || state.id != null && state.id != video.id.value) return@combine null
                val title = video.title.ifBlank { state.title.orEmpty() }
                if (title.isBlank()) return@combine null
                // When it would have started and when it ends, counted from now, so Discord moves the time on by itself.
                val now = System.currentTimeMillis()
                val timed = state.playing && !state.live && state.durationMs > 0
                val startedAt = if (timed) now - state.positionMs else null
                Shown(video.id.value, title, video.channelName ?: state.channelName, !state.playing && !state.loading, state.live, startedAt, startedAt?.plus(state.durationMs))
            }
            // Told again when what shows changes, or when the time is out by more than a few seconds, as after a jump.
            states.distinctUntilChanged { was, now -> was?.copy(startedAt = null, endsAt = null) == now?.copy(startedAt = null, endsAt = null) && near(was?.startedAt, now?.startedAt) }
                .conflate()
                .collect { shown ->
                    if (!listening.isActive) throw EOFException()
                    link.send(FRAME, setActivity(pid, shown).toString())
                    // Discord takes five changes in twenty seconds at most.
                    delay(MIN_GAP_MS)
                }
        } finally {
            listening.cancel()
            link.close()
        }
    }

    private fun near(a: Long?, b: Long?): Boolean = a == b || a != null && b != null && kotlin.math.abs(a - b) < OUT_BY_MS

    private fun setActivity(pid: Long, shown: Shown?): JsonObject = buildJsonObject {
        put("cmd", "SET_ACTIVITY")
        put("nonce", UUID.randomUUID().toString())
        putJsonObject("args") {
            put("pid", pid)
            if (shown == null) {
                put("activity", JsonNull)
                return@putJsonObject
            }
            putJsonObject("activity") {
                put("type", WATCHING)
                put("details", fit(shown.title))
                put("state", fit(listOfNotNull(if (shown.live) "Live" else if (shown.paused) "Paused" else null, shown.channel).joinToString(" · ").ifBlank { "Blazix" }))
                if (shown.startedAt != null && shown.endsAt != null) putJsonObject("timestamps") {
                    put("start", shown.startedAt)
                    put("end", shown.endsAt)
                }
                putJsonObject("assets") {
                    put("large_image", "https://i.ytimg.com/vi/${shown.id}/hqdefault.jpg")
                    put("large_text", fit(shown.title))
                }
                putJsonArray("buttons") {
                    addJsonObject {
                        put("label", "Watch this video")
                        put("url", "https://www.youtube.com/watch?v=${shown.id}")
                    }
                }
            }
        }
    }

    /** Discord takes between 2 and 128 characters in each line. */
    private fun fit(text: String): String = text.trim().let { if (it.length > MAX_TEXT) it.take(MAX_TEXT - 1) + "…" else it.padEnd(2) }

    /** Finds the Discord app on this computer and says hello; null when it isn't running or wouldn't answer. */
    private fun connect(): Link? {
        for (link in candidates()) {
            val answered = runCatching {
                link.send(HANDSHAKE, buildJsonObject { put("v", 1); put("client_id", APP_ID) }.toString())
                link.receive().first == FRAME
            }.getOrDefault(false)
            if (answered) return link
            link.close()
        }
        return null
    }

    /** Every place Discord may listen, tried in turn: its own install, Flatpak and Snap on Linux, a pipe on Windows. */
    private fun candidates(): Sequence<Link> = sequence {
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")
        for (n in 0..9) {
            if (windows) {
                runCatching { PipeLink(RandomAccessFile("\\\\.\\pipe\\discord-ipc-$n", "rw")) }.getOrNull()?.let { yield(it) }
                continue
            }
            val roots = listOfNotNull(System.getenv("XDG_RUNTIME_DIR"), System.getenv("TMPDIR"), "/tmp")
            val places = roots.flatMap { root -> listOf("", "app/com.discordapp.Discord/", "snap.discord/", ".flatpak/dev.vencord.Vesktop/xdg-run/").map { File(root, "${it}discord-ipc-$n") } }
            for (file in places.distinct()) {
                if (!file.exists()) continue
                runCatching {
                    SocketChannel.open(StandardProtocolFamily.UNIX).apply { connect(UnixDomainSocketAddress.of(file.toPath())) }
                }.getOrNull()?.let { yield(SocketLink(it)) }
            }
        }
    }

    /** One way of talking to Discord: frames of an operation and a JSON body, each with its length first. */
    private abstract class Link : Closeable {
        protected abstract val input: InputStream
        protected abstract val output: OutputStream

        @Synchronized
        fun send(op: Int, body: String) {
            val bytes = body.encodeToByteArray()
            val head = ByteBuffer.allocate(HEAD_BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(bytes.size).array()
            output.write(head + bytes)
            output.flush()
        }

        fun receive(): Pair<Int, String> {
            val head = ByteBuffer.wrap(read(HEAD_BYTES)).order(ByteOrder.LITTLE_ENDIAN)
            val op = head.int
            val length = head.int
            if (length !in 0..MAX_FRAME) throw EOFException()
            return op to read(length).decodeToString()
        }

        private fun read(count: Int): ByteArray {
            val bytes = ByteArray(count)
            var at = 0
            while (at < count) {
                val got = input.read(bytes, at, count - at)
                if (got < 0) throw EOFException()
                at += got
            }
            return bytes
        }
    }

    private class SocketLink(private val channel: SocketChannel) : Link() {
        override val input: InputStream = Channels.newInputStream(channel)
        override val output: OutputStream = Channels.newOutputStream(channel)
        override fun close() = runCatching { channel.close() }.let { }
    }

    private class PipeLink(private val pipe: RandomAccessFile) : Link() {
        override val input: InputStream = object : InputStream() {
            override fun read(): Int = pipe.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = pipe.read(b, off, len)
        }
        override val output: OutputStream = object : OutputStream() {
            override fun write(b: Int) = pipe.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = pipe.write(b, off, len)
        }
        override fun close() = runCatching { pipe.close() }.let { }
    }

    private companion object {
        /** The app on Discord's side that the status shows as. */
        const val APP_ID = "1564500874733297664"
        const val ON = "on"
        const val HANDSHAKE = 0
        const val FRAME = 1
        const val CLOSE = 2
        const val PING = 3
        const val PONG = 4
        const val WATCHING = 3
        const val HEAD_BYTES = 8
        const val MAX_FRAME = 1 shl 20
        const val MAX_TEXT = 128
        const val OUT_BY_MS = 3_000L
        const val MIN_GAP_MS = 4_000L
        const val LOOK_AGAIN_MS = 20_000L
    }
}
