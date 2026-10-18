package com.blazify.video.core.video

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoudnessTest {

    @Test
    fun aLoudVideoIsBroughtDownToTheTarget() {
        assertEquals(0.5f, levelledVolume(6.0206), 0.001f)
        assertTrue(levelledVolume(3.0) in 0.70f..0.71f)
    }

    @Test
    fun quietAndUnmeasuredVideosPlayAtFullVolume() {
        assertEquals(1f, levelledVolume(-4.0))
        assertEquals(1f, levelledVolume(0.0))
        assertEquals(1f, levelledVolume(null))
    }

    @Test
    fun nothingPlaysAlmostSilently() {
        assertEquals(0.25f, levelledVolume(40.0))
    }
}
