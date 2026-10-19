package com.blazify.video.core.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WrittenChaptersTest {

    private val hour = 3_600_000L

    @Test
    fun readsTimesAtTheStartOfLines() {
        val text = "Timestamps:\n0:00 Intro\n4:35 - The first test\n12:30 The second test\n1:02:15 | Questions"
        val chapters = chaptersIn(text, 2 * hour)
        assertEquals(listOf("Intro", "The first test", "The second test", "Questions"), chapters?.map { it.title })
        assertEquals(listOf(0L, 275_000L, 750_000L, 3_735_000L), chapters?.map { it.startMs })
    }

    @Test
    fun readsTimesAtTheEndOfLines() {
        val text = "Opening 0:00\nThe meadow (2:30)\nTroublemakers - 5:30"
        assertEquals(listOf(0L, 150_000L, 330_000L), chaptersIn(text, hour)?.map { it.startMs })
    }

    @Test
    fun aFewTimesInSentencesAreNotChapters() {
        assertNull(chaptersIn("The best part is at 4:20, and again at 8:15 when he laughs.", hour))
    }

    @Test
    fun timesOutOfOrderOrPastTheEndAreNotChapters() {
        assertNull(chaptersIn("0:00 A\n5:00 B\n3:00 C", hour))
        assertNull(chaptersIn("0:00 A\n5:00 B\n90:00 C", 10 * 60_000L))
    }

    @Test
    fun aTimeWithNoNameIsLeftOut() {
        assertNull(chaptersIn("0:00\n1:00\n2:00", hour))
    }
}
