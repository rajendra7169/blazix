package com.blazify.video.core.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatLogTest {

    private fun message(id: String, offsetMs: Long? = null, author: String? = null) =
        ChatMessage(id, ChatKind.Text, "@someone", null, author, listOf(ChatPiece("words $id")), offsetMs = offsetMs)

    private fun live(vararg ids: String, next: String? = "next", waitMs: Long = 4_000, removed: List<String> = emptyList()) =
        ChatPage(ids.map { message(it) }, removed = removed, next = next, waitMs = waitMs)

    @Test
    fun theFirstAnswerShowsAtOnce() {
        val log = ChatLog()
        assertEquals(3, log.take(live("a", "b", "c"), nowMs = 0))
        assertEquals(listOf("a", "b", "c"), log.messages.map { it.id })
        assertEquals("next", log.next)
        assertTrue(log.started)
    }

    @Test
    fun laterAnswersComeInAFewAtATimeOverTheWait() {
        val log = ChatLog()
        log.take(live("a"), nowMs = 0)
        assertEquals(0, log.take(live("b", "c", "d", "e"), nowMs = 1_000))
        assertEquals(listOf("a"), log.messages.map { it.id })
        // Half way through the wait, half of them are in.
        assertEquals(2, log.release(3_000))
        assertEquals(listOf("a", "b", "c"), log.messages.map { it.id })
        assertEquals(2, log.release(5_000))
        assertEquals(0, log.release(6_000))
        assertEquals(listOf("a", "b", "c", "d", "e"), log.messages.map { it.id })
    }

    @Test
    fun anAnswerThatComesEarlyLetsInWhatWasStillHeld() {
        val log = ChatLog()
        log.take(live("a"), nowMs = 0)
        log.take(live("b", "c"), nowMs = 0)
        assertEquals(2, log.take(live("d"), nowMs = 100))
        assertEquals(listOf("a", "b", "c"), log.messages.map { it.id })
    }

    @Test
    fun messagesSeenAlreadyAreNotShownTwice() {
        val log = ChatLog()
        log.take(live("a", "b"), nowMs = 0)
        log.take(live("b", "c"), nowMs = 0)
        log.release(10_000)
        assertEquals(listOf("a", "b", "c"), log.messages.map { it.id })
    }

    @Test
    fun messagesTakenDownGo() {
        val log = ChatLog()
        log.take(ChatPage(listOf(message("a"), message("b", author = "UC_gone"), message("c")), next = "next"), nowMs = 0)
        log.take(ChatPage(emptyList(), removed = listOf("a"), removedAuthors = listOf("UC_gone"), next = "next"), nowMs = 0)
        assertEquals(listOf("c"), log.messages.map { it.id })
    }

    @Test
    fun onlyTheLastMessagesAreKept() {
        val log = ChatLog(most = 3)
        log.take(live("a", "b", "c", "d", "e"), nowMs = 0)
        assertEquals(listOf("c", "d", "e"), log.messages.map { it.id })
    }

    @Test
    fun theWaitStaysWithinBounds() {
        val log = ChatLog()
        log.take(live("a", waitMs = 60_000), nowMs = 0)
        assertEquals(10_000, log.waitMs)
        log.take(live("b", waitMs = 0), nowMs = 0)
        assertEquals(1_000, log.waitMs)
    }

    @Test
    fun aChatWithNoKeyIsOver() {
        val log = ChatLog()
        log.take(live("a", next = null), nowMs = 0)
        assertNull(log.next)
    }

    private fun replay(vararg offsets: Long, next: String? = "more") =
        ChatPage(offsets.map { message("r$it", offsetMs = it) }, next = next, seekKey = "seek")

    @Test
    fun aReplayStartsByAskingFromWhereTheVideoIs() {
        val log = ChatLog()
        assertEquals(ReplayNeed.Again, log.replayNeed(60_000, nowMs = 0))
    }

    @Test
    fun replayedMessagesWaitForTheirMoment() {
        val log = ChatLog()
        log.replayNeed(1_000, nowMs = 0)
        log.takeReplay(replay(500, 2_000, 30_000), nowMs = 0)
        assertEquals(1, log.showUpTo(1_000))
        assertEquals(listOf("r500"), log.messages.map { it.id })
        assertEquals(ReplayNeed.Enough, log.replayNeed(1_500, nowMs = 2_000))
        assertEquals(1, log.showUpTo(2_500))
        assertEquals("seek", log.seekKey)
    }

    @Test
    fun nearingTheEndOfWhatIsInHandAsksForMoreAtMostOnceASecond() {
        val log = ChatLog()
        log.replayNeed(0, nowMs = 0)
        log.takeReplay(replay(1_000, 5_000), nowMs = 0)
        log.showUpTo(500)
        assertEquals(ReplayNeed.Enough, log.replayNeed(500, nowMs = 500))
        assertEquals(ReplayNeed.More, log.replayNeed(1_000, nowMs = 1_000))
        log.takeReplay(replay(6_000), nowMs = 1_000)
        assertEquals(ReplayNeed.Enough, log.replayNeed(1_400, nowMs = 1_400))
    }

    @Test
    fun aReplayWithNothingMoreToComeAsksForNothing() {
        val log = ChatLog()
        log.replayNeed(0, nowMs = 0)
        log.takeReplay(replay(1_000, next = null), nowMs = 0)
        assertEquals(ReplayNeed.Enough, log.replayNeed(2_000, nowMs = 5_000))
    }

    @Test
    fun aJumpBackStartsTheReplayAgainFromThere() {
        val log = ChatLog()
        log.replayNeed(600_000, nowMs = 0)
        log.takeReplay(replay(590_000, 600_000, 620_000), nowMs = 0)
        log.showUpTo(600_000)
        assertEquals(ReplayNeed.Enough, log.replayNeed(601_000, nowMs = 1_000))
        assertEquals(ReplayNeed.Again, log.replayNeed(60_000, nowMs = 2_000))
        assertTrue(log.messages.isEmpty())
        assertFalse(log.started)
        // The key to start again from another moment is kept.
        assertEquals("seek", log.seekKey)
    }

    @Test
    fun aJumpFarAheadStartsAgainButAShortOneShowsWhatCameBetween() {
        val log = ChatLog()
        log.replayNeed(0, nowMs = 0)
        log.takeReplay(replay(1_000, 8_000, 12_000, 40_000), nowMs = 0)
        assertEquals(ReplayNeed.Enough, log.replayNeed(10_000, nowMs = 1_000))
        assertEquals(3, log.showUpTo(10_000) + log.showUpTo(12_000))
        assertEquals(ReplayNeed.Again, log.replayNeed(300_000, nowMs = 2_000))
    }
}
