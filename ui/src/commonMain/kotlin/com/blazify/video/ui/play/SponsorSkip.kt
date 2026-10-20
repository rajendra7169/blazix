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
import com.blazify.video.core.browse.HIGHLIGHT
import com.blazify.video.core.browse.Marks
import com.blazify.video.core.browse.WholeVideo
import com.blazify.video.core.browse.skippableParts

/** The marked parts of one video, and what viewers say the whole of it is. */
data class VideoSegments(val id: String, val segments: List<Segment>, val whole: List<WholeVideo> = emptyList())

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
    private val offeredNow = MutableStateFlow<Segment?>(null)
    private var clearing: Job? = null
    private var undoable: Segment? = null

    /** The marked parts of the video playing, once found. */
    val segments: StateFlow<VideoSegments?> = found.asStateFlow()

    /** The kind of part just skipped, such as "sponsor", for a moment after. */
    val skipped: StateFlow<String?> = lastSkipped.asStateFlow()

    /** A part of a kind that asks first, playing now: the player offers a button to skip it. */
    val offered: StateFlow<Segment?> = offeredNow.asStateFlow()

    /** Skips the part on offer. */
    fun skipOffered() {
        val part = offeredNow.value ?: return
        offeredNow.value = null
        playback.seekTo(part.endMs)
        Diagnostics.info("player", "skipped a ${part.category} part when asked")
    }

    /** Goes back to the start of the part just skipped, which then plays through. */
    fun undo() {
        val part = undoable ?: return
        undoable = null
        clearing?.cancel()
        lastSkipped.value = null
        playback.seekTo(part.startMs)
        Diagnostics.info("player", "a skipped ${part.category} part was played after all")
    }

    /** Whether to look for marked parts in a video; short videos, which rarely have them, are left alone. */
    var skipsIn: (String) -> Boolean = { true }

    init {
        scope.launch {
            combine(
                playback.state.map { it.id }.distinctUntilChanged(),
                preferences.map { Triple(it.skipSponsors, it.sponsorCategories, it.sponsorOffChannels) }.distinctUntilChanged(),
            ) { id, wanted -> id to (wanted.first to wanted.second) }.collectLatest { (id, wanted) ->
                found.value = null
                offeredNow.value = null
                undoable = null
                val (on, categories) = wanted
                if (id == null || !on || !skipsIn(id)) return@collectLatest
                val marks = try {
                    // The best part too, a moment the player offers to jump to, and labels for the whole video.
                    community.marks(id, categories + HIGHLIGHT)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Marks(emptyList(), emptyList())
                }
                val parts = marks.parts
                found.value = VideoSegments(id, parts, marks.whole)
                if (parts.none { it.category != HIGHLIGHT }) return@collectLatest
                val done = mutableSetOf<Segment>()
                playback.state.collect { now ->
                    if (now.id != id) return@collect
                    // Parts shorter than the person wants skipped play through, with no button either.
                    val skippable = skippableParts(parts, preferences.value.sponsorMinSeconds)
                    val inside = skippable.firstOrNull { now.positionMs in it.startMs until it.endMs - SKIP_ROOM_MS }
                    // Kinds that ask first are offered for as long as they play, and never skipped by themselves.
                    val asks = inside != null && inside.category in preferences.value.sponsorAsk
                    offeredNow.value = inside.takeIf { asks }
                    val part = inside?.takeIf { !asks && it !in done } ?: return@collect
                    done += part
                    undoable = part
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

        /** How long the "Skipped" note stays, long enough to reach its Undo. */
        const val NOTE_MS = 4_000L
    }
}
