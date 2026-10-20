package com.blazify.video.core.library

import com.blazify.video.core.browse.readVideoName
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistLinksTest {

    private val playlist = MyPlaylist(
        "my-1", "Trips: by train / by boat",
        listOf(SavedVideo("Ab3_dE-6gH9", "First"), SavedVideo("Zz9-yY8_xX7", "Second")),
    )

    @Test
    fun aPlaylistGoesOutAsItsNameThenALinkALine() {
        assertEquals(
            "Trips: by train / by boat\nhttps://www.youtube.com/watch?v=Ab3_dE-6gH9\nhttps://www.youtube.com/watch?v=Zz9-yY8_xX7",
            PlaylistLinks.asText(playlist),
        )
        assertEquals("Trips by train by boat.txt", PlaylistLinks.fileName(playlist))
    }

    @Test
    fun aPlaylistSharedAsLinksComesBackWhole() {
        val text = PlaylistLinks.asText(playlist)
        assertEquals(listOf("Ab3_dE-6gH9", "Zz9-yY8_xX7"), PlaylistLinks.videosIn(text))
        assertEquals("Trips: by train / by boat", PlaylistLinks.nameIn(text))
        assertNull(PlaylistLinks.playlistIn(text))
    }

    @Test
    fun everyKindOfVideoLinkCountsInOrderEachOnce() {
        val pasted = """
            Watch these (https://youtu.be/Ab3_dE-6gH9?si=share) and
            youtube.com/shorts/Zz9-yY8_xX7
            https://music.youtube.com/watch?v=Mm1Nn2Oo3Pp&feature=share
            https://m.youtube.com/watch?app=desktop&v=Qq4Rr5Ss6Tt
            https://www.youtube.com/live/Uu7Vv8Ww9X0
            https://www.youtube.com/watch?v=Ab3_dE-6gH9
            Yy0Zz1Aa2Bb
            Programming
            https://notyoutube.com/watch?v=Cc3Dd4Ee5Ff
        """.trimIndent()
        assertEquals(
            listOf("Ab3_dE-6gH9", "Zz9-yY8_xX7", "Mm1Nn2Oo3Pp", "Qq4Rr5Ss6Tt", "Uu7Vv8Ww9X0", "Yy0Zz1Aa2Bb"),
            PlaylistLinks.videosIn(pasted),
        )
        // A first line with a link in it is no name.
        assertNull(PlaylistLinks.nameIn(pasted))
    }

    @Test
    fun oneLinkToAPlaylistBringsThePlaylist() {
        assertEquals("PLabcdefghijklmnop", PlaylistLinks.playlistIn("https://www.youtube.com/playlist?list=PLabcdefghijklmnop"))
        assertEquals("PLabcdefghijklmnop", PlaylistLinks.playlistIn("  https://www.youtube.com/watch?v=Ab3_dE-6gH9&list=PLabcdefghijklmnop\n"))
        assertNull(PlaylistLinks.playlistIn("https://www.youtube.com/watch?v=Ab3_dE-6gH9"))
        assertNull(PlaylistLinks.playlistIn("https://youtu.be/Ab3_dE-6gH9 https://www.youtube.com/playlist?list=PLabcdefghijklmnop"))
    }

    @Test
    fun wordsWithNoVideosHaveNone() {
        assertEquals(emptyList(), PlaylistLinks.videosIn("Some notes about nothing\nhttps://example.com/watch?v=Ab3_dE-6gH9"))
    }

    @Test
    fun makingAPlaylistKeepsTheOrderAndDropsRepeats() {
        var clock = 1_000L
        val store = LibraryStore(com.russhwolf.settings.MapSettings()) { clock++ }
        val id = store.makePlaylist("From links", listOf(SavedVideo("Bbbbbbbbbbb", ""), SavedVideo("Aaaaaaaaaaa", ""), SavedVideo("Bbbbbbbbbbb", "")))
        assertEquals(listOf("Bbbbbbbbbbb", "Aaaaaaaaaaa"), store.current.myPlaylist(id)?.videos?.map { it.id })
        store.sortPlaylist(id, PlaylistOrder.OldestAdded)
        assertEquals(listOf("Bbbbbbbbbbb", "Aaaaaaaaaaa"), store.current.myPlaylist(id)?.videos?.map { it.id })
        store.describeVideos(listOf(SavedVideo("Aaaaaaaaaaa", "Named", channelName = "Channel")))
        assertEquals(listOf("", "Named"), store.current.myPlaylist(id)?.videos?.map { it.title })
        assertEquals("Channel", store.current.myPlaylist(id)?.videos?.last()?.channelName)
    }

    @Test
    fun readsTheServicesDescriptionOfALink() {
        val answer = Json.parseToJsonElement("""{"title":"A walk in the hills","author_name":"Some Channel","type":"video"}""")
        assertEquals(SavedVideo("Ab3_dE-6gH9", "A walk in the hills", channelName = "Some Channel"), readVideoName("Ab3_dE-6gH9", answer))
        assertNull(readVideoName("Ab3_dE-6gH9", Json.parseToJsonElement("""{"error":"Not Found"}""")))
    }
}
