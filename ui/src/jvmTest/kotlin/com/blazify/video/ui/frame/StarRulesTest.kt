package com.blazify.video.ui.frame

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StarRulesTest {
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun asksTenDaysThenAMonthAfterAVersionOpensAndThenNoMore() {
        assertFalse(StarRules.isDue(now = 9 * day, since = 0, shown = 0))
        assertTrue(StarRules.isDue(now = 10 * day, since = 0, shown = 0))
        assertFalse(StarRules.isDue(now = 29 * day, since = 0, shown = 1))
        assertTrue(StarRules.isDue(now = 30 * day, since = 0, shown = 1))
        assertFalse(StarRules.isDue(now = 400 * day, since = 0, shown = 2))
    }
}
