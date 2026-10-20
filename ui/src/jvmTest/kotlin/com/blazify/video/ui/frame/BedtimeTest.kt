package com.blazify.video.ui.frame

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BedtimeTest {

    @Test
    fun anEveningBedtimeLastsUntilMorning() {
        assertNull(nightOf(day = 100, hour = 21, bedtime = 22))
        assertEquals(100, nightOf(day = 100, hour = 22, bedtime = 22))
        assertEquals(100, nightOf(day = 101, hour = 3, bedtime = 22), "after midnight is still the night before")
        assertNull(nightOf(day = 101, hour = 5, bedtime = 22))
        assertNull(nightOf(day = 101, hour = 14, bedtime = 22))
    }

    @Test
    fun aBedtimeAfterMidnightStartsThen() {
        assertNull(nightOf(day = 100, hour = 23, bedtime = 0))
        assertEquals(99, nightOf(day = 100, hour = 0, bedtime = 0))
        assertNull(nightOf(day = 100, hour = 0, bedtime = 1))
        assertEquals(99, nightOf(day = 100, hour = 4, bedtime = 1))
    }

    @Test
    fun offNeverReminds() {
        assertNull(nightOf(day = 100, hour = 23, bedtime = -1))
    }
}
