package com.blazify.video.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VideoIdTest {

    // A made-up id: tests never name real videos.
    private val id = "Ab3_dE-6gH9"

    private fun parse(text: String) = VideoId.fromLink(text)?.value

    @Test
    fun bareId() = assertEquals(id, parse(id))

    @Test
    fun watchPage() {
        assertEquals(id, parse("https://www.youtube.com/watch?v=$id"))
        assertEquals(id, parse("https://m.youtube.com/watch?v=$id&t=42s"))
        assertEquals(id, parse("https://music.youtube.com/watch?list=PL123&v=$id"))
        assertEquals(id, parse("youtube.com/watch?feature=share&v=$id#comments"))
    }

    @Test
    fun shortLink() {
        assertEquals(id, parse("https://youtu.be/$id"))
        assertEquals(id, parse("https://youtu.be/$id?si=shareTracker&t=10"))
    }

    @Test
    fun idInThePath() {
        assertEquals(id, parse("https://www.youtube.com/shorts/$id"))
        assertEquals(id, parse("https://www.youtube.com/embed/$id?start=5"))
        assertEquals(id, parse("https://www.youtube.com/live/$id"))
        assertEquals(id, parse("https://www.youtube-nocookie.com/embed/$id"))
    }

    @Test
    fun spacesAndCaseAroundTheLink() {
        assertEquals(id, parse("  HTTPS://WWW.YOUTUBE.COM/watch?v=$id \n"))
    }

    @Test
    fun notAVideo() {
        assertNull(parse(""))
        assertNull(parse("Ab3_dE-6gH"))
        assertNull(parse("https://www.youtube.com/watch?v=tooShort"))
        assertNull(parse("https://www.youtube.com/@someChannel"))
        assertNull(parse("https://www.youtube.com/playlist?list=PL123"))
        assertNull(parse("https://notyoutube.com/watch?v=$id"))
        assertNull(parse("https://example.com/$id"))
    }
}
