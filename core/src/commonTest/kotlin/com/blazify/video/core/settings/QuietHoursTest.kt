package com.blazify.video.core.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuietHoursTest {

    @Test
    fun quietHoursCanRunAcrossMidnight() {
        assertTrue(QuietHours.isQuiet(22, 22, 7))
        assertTrue(QuietHours.isQuiet(23, 22, 7))
        assertTrue(QuietHours.isQuiet(0, 22, 7))
        assertTrue(QuietHours.isQuiet(6, 22, 7))
        assertFalse(QuietHours.isQuiet(7, 22, 7))
        assertFalse(QuietHours.isQuiet(12, 22, 7))
        assertFalse(QuietHours.isQuiet(21, 22, 7))
    }

    @Test
    fun quietHoursCanSitInsideOneDay() {
        assertTrue(QuietHours.isQuiet(13, 13, 17))
        assertTrue(QuietHours.isQuiet(16, 13, 17))
        assertFalse(QuietHours.isQuiet(17, 13, 17))
        assertFalse(QuietHours.isQuiet(12, 13, 17))
    }

    @Test
    fun offOrEmptyIsNeverQuiet() {
        (0..23).forEach { hour ->
            assertFalse(QuietHours.isQuiet(hour, -1, 7))
            assertFalse(QuietHours.isQuiet(hour, 5, 5))
        }
    }

    @Test
    fun waitingVideosAreSummedUp() {
        assertEquals("3 new videos from channels you follow", QuietHours.summary(3))
        assertEquals("From First", QuietHours.fromChannels(listOf("First", "First")))
        assertEquals("From First and Second", QuietHours.fromChannels(listOf("First", "Second")))
        assertEquals("From First, Second and 2 more", QuietHours.fromChannels(listOf("First", "Second", "Third", "", "Fourth")))
        assertEquals("While quiet hours were on", QuietHours.fromChannels(emptyList()))
    }
}
