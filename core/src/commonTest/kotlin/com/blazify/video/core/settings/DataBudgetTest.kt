package com.blazify.video.core.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataBudgetTest {

    private val mb = 1024L * 1024

    @Test
    fun theCountStartsAgainEachMonth() {
        var month = "2026-10"
        val usage = DataUsageStore(MapSettings()) { month }
        usage.add(300 * mb)
        usage.add(200 * mb)
        assertEquals(500 * mb, usage.thisMonth)
        month = "2026-11"
        assertEquals(0, usage.thisMonth)
        usage.add(10 * mb)
        assertEquals(10 * mb, usage.thisMonth)
    }

    @Test
    fun qualityStepsDownAsTheBudgetRunsOut() {
        assertNull(budgetHeight(700 * mb, 1024))
        assertEquals(480, budgetHeight(800 * mb, 1024))
        assertEquals(360, budgetHeight(950 * mb, 1024))
        assertEquals(144, budgetHeight(1100 * mb, 1024))
    }

    @Test
    fun noBudgetMeansNoLimit() {
        assertNull(budgetHeight(50_000 * mb, 0))
    }
}
