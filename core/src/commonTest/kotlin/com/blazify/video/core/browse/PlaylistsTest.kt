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
    fun readsTheRowsOfThePersonsOwnPlaylist() {
        // Signed in, a playlist of one's own may list its videos in the older row shape, its next-page key
        // bundled with other commands, and a key for the suggestions below it after the list.
        val own = """
        {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
           "title":{"dynamicTextViewModel":{"text":{"content":"Mine"}}}}}}},
         "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
           {"itemSectionRenderer":{"contents":[{"playlistVideoListRenderer":{"contents":[
             {"playlistVideoRenderer":{"videoId":"Ow1_aA-2bB3","title":{"runs":[{"text":"Kept for later"}]},
               "shortBylineText":{"runs":[{"text":"Test Channel","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_test_channel"}}}]},
               "lengthSeconds":"754","videoInfo":{"runs":[{"text":"1.2M views"},{"text":" • "},{"text":"3 years ago"}]},
               "thumbnail":{"thumbnails":[{"url":"https://img.example/o1","width":168,"height":94}]}}},
             {"continuationItemRenderer":{"continuationEndpoint":{"commandExecutorCommand":{"commands":[
               {"openPopupAction":{}},{"continuationCommand":{"token":"more-of-mine"}}]}}}}
           ]}}]}},
           {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"suggestions-below"}}}}]}}}}]}}}
        """
        val items = assertNotNull(readPlaylistPage("PLmine1", Json.parseToJsonElement(own))).items
        val video = assertIs<Item.Video>(items.items.single())
        assertEquals("Kept for later", video.title)
        assertEquals("Test Channel", video.channelName)
        assertEquals("UC_test_channel", video.channelId)
        assertEquals(754, video.lengthSeconds)
        assertEquals("1.2M views", video.viewsText)
        assertEquals("3 years ago", video.publishedText)
        assertEquals("more-of-mine", items.next)
    }

    @Test
    fun theServicesSuggestionsAreNotPartOfTheList() {
        // Under the list's own rows, a section of suggested videos and a shelf of other playlists.
        val withSuggestions = """
        {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
           "title":{"dynamicTextViewModel":{"text":{"content":"Mine"}}}}}}},
         "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
           {"itemSectionRenderer":{"contents":[${lockup("Pp1_aA-2bB3", "Mine to keep")}]}},
           {"itemSectionRenderer":{"header":{"itemSectionHeaderRenderer":{"title":{"runs":[{"text":"Suggested"}]}}},
             "contents":[${lockup("Ss1_aA-2bB3", "A suggestion")}]}}]}}}}]}}}
        """
        val first = assertNotNull(readPlaylistPage("PLmine1", Json.parseToJsonElement(withSuggestions))).items
        assertEquals(listOf("Mine to keep"), first.items.map { assertIs<Item.Video>(it).title })

        val nextRows = """
        {"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
           ${lockup("Pp3_aA-2bB3", "Third in the list")},
           {"continuationItemViewModel":{"continuationCommand":{"innertubeCommand":{"continuationCommand":{"token":"after-third"}}}}}]}}]}
        """
        val more = readMoreRows(Json.parseToJsonElement(nextRows))
        assertEquals(listOf("Third in the list"), more.items.map { assertIs<Item.Video>(it).title })
        assertEquals("after-third", more.next)

        // Past the last row the service answers with suggestions only, and the list stops there.
        val onlySuggestions = """
        {"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
           {"itemSectionRenderer":{"header":{"itemSectionHeaderRenderer":{"title":{"runs":[{"text":"Suggested"}]}}},
             "contents":[{"playlistVideoRenderer":{"videoId":"Ss2_aA-2bB3","title":{"runs":[{"text":"Another suggestion"}]}}}]}},
           {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"suggested-playlists"}}}}]}}]}
        """
        val end = readMoreRows(Json.parseToJsonElement(onlySuggestions))
        assertEquals(emptyList(), end.items)
        assertNull(end.next)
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
