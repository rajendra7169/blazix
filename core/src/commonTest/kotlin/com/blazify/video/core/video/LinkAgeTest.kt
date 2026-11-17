package com.blazify.video.core.video

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkAgeTest {
    private val sixHours = 6 * 60 * 60L

    @Test
    fun freshLinksAreCountedOn() {
        assertFalse(linksStale(sixHours, 0))
        assertFalse(linksStale(sixHours, 2 * 60 * 60L))
    }

    @Test
    fun linksAreFoundAgainAQuarterOfAnHourBeforeTheyRunOut() {
        assertFalse(linksStale(sixHours, sixHours - 16 * 60))
        assertTrue(linksStale(sixHours, sixHours - 15 * 60))
        assertTrue(linksStale(sixHours, sixHours + 60))
    }

    @Test
    fun withoutALengthLinksLastFiveHours() {
        assertFalse(linksStale(null, 4 * 60 * 60L))
        assertTrue(linksStale(null, 5 * 60 * 60L))
        assertTrue(linksStale(0, 5 * 60 * 60L))
    }

    @Test
    fun shortLivedLinksKeepHalfTheirLife() {
        // Links said to last twenty minutes are counted on for ten, never for nothing.
        assertFalse(linksStale(20 * 60L, 9 * 60L))
        assertTrue(linksStale(20 * 60L, 10 * 60L))
    }
}
