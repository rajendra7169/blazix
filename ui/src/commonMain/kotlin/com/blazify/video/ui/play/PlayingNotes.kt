package com.blazify.video.ui.play

import com.blazify.video.core.Engine
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.settings.PreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Notes what plays, kept with the player rather than the app's window, so it goes on in the background and
 * after the system has closed the window while the sound plays: where the person is in the open video,
 * every few seconds, for picking up later; and, signed in, what plays told to the account as the service's
 * own players do, so its history and where each video was left match on every device. Never while history
 * is paused or in incognito; the account isn't told with the sound off (as for previews in feeds) or while
 * a TV plays it, which tells the account itself.
 */
class PlayingNotes(
    private val engine: Engine,
    private val playback: Playback,
    private val library: LibraryStore,
    private val preferences: PreferencesStore,
    scope: CoroutineScope,
) {
    /** Whether [id] is the video open in the player, rather than a short or a preview in a feed. */
    var notesFor: (String) -> Boolean = { false }

    init {
        scope.launch {
            var notedId: String? = null
            var noted = -1L
            playback.state.collect { now ->
                val keeps = preferences.current.keepsHistory
                engine.watching.update(now.id, now.positionMs, now.playing, engine.signedIn && keeps && !now.muted && now.castTo == null)
                val id = now.id ?: return@collect
                if (!keeps || now.durationMs <= 0 || !notesFor(id)) return@collect
                val seconds = now.positionMs / 1000
                if (id != notedId || abs(seconds - noted) >= NOTE_EVERY_SECONDS) {
                    notedId = id
                    noted = seconds
                    library.progress(id, seconds, now.durationMs / 1000)
                }
            }
        }
    }

    private companion object {
        const val NOTE_EVERY_SECONDS = 5
    }
}
