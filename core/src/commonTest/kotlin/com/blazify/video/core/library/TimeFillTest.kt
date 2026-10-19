package com.blazify.video.core.library

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeFillTest {

    private fun video(id: String, minutes: Int?, watchedSeconds: Long = 0, short: Boolean = false) =
        SavedVideo(id, "Video $id", lengthSeconds = minutes?.let { it * 60L }, positionSeconds = watchedSeconds, isShort = short)

    @Test
    fun takesVideosInOrderWhileTheyFit() {
        val picked = fillTime(listOf(video("a", 10), video("b", 15), video("c", 10)), minutes = 25)
        assertEquals(listOf("a", "b"), picked.map { it.id })
    }

    @Test
    fun aLongVideoGivesWayToShorterOnesAfterIt() {
        val picked = fillTime(listOf(video("a", 10), video("b", 40), video("c", 12)), minutes = 25)
        assertEquals(listOf("a", "c"), picked.map { it.id })
    }

    @Test
    fun aStartedVideoCountsOnlyWhatIsLeft() {
        // 30 minutes long, 25 watched: 5 left, so it fits beside a 20-minute one.
        val picked = fillTime(listOf(video("a", 30, watchedSeconds = 25 * 60), video("b", 20)), minutes = 25)
        assertEquals(listOf("a", "b"), picked.map { it.id })
    }

    @Test
    fun leavesOutUnknownLengthsShortsAndRepeats() {
        val picked = fillTime(listOf(video("a", null), video("b", 1, short = true), video("c", 5), video("c", 5)), minutes = 60)
        assertEquals(listOf("c"), picked.map { it.id })
    }
}
