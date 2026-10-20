package com.blazify.video.core.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchDaysTest {

    // 20 October 2026, a Tuesday.
    private val today = 20_746L

    @Test
    fun daysAreNamedAsACalendarWould() {
        assertEquals(Triple(1970, 1, 1), dateOf(0))
        assertEquals("Thu", weekdayName(0))
        assertEquals(Triple(2026, 10, 20), dateOf(today))
        assertEquals("Tue", weekdayName(today))
        assertEquals(Triple(2024, 2, 29), dateOf(19_782), "a leap day")
        assertEquals(Triple(1969, 12, 31), dateOf(-1))
        assertEquals("S", weekdayLetter(today - 2))
    }

    @Test
    fun chartsAreTitledFromToday() {
        assertEquals("Today", dayTitle(today, today))
        assertEquals("Yesterday", dayTitle(today - 1, today))
        assertEquals("Sat 17 Oct", dayTitle(today - 3, today))
        assertEquals("Last 7 days", weekTitle(today, today))
        assertEquals("7 – 13 Oct", weekTitle(today - 7, today))
        assertEquals("28 Sep – 4 Oct", weekTitle(today - 16, today))
    }

    @Test
    fun changesAreInWholePercent() {
        assertEquals(20, changeInPercent(1200, 1000))
        assertEquals(-50, changeInPercent(500, 1000))
        assertNull(changeInPercent(500, 0))
    }
}
