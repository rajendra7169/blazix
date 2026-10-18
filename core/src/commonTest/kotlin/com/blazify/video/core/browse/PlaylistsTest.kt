package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PlaylistsTest {

    private fun lockup(id: String, title: String) = """
        {"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"$title"},
          "metadata":{"contentMetadataViewModel":{"metadataRows":[
            {"metadataParts":[{"text":{"content":"Test Channel"}}]},
            {"metadataParts":[{"text":{"content":"15K views"}},{"text":{"content":"9 days ago"}}]}]}}}}}}
    """

    // Shaped like the service's answer, filled with made-up names and ids.
    private val playlist = """
    {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
       "title":{"dynamicTextViewModel":{"text":{"content":"A test playlist"}}},
       "metadata":{"contentMetadataViewModel":{"metadataRows":[
         {"metadataParts":[{"avatarStack":{"avatarStackViewModel":{"text":{"content":"by Test Channel",
           "commandRuns":[{"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UC_test_channel"}}}}]}}}}]},
         {"metadataParts":[{"text":{"content":"Playlist"}},{"text":{"content":"32 videos"}},{"text":{"content":"17,763 views"}}]}]}},
       "description":{"descriptionPreviewViewModel":{"description":{"content":"Behind the scenes."}}},
       "heroImage":{"contentPreviewImageViewModel":{"image":{"sources":[
         {"url":"https://img.example/c168","width":168,"height":94},{"url":"https://img.example/c336","width":336,"height":188}]}}}}}}},
     "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
       {"itemSectionRenderer":{"contents":[
         ${lockup("Pp1_aA-2bB3", "First in the list")},
         ${lockup("Pp2_aA-2bB3", "Second in the list")},
         {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-in-list"}}}}
       ]}}]}}}}]}}}
    """

    @Test
    fun readsTheHeader() {
        val page = assertNotNull(readPlaylistPage("PL_test_list", Json.parseToJsonElement(playlist)))
        assertEquals("A test playlist", page.title)
        assertEquals("Test Channel", page.ownerName)
        assertEquals("UC_test_channel", page.ownerId)
        assertEquals("32 videos", page.sizeText)
        assertEquals("17,763 views", page.viewsText)
        assertEquals("Behind the scenes.", page.description)
        assertEquals("https://img.example/c336", page.cover.first().url)
    }

    @Test
    fun readsTheVideosAndTheNextPage() {
        val items = assertNotNull(readPlaylistPage("PL_test_list", Json.parseToJsonElement(playlist))).items
        assertEquals(listOf("First in the list", "Second in the list"), items.items.map { assertIs<Item.Video>(it).title })
        assertEquals("more-in-list", items.next)
    }

    @Test
    fun readsTheOlderHeaderAndTheNewerNextPageKey() {
        val older = """
        {"header":{"playlistHeaderRenderer":{"title":{"simpleText":"Uploads from Test Channel"},
           "numVideosText":{"runs":[{"text":"287"},{"text":" videos"}]},
           "ownerText":{"runs":[{"text":"Test Channel","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_test_channel"}}}]},
           "viewCountText":{"simpleText":"24,213 views"}}},
         "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
           {"itemSectionRenderer":{"contents":[
             ${lockup("Uu1_aA-2bB3", "An upload")},
             {"continuationItemViewModel":{"continuationCommand":{"innertubeCommand":{"continuationCommand":{"token":"newer-key"}}}}}
           ]}}]}}}}]}}}
        """
        val page = assertNotNull(readPlaylistPage("UU_test", Json.parseToJsonElement(older)))
        assertEquals("Uploads from Test Channel", page.title)
        assertEquals("Test Channel", page.ownerName)
        assertEquals("UC_test_channel", page.ownerId)
        assertEquals("287 videos", page.sizeText)
        assertEquals("24,213 views", page.viewsText)
        assertEquals("An upload", assertIs<Item.Video>(page.items.items.single()).title)
        assertEquals("newer-key", page.items.next)
    }

    @Test
    fun withoutATitleThereIsNoPlaylist() {
        assertNull(readPlaylistPage("PL_x", Json.parseToJsonElement("""{"contents":{}}""")))
    }
}
