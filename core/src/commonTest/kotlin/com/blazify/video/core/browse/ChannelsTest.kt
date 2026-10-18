package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ChannelsTest {

    private fun lockup(id: String, title: String) = """
        {"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"$title"}}}}}
    """

    // Shaped like the service's answer, filled with made-up names and ids.
    private val channel = """
    {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
       "title":{"dynamicTextViewModel":{"text":{"content":"Test Channel"}}},
       "image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":[
         {"url":"https://img.example/a72","width":72,"height":72},{"url":"https://img.example/a160","width":160,"height":160}]}}}}},
       "banner":{"imageBannerViewModel":{"image":{"sources":[{"url":"https://img.example/banner","width":1060,"height":175}]}}},
       "metadata":{"contentMetadataViewModel":{"metadataRows":[
         {"metadataParts":[{"text":{"content":"@testchannel"}}]},
         {"metadataParts":[{"text":{"content":"577K subscribers"}},{"text":{"content":"287 videos"}}]}]}},
       "description":{"descriptionPreviewViewModel":{"description":{"content":"We make test films."}}}}}}},
     "metadata":{"channelMetadataRenderer":{"title":"Test Channel","description":"Long description"}},
     "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[
       {"tabRenderer":{"title":"Home","selected":true,"endpoint":{"browseEndpoint":{"params":"home-key"}},
         "content":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"shelfRenderer":{"content":{
           "horizontalListRenderer":{"items":[${lockup("Hh1_aA-2bB3", "On the home tab")}]}}}}]}}]}}}},
       {"tabRenderer":{"title":"Videos","endpoint":{"browseEndpoint":{"params":"videos-key"}}}},
       {"tabRenderer":{"title":"Playlists","endpoint":{"browseEndpoint":{"params":"playlists-key"}}}},
       {"expandableTabRenderer":{"title":"Search"}}
     ]}}}
    """

    private val videosTab = """
    {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[
      {"tabRenderer":{"title":"Home"}},
      {"tabRenderer":{"title":"Videos","selected":true,"content":{"richGridRenderer":{"contents":[
        {"richItemRenderer":{"content":${lockup("Vv1_aA-2bB3", "First upload")}}},
        {"richItemRenderer":{"content":${lockup("Vv2_aA-2bB3", "Second upload")}}},
        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-uploads"}}}}
      ]}}}}
    ]}}}
    """

    @Test
    fun readsTheHeader() {
        val page = assertNotNull(readChannelPage("UC_test_channel", Json.parseToJsonElement(channel)))
        assertEquals("Test Channel", page.name)
        assertEquals("@testchannel", page.handle)
        assertEquals("577K subscribers", page.subscribersText)
        assertEquals("287 videos", page.videosText)
        assertEquals("We make test films.", page.description)
        assertEquals("https://img.example/a160", page.avatar.first().url)
        assertEquals("https://img.example/banner", page.banner.first().url)
    }

    @Test
    fun readsTheTabsAndWhatItOpensOn() {
        val page = assertNotNull(readChannelPage("UC_test_channel", Json.parseToJsonElement(channel)))
        assertEquals(listOf("Home", "Videos", "Playlists"), page.tabs.map { it.title })
        assertEquals("videos-key", page.tabs[1].key)
        assertEquals("On the home tab", assertIs<Item.Video>(page.opening.items.single()).title)
    }

    @Test
    fun aTabsItemsComeFromWhereverTheyAreNested() {
        val page = collectItems(selectedTab(Json.parseToJsonElement(videosTab)))
        assertEquals(listOf("First upload", "Second upload"), page.items.map { (it as Item.Video).title })
        assertEquals("more-uploads", page.next)
    }

    @Test
    fun aSoloUploadHasNoChannelRowAndACollaborationDoes() {
        fun upload(rows: String) = Json.parseToJsonElement(
            """{"lockupViewModel":{"contentId":"Uu1_aA-2bB3","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"An upload"},
              "metadata":{"contentMetadataViewModel":{"metadataRows":$rows}}}}}}""",
        )
        val solo = assertIs<Item.Video>(readItems(upload("""[{"metadataParts":[{"text":{"content":"15K views"}},{"text":{"content":"9 days ago"}}]}]""")).single())
        assertNull(solo.channelName)
        assertEquals("15K views", solo.viewsText)
        assertEquals("9 days ago", solo.publishedText)

        val together = assertIs<Item.Video>(
            readItems(
                upload(
                    """[{"metadataParts":[{"text":{"content":"Two Channels"}}]},{"metadataParts":[]},
                       {"metadataParts":[{"text":{"content":"60K views"}},{"text":{"content":"1 month ago"}}]}]""",
                ),
            ).single(),
        )
        assertEquals("Two Channels", together.channelName)
        assertEquals("60K views", together.viewsText)
    }

    @Test
    fun withoutAHeaderOrTitleThereIsNoChannel() {
        assertNull(readChannelPage("UC_x", Json.parseToJsonElement("""{"contents":{}}""")))
    }
}
