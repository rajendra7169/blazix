package com.blazify.video.core.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeFeedTest {

    @Test
    fun aChannelsUploadsPlaylist() {
        assertEquals("UU_test_channel", uploadsPlaylist("UC_test_channel"))
        assertNull(uploadsPlaylist("not-a-channel"))
    }

    @Test
    fun takesInTurnsSoNoOneListFillsTheShelf() {
        assertEquals(listOf(1, 10, 100, 2, 20, 3), roundRobin(listOf(listOf(1, 2, 3), listOf(10, 20), listOf(100))))
        assertEquals(emptyList(), roundRobin(emptyList<List<Int>>()))
    }
}
