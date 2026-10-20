package com.blazify.video.core.account

import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.readPlaylistPage
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.library.SavedPlaylist
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.service.WebApi
import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountPlaylistsTest {

    // The service's Save list for one video, trimmed and with made-up names: Watch later, a playlist
    // holding the video, and one that doesn't.
    private val saveList = """
    {"contents":[{"addToPlaylistRenderer":{"playlists":[
      {"playlistAddToOptionRenderer":{"playlistId":"WL","title":{"simpleText":"Watch later"},"privacy":"PRIVATE","containsSelectedVideos":"NONE"}},
      {"playlistAddToOptionRenderer":{"playlistId":"PLmine1","title":{"simpleText":"Road trip"},"privacy":"PUBLIC","containsSelectedVideos":"ALL"}},
      {"playlistAddToOptionRenderer":{"playlistId":"PLmine2","title":{"runs":[{"text":"Later "},{"text":"maybe"}]},"privacy":"UNLISTED","containsSelectedVideos":"NONE"}}],
      "actions":[{"addToPlaylistCreateRenderer":{}}]}}]}
    """

    @Test
    fun readsTheAccountsPlaylistsWithWhichHoldTheVideo() {
        val found = readAccountPlaylists(Json.parseToJsonElement(saveList))
        assertEquals(listOf("WL", "PLmine1", "PLmine2"), found.map { it.id })
        assertEquals(AccountPlaylist("PLmine1", "Road trip", PlaylistPrivacy.Anyone, holds = true), found[1])
        assertEquals("Later maybe", found[2].title)
        assertEquals(PlaylistPrivacy.Unlisted, found[2].privacy)
        assertFalse(found[2].holds)
        assertEquals(emptyList(), readAccountPlaylists(Json.parseToJsonElement("{}")))
    }

    @Test
    fun aChangeFailsOnlyWhenTheServiceSaysSoOrDoesntAnswer() {
        assertTrue(editWentThrough(Json.parseToJsonElement("""{"status":"STATUS_SUCCEEDED"}""")))
        assertFalse(editWentThrough(Json.parseToJsonElement("""{"status":"STATUS_FAILED"}""")))
        assertFalse(editWentThrough(null))
    }

    @Test
    fun asksTheServiceTheWayItsOwnPageDoes() = runTest {
        withContext(Dispatchers.Default) {
            val asked = mutableListOf<Pair<String, String>>()
            val http = Http(MockEngine { request ->
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                val path = request.url.encodedPath
                if (path.endsWith("/visitor_id")) return@MockEngine respond("""{"responseContext":{"visitorData":"visitor-1"}}""", HttpStatusCode.OK, json)
                asked += path.substringAfter("/youtubei/v1/") to (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val answer = when {
                    path.endsWith("/playlist/get_add_to_playlist") -> saveList
                    path.endsWith("/playlist/create") -> """{"playlistId":"PLmade"}"""
                    asked.last().second.contains("ACTION_SET_PLAYLIST_PRIVACY") -> """{"status":"STATUS_FAILED"}"""
                    else -> """{"status":"STATUS_SUCCEEDED"}"""
                }
                respond(answer, HttpStatusCode.OK, json)
            })
            val api = WebApi(http, Visitor(http))
            val lists = AccountPlaylists(api, Playlists(api))

            val found = assertNotNull(lists.forVideo("vid00000001"))
            assertEquals(listOf("PLmine1", "PLmine2"), found.map { it.id }, "Watch later has its own row")
            assertEquals("playlist/get_add_to_playlist", asked[0].first)
            assertTrue("\"videoIds\":[\"vid00000001\"]" in asked[0].second)
            assertTrue(lists.isOwn("PLmine2"))
            assertFalse(lists.isOwn("PLsomeoneElse"))

            assertTrue(lists.add("PLmine2", "vid00000001"))
            assertEquals("browse/edit_playlist", asked[1].first)
            assertTrue("\"playlistId\":\"PLmine2\"" in asked[1].second)
            assertTrue("\"addedVideoId\":\"vid00000001\",\"action\":\"ACTION_ADD_VIDEO\"" in asked[1].second)

            assertTrue(lists.remove("PLmine1", "vid00000001"))
            assertTrue("\"removedVideoId\":\"vid00000001\",\"action\":\"ACTION_REMOVE_VIDEO_BY_VIDEO_ID\"" in asked[2].second)

            assertEquals("PLmade", lists.create("  Night drive ", PlaylistPrivacy.OnlyYou, listOf("vid00000001")))
            assertEquals("playlist/create", asked[3].first)
            assertTrue("\"title\":\"Night drive\",\"privacyStatus\":\"PRIVATE\",\"videoIds\":[\"vid00000001\"]" in asked[3].second)
            assertEquals(PlaylistPrivacy.OnlyYou, lists.known("PLmade")?.privacy, "a playlist made here is known as the person's own")

            assertTrue(lists.rename("PLmade", "Night drives"))
            assertTrue("\"action\":\"ACTION_SET_PLAYLIST_NAME\",\"playlistName\":\"Night drives\"" in asked[4].second)
            assertEquals("Night drives", lists.known("PLmade")?.title)
            assertFalse(lists.rename("PLmade", "   "), "an empty name isn't sent")
            assertEquals(5, asked.size)

            assertFalse(lists.changePrivacy("PLmade", PlaylistPrivacy.Anyone), "the service said it failed")
            assertTrue("\"playlistPrivacy\":\"PUBLIC\"" in asked[5].second)
            assertEquals(PlaylistPrivacy.OnlyYou, lists.known("PLmade")?.privacy, "a change not taken isn't kept")

            assertTrue(lists.delete("PLmade"))
            assertEquals("playlist/delete", asked[6].first)
            assertTrue("\"playlistId\":\"PLmade\"" in asked[6].second)
            assertFalse(lists.isOwn("PLmade"))
        }
    }

    @Test
    fun aPlaylistPageKnowsItIsThePersonsOwn() {
        // Two pages in the newer header, trimmed: the person's own, whose rows offer "Remove from" it and
        // whose header says Private; and someone else's, whose rows only offer Watch later.
        fun page(id: String, removable: String, word: String) = """
        {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
          "title":{"dynamicTextViewModel":{"text":{"content":"A list"}}},
          "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"$word"}},{"text":{"content":"3 videos"}}]}]}}}}}},
         "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
           {"itemSectionRenderer":{"contents":[{"playlistVideoListRenderer":{"contents":[
             {"playlistVideoRenderer":{"videoId":"vid00000001","title":{"runs":[{"text":"A video"}]},
               "menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"serviceEndpoint":{"playlistEditEndpoint":{"playlistId":"$removable",
                 "actions":[{"setVideoId":"set-1","action":"ACTION_REMOVE_VIDEO"}]}}}}]}}}}]}}]}}]}}}}]}}}
        """
        val mine = assertNotNull(readPlaylistPage("PLmine1", Json.parseToJsonElement(page("PLmine1", "PLmine1", "Private"))))
        assertTrue(mine.editable)
        assertEquals(PlaylistPrivacy.OnlyYou, mine.privacy)

        val theirs = assertNotNull(readPlaylistPage("PLtheirs", Json.parseToJsonElement(page("PLtheirs", "WL", "Playlist"))))
        assertFalse(theirs.editable)
        assertNull(theirs.privacy)

        val liked = assertNotNull(readPlaylistPage("LL", Json.parseToJsonElement(page("LL", "LL", "Private"))))
        assertFalse(liked.editable, "Liked videos is the service's own list")

        val older = """
        {"header":{"playlistHeaderRenderer":{"title":{"simpleText":"Older"},"privacy":"UNLISTED","isEditable":true}}}
        """
        val old = assertNotNull(readPlaylistPage("PLolder", Json.parseToJsonElement(older)))
        assertTrue(old.editable)
        assertEquals(PlaylistPrivacy.Unlisted, old.privacy)
    }

    @Test
    fun theLibraryKeepsAndForgetsTheAccountsPlaylists() {
        var clock = 100L
        val store = LibraryStore(MapSettings()) { clock++ }
        store.togglePlaylist(SavedPlaylist("PLother", "Someone's list"))
        store.keepPlaylist(SavedPlaylist("PLmade", "Night drive"))
        assertEquals(listOf("PLmade", "PLother"), store.current.playlists.map { it.id }, "a new one comes first")

        val before = store.current.playlists.first().at
        store.keepPlaylist(SavedPlaylist("PLmade", "Night drives"))
        assertEquals("Night drives", store.current.playlists.first().title)
        assertEquals(before, store.current.playlists.first().at, "a renamed one stays in its place")
        assertEquals(2, store.current.playlists.size)

        store.forgetPlaylist("PLmade")
        assertEquals(listOf("PLother"), store.current.playlists.map { it.id })
    }
}
