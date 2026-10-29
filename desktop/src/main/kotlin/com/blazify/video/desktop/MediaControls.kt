@file:Suppress("FunctionName")

package com.blazify.video.desktop

import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.play.Playback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.snapshotFlow
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.Variant

/**
 * The computer's own media controls, on Linux: the keyboard's play, pause, next and previous keys, the player in
 * the top bar's menu and on the lock screen, all through MPRIS, which every Linux desktop listens to. They show
 * what plays, with its picture, and answer as the player's own buttons would. Without a session bus, nothing
 * happens.
 */
internal class MediaControls(
    private val navigator: Navigator,
    private val playback: Playback,
    private val scope: CoroutineScope,
    private val onRaise: () -> Unit,
    private val onQuit: () -> Unit,
) {
    private var bus: DBusConnection? = null
    private val player = Player()

    fun start() {
        if (!System.getProperty("os.name").orEmpty().startsWith("Linux")) return
        scope.launch(Dispatchers.IO) {
            val connection = runCatching {
                DBusConnectionBuilder.forSessionBus().build().also {
                    it.requestBusName(NAME)
                    it.exportObject(PATH, player)
                }
            }.getOrNull() ?: return@launch
            bus = connection
            // Told again whenever what plays, or whether it plays, changes; not as its time moves on.
            withContext(Dispatchers.Main) {
                combine(playback.state, snapshotFlow { navigator.player.video }) { state, video -> listOf(video?.id?.value, state.playing, state.durationMs > 0, state.title) }
                    .distinctUntilChanged()
                    .collect { tell() }
            }
        }
    }

    fun stop() {
        runCatching { bus?.releaseBusName(NAME) }
        runCatching { bus?.close() }
        bus = null
    }

    private fun tell() {
        val connection = bus ?: return
        val changed = mapOf(
            "PlaybackStatus" to player.status(),
            "Metadata" to player.metadata(),
            "CanGoNext" to Variant(navigator.player.next != null),
            "CanGoPrevious" to Variant(navigator.player.video != null),
        )
        runCatching { connection.sendMessage(Properties.PropertiesChanged(PATH, PLAYER, changed, emptyList())) }
    }

    /** Runs [action] on the app's own thread, where the player and the screens are changed. */
    private fun onApp(action: () -> Unit) {
        scope.launch(Dispatchers.Main) { runCatching(action) }
    }

    @DBusInterfaceName("org.mpris.MediaPlayer2")
    interface Root : DBusInterface {
        fun Raise()
        fun Quit()
    }

    @DBusInterfaceName("org.mpris.MediaPlayer2.Player")
    interface Controls : DBusInterface {
        fun Next()
        fun Previous()
        fun Pause()
        fun PlayPause()
        fun Stop()
        fun Play()
        fun Seek(offset: Long)
        fun SetPosition(trackId: DBusPath, position: Long)
        fun OpenUri(uri: String)
    }

    private inner class Player : Root, Controls, Properties {
        override fun getObjectPath(): String = PATH

        override fun Raise() = onApp(onRaise)
        override fun Quit() = onApp(onQuit)
        override fun Next() = onApp { if (navigator.player.next != null) navigator.player.advance() }
        override fun Previous() = onApp { if (navigator.player.hasPrevious) navigator.player.previous() else playback.seekTo(0) }
        override fun Pause() = onApp { playback.pause() }
        override fun PlayPause() = onApp { playback.toggle() }
        override fun Stop() = onApp { playback.pause() }
        override fun Play() = onApp { playback.play() }
        override fun Seek(offset: Long) = onApp { playback.seekTo(playback.state.value.positionMs + offset / 1000) }
        override fun SetPosition(trackId: DBusPath, position: Long) = onApp { playback.seekTo(position / 1000) }
        override fun OpenUri(uri: String) = onApp {
            onRaise()
            navigator.openLink(uri)
        }

        fun status(): Variant<String> = Variant(
            when {
                navigator.player.video == null -> "Stopped"
                playback.state.value.playing -> "Playing"
                else -> "Paused"
            },
        )

        fun metadata(): Variant<*> {
            val video = navigator.player.video
            val state = playback.state.value
            val values = buildMap<String, Variant<*>> {
                put("mpris:trackid", Variant(DBusPath("/com/blazify/video/track/${video?.id?.value?.replace(Regex("[^A-Za-z0-9_]"), "_") ?: "none"}")))
                if (video != null) {
                    // A video opened from a link has its title only once the player has found it.
                    put("xesam:title", Variant(video.title.ifBlank { state.title.orEmpty() }))
                    (video.channelName ?: state.channelName)?.let { put("xesam:artist", Variant(arrayOf(it))) }
                    put("mpris:artUrl", Variant("https://i.ytimg.com/vi/${video.id.value}/hqdefault.jpg"))
                    put("xesam:url", Variant("https://www.youtube.com/watch?v=${video.id.value}"))
                }
                if (state.durationMs > 0) put("mpris:length", Variant(state.durationMs * 1000))
            }
            return Variant(values, "a{sv}")
        }

        private fun all(name: String): Map<String, Variant<*>> = when (name) {
            ROOT -> mapOf(
                "Identity" to Variant("Blazix"),
                "DesktopEntry" to Variant("blazix-Blazix"),
                "CanQuit" to Variant(true),
                "CanRaise" to Variant(true),
                "HasTrackList" to Variant(false),
                "SupportedUriSchemes" to Variant(arrayOf("https")),
                "SupportedMimeTypes" to Variant(arrayOf<String>()),
            )
            PLAYER -> {
                val state = playback.state.value
                mapOf(
                    "PlaybackStatus" to status(),
                    "Metadata" to metadata(),
                    "Rate" to Variant(state.speed.toDouble()),
                    "MinimumRate" to Variant(0.25),
                    "MaximumRate" to Variant(2.0),
                    "Volume" to Variant(navigator.player.volume.toDouble()),
                    "Position" to Variant(state.positionMs * 1000),
                    "CanGoNext" to Variant(navigator.player.next != null),
                    "CanGoPrevious" to Variant(navigator.player.video != null),
                    "CanPlay" to Variant(navigator.player.video != null),
                    "CanPause" to Variant(navigator.player.video != null),
                    "CanSeek" to Variant(state.durationMs > 0),
                    "CanControl" to Variant(true),
                )
            }
            else -> emptyMap()
        }

        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(interfaceName: String, propertyName: String): A = (all(interfaceName)[propertyName] ?: Variant("")) as A

        override fun GetAll(interfaceName: String): MutableMap<String, Variant<*>> = all(interfaceName).toMutableMap()

        override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) {
            val level = ((value as? Variant<*>)?.value ?: value) as? Double ?: return
            if (interfaceName == PLAYER && propertyName == "Volume") onApp { navigator.player.setLoudness(level.toFloat(), playback) }
        }
    }

    private companion object {
        const val NAME = "org.mpris.MediaPlayer2.blazix"
        const val PATH = "/org/mpris/MediaPlayer2"
        const val ROOT = "org.mpris.MediaPlayer2"
        const val PLAYER = "org.mpris.MediaPlayer2.Player"
    }
}
