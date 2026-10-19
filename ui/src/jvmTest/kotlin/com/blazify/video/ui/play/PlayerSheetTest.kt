package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.music.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerSheetTest {

    /** A frame every millisecond, so no moment of an animation goes unseen. */
    private class EveryMillisecond : MonotonicFrameClock {
        private var nanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            nanos += 1_000_000
            return onFrame(nanos)
        }
    }

    /** Opens and minimises the way the player does, and gives back every value it passed through. */
    private suspend fun settle(collapse: Animatable<Float, *>): List<Float> {
        val seen = mutableListOf<Float>()
        withContext(EveryMillisecond()) {
            repeat(3) {
                collapse.animateTo(0f, SettleSpring) { seen += value }
                collapse.animateTo(1f, SettleSpring) { seen += value }
            }
        }
        return seen
    }

    @Test
    fun theSpringOnItsOwnOvershoots() = runTest {
        // Why the bounds matter: left free, the settle spring passes 0 and 1 for a moment.
        val seen = settle(Animatable(1f))
        assertTrue(seen.any { it < 0f } && seen.any { it > 1f }, "expected an overshoot, saw ${seen.min()}..${seen.max()}")
    }

    @Test
    fun openingAndMinimisingStayBetweenZeroAndOne() = runTest {
        // Past 0 or 1 the page asks for negative padding, which stopped the app on opening a video.
        val seen = settle(PlayerSheet().collapse)
        assertTrue(seen.size > 300, "only ${seen.size} frames")
        assertTrue(seen.all { it in 0f..1f }, "went to ${seen.min()}..${seen.max()}")
    }

    private fun song(id: String) = Song(VideoId.of(id)!!, "A song", emptyList(), null, 200, emptyList())

    private fun video(id: String) = Item.Video(VideoId.of(id)!!, "A video", "A channel", null, 600, null, null, emptyList(), isLive = false, isShort = false, badges = emptyList())

    @Test
    fun aVideoDoesNotPlayTheSongsLeftFromAnAlbum() {
        val sheet = PlayerSheet()
        sheet.playSongs(listOf(song("aaaaaaaaaa1"), song("aaaaaaaaaa2"), song("aaaaaaaaaa3")))
        assertEquals(2, sheet.queue.size)
        sheet.open(video("bbbbbbbbbb1"))
        assertEquals(emptyList(), sheet.queue)
    }

    @Test
    fun videosTheyQueuedStayWithAVideo() {
        val sheet = PlayerSheet()
        sheet.open(video("cccccccccc1"))
        sheet.addToQueue(video("cccccccccc2"))
        sheet.open(video("cccccccccc3"))
        assertEquals(listOf("cccccccccc2"), sheet.queue.map { it.id.value })
    }
}
