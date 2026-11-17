package com.blazify.video.ui.frame

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenFromTest {

    private fun video(id: String, short: Boolean = false) = Item.Video(
        id = VideoId.of(id)!!, title = "Video $id", channelName = "A channel", channelId = "UCsome",
        lengthSeconds = if (short) 30 else 300, viewsText = null, publishedText = null, thumbnails = emptyList(),
        isLive = false, isShort = short, badges = emptyList(),
    )

    private val list = listOf(video("aaaaaaaaaa1"), video("bbbbbbbbbb2", short = true), video("cccccccccc3"), video("dddddddddd4", short = true), video("eeeeeeeeee5"))

    @Test
    fun aVideoPlaysWithTheListAfterIt() {
        val navigator = Navigator()
        navigator.openFrom(list[2], list, "Videos from A channel")
        assertEquals("cccccccccc3", navigator.player.video?.id?.value)
        // The short videos are left out of the list the player goes on through.
        assertEquals(listOf("aaaaaaaaaa1", "cccccccccc3", "eeeeeeeeee5"), navigator.player.list?.videos?.map { it.id.value })
        assertEquals("eeeeeeeeee5", navigator.player.next?.id?.value)
    }

    @Test
    fun aShortOpensAmongTheListsShortsOnIt() {
        val navigator = Navigator()
        navigator.openFrom(list[1], list, "Shorts from A channel")
        assertEquals(Screen.Shorts("bbbbbbbbbb2", fixed = listOf("bbbbbbbbbb2", "dddddddddd4")), navigator.current.screen)
        assertNull(navigator.player.video)
    }

    @Test
    fun aShortTappedPartwayKeepsTheOnesBeforeItASwipeBack() {
        val navigator = Navigator()
        navigator.openFrom(list[3], list, "Shorts from A channel")
        assertEquals(Screen.Shorts("dddddddddd4", fixed = listOf("bbbbbbbbbb2", "dddddddddd4")), navigator.current.screen)
    }
}
