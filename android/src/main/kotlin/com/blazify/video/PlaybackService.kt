package com.blazify.video

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.view.KeyEvent
import androidx.core.content.IntentCompat

/**
 * Keeps the one player going when the app's screen is gone, with play, pause
 * and seeking in the notification, on the lock screen, on headphones and on a
 * watch. The player itself belongs to the app; this only shows it to the system.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, Skipping(app.playback.player)).setSessionActivity(openApp).setCallback(Buttons()).build()
        showPlayer()
        // When the short video got ready ahead is played, its player takes over: the controls follow it.
        scope.launch { app.playback.players.collect { showPlayer() } }
        // A silent preview in a feed is not shown outside the app: no notification, nothing on the lock screen.
        app.playback.onPreviewChanged = follow
        // Next and Previous show outside the app when the player has somewhere to go.
        scope.launch { app.playback.skips.collect { (session?.player as? Skipping)?.skipsChanged() } }
        // The app's own mark in the status bar, not the player library's music note.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private val follow: () -> Unit = { showPlayer() }

    /** What the session stands for while a preview plays: nothing, so the system has nothing to show or control. */
    private val nothing by lazy { NothingPlaying() }

    /**
     * Shows the system the player playing now, or, while a silent preview in a feed plays in it, nothing at all,
     * so the preview never takes over the notification, the lock screen or the foreground.
     */
    private fun showPlayer() {
        val now = session ?: return
        val playback = app.playback
        if (playback.isPreviewing) {
            if (now.player !== nothing) now.player = nothing
        } else if ((now.player as? Skipping)?.wrappedPlayer !== playback.player) {
            now.player = Skipping(playback.player)
        }
    }

    /** An empty player with nothing in it and nothing it can be asked to do. */
    private class NothingPlaying : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder().setAvailableCommands(Player.Commands.EMPTY).build()
    }

    /**
     * The player as the system sees it, with Next and Previous going to the app's own queue,
     * since the player itself only ever holds the one video playing.
     */
    /**
     * Next and previous from headphones, a watch or the car, which come as button presses: asked to, they
     * jump by the double-tap jump instead of changing video. The notification's own buttons still change it.
     */
    private inner class Buttons : MediaSession.Callback {
        override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
            val prefs = app.preferences.current
            if (!prefs.buttonsJump) return false
            val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
            val direction = when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> 1
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> -1
                else -> return false
            }
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val now = app.playback.state.value
                val to = (now.positionMs + direction * prefs.seekSeconds * 1000L).coerceIn(0, now.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
                app.playback.seekTo(to)
            }
            return true
        }
    }

    private inner class Skipping(player: Player) : ForwardingPlayer(player) {
        private val listeners = mutableListOf<Player.Listener>()
        private var shown = availableCommands

        override fun addListener(listener: Player.Listener) {
            listeners += listener
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners -= listener
            super.removeListener(listener)
        }

        override fun getAvailableCommands(): Player.Commands {
            val skips = app.playback.skips.value
            return super.getAvailableCommands().buildUpon()
                .addIf(Player.COMMAND_SEEK_TO_NEXT, skips.next != null)
                .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, skips.next != null)
                .addIf(Player.COMMAND_SEEK_TO_PREVIOUS, skips.previous != null)
                .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, skips.previous != null)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

        // Play and pause from the notification, the lock screen, headphones or a watch go through the app's own
        // player, so they count as the person's own: a video paused there is never played again by the app itself.
        override fun play() = app.playback.play()

        override fun pause() = app.playback.pause()

        override fun setPlayWhenReady(playWhenReady: Boolean) = if (playWhenReady) app.playback.play() else app.playback.pause()

        override fun hasNextMediaItem(): Boolean = app.playback.skips.value.next != null

        override fun hasPreviousMediaItem(): Boolean = app.playback.skips.value.previous != null

        override fun seekToNext() {
            app.playback.skips.value.next?.invoke()
        }

        override fun seekToNextMediaItem() = seekToNext()

        override fun seekToPrevious() {
            app.playback.skips.value.previous?.invoke()
        }

        override fun seekToPreviousMediaItem() = seekToPrevious()

        /** Tells the notification and the lock screen when Next or Previous comes or goes. */
        fun skipsChanged() {
            val now = availableCommands
            if (now == shown) return
            shown = now
            listeners.toList().forEach { it.onAvailableCommandsChanged(now) }
        }
    }

    // Swiping the app away stops the service unless something is playing.
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        if (app.playback.onPreviewChanged === follow) app.playback.onPreviewChanged = null
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }
}
