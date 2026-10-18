package com.blazify.video

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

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
        session = MediaSession.Builder(this, Skipping(app.playback.player)).setSessionActivity(openApp).build()
        // When the short video got ready ahead is played, its player takes over: the controls follow it.
        scope.launch {
            app.playback.players.collect { now ->
                session?.takeIf { (it.player as? Skipping)?.wrappedPlayer !== now }?.player = Skipping(now)
            }
        }
        // Next and Previous show outside the app when the player has somewhere to go.
        scope.launch { app.playback.skips.collect { (session?.player as? Skipping)?.skipsChanged() } }
        // The app's own mark in the status bar, not the player library's music note.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * The player as the system sees it, with Next and Previous going to the app's own queue,
     * since the player itself only ever holds the one video playing.
     */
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
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }
}
