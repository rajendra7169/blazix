package com.blazify.video.core.video

import com.blazify.video.core.browse.CaptionLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AutoSpeedTest {

    /** Lines of [words] words every [everyMs], each lasting until the next, for a minute. */
    private fun talk(words: Int, everyMs: Long) = (0 until 60_000L / everyMs).map { i ->
        CaptionLine(i * everyMs, everyMs, List(words) { "word" }.joinToString(" "))
    }

    @Test
    fun slowTalkIsBroughtUpToAnEasyPace() {
        // 2 words a second: 3.3 / 2 = 1.65.
        assertEquals(1.65f, AutoSpeed.speedAt(talk(words = 4, everyMs = 2_000), positionMs = 0)!!, 0.001f)
    }

    @Test
    fun quickTalkStaysAtNormalSpeed() {
        assertEquals(1f, AutoSpeed.speedAt(talk(words = 8, everyMs = 2_000), positionMs = 0))
    }

    @Test
    fun verySlowTalkStopsAtTheLimit() {
        assertEquals(2f, AutoSpeed.speedAt(talk(words = 1, everyMs = 2_000), positionMs = 0))
        assertEquals(1.5f, AutoSpeed.speedAt(talk(words = 1, everyMs = 2_000), positionMs = 0, max = 1.5f))
    }

    @Test
    fun tooLittleSaidTellsNothing() {
        assertNull(AutoSpeed.speedAt(listOf(CaptionLine(0, 2_000, "hello there")), positionMs = 0))
        assertNull(AutoSpeed.speedAt(talk(words = 4, everyMs = 2_000), positionMs = 120_000))
    }

    @Test
    fun writingWithoutSpacesCountsByLetters() {
        assertEquals(3.6, AutoSpeed.wordsIn("今日はいい天気です"), 0.01)
        assertEquals(3.0, AutoSpeed.wordsIn("we [Music] go - now"), 0.01)
    }
}
