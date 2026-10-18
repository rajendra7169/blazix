package com.blazify.video.core.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinksTest {

    @Test
    fun aVideoLinkOpensTheVideoAtTheMomentItNames() {
        val plain = assertIs<Link.Video>(Link.of("https://www.youtube.com/watch?v=Ab3_dE-6gH9"))
        assertEquals("Ab3_dE-6gH9", plain.video.id.value)
        assertNull(plain.startSeconds)

        assertEquals(90, assertIs<Link.Video>(Link.of("https://youtu.be/Ab3_dE-6gH9?t=90")).startSeconds)
        assertEquals(3723, assertIs<Link.Video>(Link.of("https://youtube.com/watch?v=Ab3_dE-6gH9&t=1h2m3s")).startSeconds)
        assertEquals(42, assertIs<Link.Video>(Link.of("https://www.youtube.com/embed/Ab3_dE-6gH9?start=42")).startSeconds)
    }

    @Test
    fun aShortLinkIsAShort() {
        assertTrue(assertIs<Link.Video>(Link.of("https://youtube.com/shorts/Ab3_dE-6gH9")).video.isShort)
    }

    @Test
    fun playlistsAndChannelsOpenAsPages() {
        assertEquals(Link.Playlist("PLabcdefghijklmnop"), Link.of("https://www.youtube.com/playlist?list=PLabcdefghijklmnop"))
        assertEquals(Link.Channel("UCabcdefghijklmnopqrstuv"), Link.of("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv"))
        // A video in a playlist plays the video.
        assertIs<Link.Video>(Link.of("https://www.youtube.com/watch?v=Ab3_dE-6gH9&list=PLabcdefghijklmnop"))
    }

    @Test
    fun otherWordsAreNotLinks() {
        assertNull(Link.of("open films"))
        assertNull(Link.of("https://example.com/page"))
    }
}
