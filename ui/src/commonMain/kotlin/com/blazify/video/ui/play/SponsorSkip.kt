package com.blazify.video.ui.play

import com.blazify.video.core.browse.Community
import com.blazify.video.core.browse.Segment
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.settings.Preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The marked parts of one video. */
data class VideoSegments(val id: String, val segments: List<Segment>)

/**
 * Skips the parts viewers marked, such as sponsors, once each as they come up. It lives with the player
 * rather than its screen, so it goes on with the screen off, in the background, and after the system has
 * closed the app's window while the sound plays on. The player's screen shows the parts on the seek bar
 * and a note as one is skipped.
 */
class SponsorSkip(
    private val community: Community,
    private val playback: Playback,
    private val preferences: StateFlow<Preferences>,
    private val scope: CoroutineScope,
) {
    private val found = MutableStateFlow<VideoSegments?>(null)
    private val lastSkipped = MutableStateFlow<String?>(null)
    private var clearing: Job? = null

    /** The marked parts of the video playing, once found. */
    val segments: StateFlow<VideoSegments?> = found.asStateFlow()

    /** The kind of part just skipped, such as "sponsor", for a moment after. */
    val skipped: StateFlow<String?> = lastSkipped.asStateFlow()

    /** Whether to look for marked parts in a video; short videos, which rarely have them, are left alone. */
    var skipsIn: (String) -> Boolean = { true }

    init {
        scope.launch {
            combine(
                playback.state.map { it.id }.distinctUntilChanged(),
                preferences.map { it.skipSponsors to it.sponsorCategories }.distinctUntilChanged(),
            ) { id, wanted -> id to wanted }.collectLatest { (id, wanted) ->
                found.value = null
                val (on, categories) = wanted
                if (id == null || !on || !skipsIn(id)) return@collectLatest
                val parts = try {
                    community.segments(id, categories)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                found.value = VideoSegments(id, parts)
                if (parts.isEmpty()) return@collectLatest
                val done = mutableSetOf<Segment>()
                playback.state.collect { now ->
                    if (now.id != id) return@collect
                    val part = parts.firstOrNull { it !in done && now.positionMs in it.startMs until it.endMs - SKIP_ROOM_MS } ?: return@collect
                    done += part
                    playback.seekTo(part.endMs)
                    Diagnostics.info("player", "$id: skipped a ${part.category} part, ${(part.endMs - part.startMs) / 1000} s")
                    lastSkipped.value = part.category
                    clearing?.cancel()
                    clearing = scope.launch {
                        delay(NOTE_MS)
                        lastSkipped.value = null
                    }
                }
            }
        }
    }

    private companion object {
        /** A part this close to its end isn't worth the jump. */
        const val SKIP_ROOM_MS = 500L

        /** How long the "Skipped" note stays. */
        const val NOTE_MS = 2_500L
    }
}
