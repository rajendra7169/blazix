package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.music.RepeatMode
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

    private fun album(count: Int) = (1..count).map { song("dddddddddd$it") }

    @Test
    fun anAlbumPlayedFromItsThirdSongKeepsTheFirstTwoAboveIt() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(5), from = 2, title = "An album")
        assertEquals("dddddddddd3", sheet.video?.id?.value)
        assertEquals(5, sheet.songList.size)
        assertEquals(listOf("dddddddddd4", "dddddddddd5"), sheet.queue.map { it.id.value })
        assertEquals("An album", sheet.songsTitle)
        sheet.advance()
        assertEquals("dddddddddd4", sheet.video?.id?.value)
        sheet.previous()
        sheet.previous()
        assertEquals("dddddddddd2", sheet.video?.id?.value)
        assertEquals(5, sheet.songList.size, "going back keeps every song where it was")
    }

    @Test
    fun theWholeQueueRepeatingStartsAgainFromTheTop() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(3), from = 2)
        assertEquals(null, sheet.next, "nothing after the last until the radio comes")
        sheet.repeatNext()
        assertEquals("dddddddddd1", sheet.next?.id?.value)
        sheet.advance()
        assertEquals("dddddddddd1", sheet.video?.id?.value)
    }

    @Test
    fun aSongRepeatingKeepsRepeatingOnTheNextSongs() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(3))
        sheet.repeatNext()
        sheet.repeatNext()
        assertEquals(RepeatMode.One, sheet.songs.repeatMode)
        assertTrue(sheet.looping)
        sheet.advance()
        assertTrue(sheet.looping, "Next moves on, still repeating the song")
        sheet.open(video("eeeeeeeeee1"))
        assertEquals(false, sheet.looping, "a video starts without repeating")
    }

    @Test
    fun aSongTappedElsewhereJoinsAfterTheOnePlaying() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(3))
        sheet.open(song("ffffffffff1").toVideo())
        assertEquals(listOf("dddddddddd1", "ffffffffff1", "dddddddddd2", "dddddddddd3"), sheet.songs.ids)
        assertEquals(1, sheet.songs.at)
    }

    @Test
    fun shuffledSongsGoBackToTheirOrderWithTheOnePlayingInItsPlace() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(6), from = 3)
        sheet.shuffleUpNext(true)
        assertTrue(sheet.shuffled)
        assertEquals(0, sheet.songs.at)
        sheet.shuffleUpNext(false)
        assertEquals(album(6).map { it.id.value }, sheet.songs.ids)
        assertEquals("dddddddddd4", sheet.video?.id?.value)
        assertEquals(3, sheet.songs.at)
    }

    @Test
    fun songsPickedToPlayNextAndTakenOutChangeWhatPlaysNext() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(5))
        sheet.playSongNext(4)
        sheet.playSongNext(sheet.songs.ids.indexOf("dddddddddd4"))
        assertEquals(listOf("dddddddddd5", "dddddddddd4", "dddddddddd2", "dddddddddd3"), sheet.queue.map { it.id.value })
        val gone = sheet.songList[1]
        sheet.takeOutSongs(listOf(gone.id.value))
        assertEquals("dddddddddd4", sheet.next?.id?.value)
        sheet.putBackSong(gone, 1)
        assertEquals("dddddddddd5", sheet.next?.id?.value)
    }

    @Test
    fun aVideoLeavesTheSongsQueueButNotHowItRepeats() {
        val sheet = PlayerSheet()
        sheet.playSongs(album(3))
        sheet.repeatNext()
        sheet.open(video("gggggggggg1"))
        assertTrue(sheet.songs.ids.isEmpty())
        assertEquals(null, sheet.songsTitle)
        assertEquals(RepeatMode.All, sheet.songs.repeatMode)
    }

    @Test
    fun aTimerCountingSongsStopsAtTheEndOfTheLastOne() {
        val sheet = PlayerSheet()
        sheet.startSleep(SleepTimer(null, false, songs = 2))
        assertEquals(false, sheet.sleep.stopsAtEnd)
        assertEquals(false, sheet.playedThrough())
        assertTrue(sheet.sleep.stopsAtEnd)
        assertTrue(sheet.playedThrough())
    }

    private fun videos(count: Int) = (1..count).map { video("hhhhhhhhhh$it") }

    private fun ids(list: List<Item.Video>?) = list.orEmpty().map { it.id.value.takeLast(1) }

    @Test
    fun aSwipeToTheRightPlaysAListsVideoNext() {
        val sheet = PlayerSheet()
        sheet.playList(PlayingList("A list", videos(5)), from = 1)
        sheet.playNextInList("hhhhhhhhhh5")
        assertEquals(listOf("1", "2", "5", "3", "4"), ids(sheet.list?.videos))
        assertEquals("hhhhhhhhhh5", sheet.next?.id?.value)
        // One already played, above the one playing, comes down to play next as well.
        sheet.playNextInList("hhhhhhhhhh1")
        assertEquals(listOf("2", "1", "5", "3", "4"), ids(sheet.list?.videos))
        assertEquals("hhhhhhhhhh1", sheet.next?.id?.value)
    }

    @Test
    fun aVideoTakenOutOfAListGoesBackWhereItWas() {
        val sheet = PlayerSheet()
        sheet.playList(PlayingList("A list", videos(4)))
        val gone = sheet.list!!.videos[2]
        sheet.removeFromList(gone.id.value)
        assertEquals(listOf("1", "2", "4"), ids(sheet.list?.videos))
        sheet.putBackInList(gone, 2)
        assertEquals(listOf("1", "2", "3", "4"), ids(sheet.list?.videos))
        assertEquals(listOf("2", "3", "4"), ids(sheet.queue))
        // Undo twice puts it back once.
        sheet.putBackInList(gone, 2)
        assertEquals(4, sheet.list?.videos?.size)
    }

    @Test
    fun aQueuedVideoSwipesToNextAndBackAfterBeingTakenOut() {
        val sheet = PlayerSheet()
        sheet.open(video("iiiiiiiiii0"))
        (1..3).forEach { sheet.addToQueue(video("iiiiiiiiii$it")) }
        sheet.playNextInList("iiiiiiiiii3")
        assertEquals(listOf("3", "1", "2"), ids(sheet.queue))
        // The panel shows the one playing first, so the queue's second video is the panel's third row.
        val gone = sheet.queue[1]
        sheet.removeFromList(gone.id.value)
        assertEquals(listOf("3", "2"), ids(sheet.queue))
        sheet.putBackInList(gone, 2)
        assertEquals(listOf("3", "1", "2"), ids(sheet.queue))
    }
}
