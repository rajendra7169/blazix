package com.blazify.video.core.browse

import kotlin.test.Test
import kotlin.test.assertEquals

class RecentRowsTest {

    @Test
    fun noSearchesMakeNoRows() {
        assertEquals(emptyList(), recentRows(emptyList(), 20))
    }

    @Test
    fun oneSearchMakesOneRow() {
        assertEquals(listOf(listOf("rain")), recentRows(listOf("rain"), 20))
    }

    @Test
    fun eachSearchGoesToTheShorterRow() {
        val rows = recentRows(listOf("a very long search indeed", "cats", "dogs", "birds"), 20)
        // The long first search fills the top row, so the next three short ones all go below it.
        assertEquals(listOf(listOf("a very long search indeed"), listOf("cats", "dogs", "birds")), rows)
    }

    @Test
    fun theNewestComeFirstAndOnlyAsManyAsAsked() {
        val searches = (1..30).map { "search $it" }
        val rows = recentRows(searches, 20)
        assertEquals(20, rows.sumOf { it.size })
        assertEquals("search 1", rows[0][0])
        assertEquals("search 2", rows[1][0])
        assertEquals(searches.take(20).toSet(), rows.flatten().toSet())
    }
}
