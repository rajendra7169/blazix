package com.blazify.video.core.music

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SongQueueTest {

    private val album = listOf("a", "b", "c", "d", "e")

    @Test
    fun anAlbumPlayedFromItsThirdSongKeepsTheFirstTwoAboveIt() {
        val queue = SongQueue.of(album, 2)
        assertEquals("c", queue.playing)
        assertEquals(listOf("d", "e"), queue.coming)
        assertEquals(1, queue.previousAt)
        assertEquals(3, queue.nextAt)
    }

    @Test
    fun aSongTwiceInTheListIsQueuedOnceWhereItFirstComes() {
        val queue = SongQueue.of(listOf("a", "b", "a", "c"), 2)
        assertEquals(listOf("a", "b", "c"), queue.ids)
        assertEquals("a", queue.playing)
    }

    @Test
    fun afterTheLastSongNothingComesUnlessTheWholeQueueRepeats() {
        val last = SongQueue.of(album, 4)
        assertNull(last.nextAt)
        assertEquals(0, last.repeating(RepeatMode.All).nextAt)
        assertNull(SongQueue.of(album, 0).previousAt)
        assertEquals(4, SongQueue.of(album, 0).repeating(RepeatMode.All).previousAt)
        // Repeating one song is the player's own looping: Next still moves on.
        assertNull(last.repeating(RepeatMode.One).nextAt)
    }

    @Test
    fun theRepeatKeyGoesOffAllOneAndOffAgain() {
        assertEquals(listOf(RepeatMode.All, RepeatMode.One, RepeatMode.Off), listOf(RepeatMode.Off, RepeatMode.All, RepeatMode.One).map { it.following })
    }

    @Test
    fun movingASongKeepsTheOnePlaying() {
        val queue = SongQueue.of(album, 2).moved(4, 0)
        assertEquals(listOf("e", "a", "b", "c", "d"), queue.ids)
        assertEquals("c", queue.playing)
        val dragged = SongQueue.of(album, 2).moved(2, 4)
        assertEquals(listOf("a", "b", "d", "e", "c"), dragged.ids)
        assertEquals(4, dragged.at)
    }

    @Test
    fun theOnePlayingIsNeverTakenOut() {
        val queue = SongQueue.of(album, 2).without(listOf("a", "c", "e"))
        assertEquals(listOf("b", "c", "d"), queue.ids)
        assertEquals("c", queue.playing)
    }

    @Test
    fun songsPickedToPlayNextPlayInTheOrderTheyWerePicked() {
        // Swipe the fourth, then the fifth: they play fourth, then fifth, not the other way round.
        val queue = SongQueue.of(listOf("a", "b", "c", "d", "e", "f"), 0)
            .playingNextFrom(3)
            .let { it.playingNextFrom(it.ids.indexOf("e")) }
        assertEquals(listOf("a", "d", "e", "b", "c", "f"), queue.ids)
        assertEquals(listOf("d", "e"), queue.picks)
    }

    @Test
    fun aSongAlreadyNextStaysPutWhenPickedAgain() {
        val once = SongQueue.of(album, 0).playingNextFrom(3)
        assertEquals(once, once.playingNextFrom(1))
    }

    @Test
    fun playNextBringsInNewSongsAndMovesKnownOnes() {
        val queue = SongQueue.of(album, 1).withNext(listOf("x", "e"))
        assertEquals(listOf("a", "b", "x", "e", "c", "d"), queue.ids)
        assertEquals("b", queue.playing)
        // The one playing can't be put after itself.
        assertEquals(queue.ids, queue.withNext(listOf("b")).ids)
    }

    @Test
    fun picksAreForgottenOnceAnotherSongPlays() {
        val queue = SongQueue.of(album, 0).playingNextFrom(4).playingAt(1)
        assertTrue(queue.picks.isEmpty())
    }

    @Test
    fun addingPutsSongsAtTheEndAndMovesKnownOnesThere() {
        val queue = SongQueue.of(album, 1).withAdded(listOf("a", "x", "b"))
        assertEquals(listOf("b", "c", "d", "e", "a", "x"), queue.ids)
        assertEquals("b", queue.playing)
    }

    @Test
    fun aSongFromOutsidePlaysAfterTheOnePlayingAndOneInsideIsJumpedTo() {
        val outside = SongQueue.of(album, 1).playingNow("x")
        assertEquals(listOf("a", "b", "x", "c", "d", "e"), outside.ids)
        assertEquals("x", outside.playing)
        val inside = SongQueue.of(album, 1).playingNow("d")
        assertEquals(album, inside.ids)
        assertEquals(3, inside.at)
    }

    @Test
    fun goingBackToASongFromBeforeTheQueuePutsItAboveTheOnePlaying() {
        val queue = SongQueue.of(album, 0).goingBackTo("z")
        assertEquals(listOf("z", "a", "b", "c", "d", "e"), queue.ids)
        assertEquals("z", queue.playing)
        assertEquals("a", queue.ids[queue.nextAt!!])
    }

    @Test
    fun shufflePutsTheOnePlayingFirstAndOffGoesBackToTheOrderItHad() {
        val shuffled = SongQueue.of(album, 2).withShuffle(true, Random(7))
        assertTrue(shuffled.shuffled)
        assertEquals("c", shuffled.playing)
        assertEquals(0, shuffled.at)
        assertEquals(album.toSet(), shuffled.ids.toSet())
        val back = shuffled.withShuffle(false)
        assertFalse(back.shuffled)
        assertEquals(album, back.ids)
        assertEquals(2, back.at)
    }

    @Test
    fun songsAddedWhileShuffledStayWhenShuffleIsTurnedOff() {
        val back = SongQueue.of(album, 1).withShuffle(true, Random(3))
            .withNext(listOf("x"))
            .withAdded(listOf("y"))
            .without(listOf("d"))
            .withShuffle(false)
        assertEquals(listOf("a", "b", "x", "c", "e", "y"), back.ids)
        assertEquals("b", back.playing)
    }

    @Test
    fun aShuffledStartPlaysEverySongOnceAndUnshufflesToTheirOrder() {
        val queue = SongQueue.shuffledOf(album, Random(11))
        assertEquals(0, queue.at)
        assertEquals(album.sorted(), queue.ids.sorted())
        assertEquals(album, queue.withShuffle(false).ids)
        assertEquals(SongQueue(), SongQueue.shuffledOf(emptyList(), Random(1)))
    }

    @Test
    fun clearingLeavesOnlyTheOnePlayingAndHowItRepeats() {
        val queue = SongQueue.of(album, 3).repeating(RepeatMode.All).withShuffle(true, Random(5)).cleared()
        assertEquals(listOf("d"), queue.ids)
        assertEquals(0, queue.at)
        assertFalse(queue.shuffled)
        assertEquals(RepeatMode.All, queue.repeatMode)
    }

    @Test
    fun nothingPlayingMeansNothingToComeBeforeOrAfter() {
        val none = SongQueue()
        assertNull(none.playing)
        assertNull(none.nextAt)
        assertNull(none.previousAt)
        assertEquals(none, none.playingAt(0))
        assertEquals(-1, SongQueue.of(album, 9).at)
    }
}
