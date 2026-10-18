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

    // The newer parts of a channel's answer: the tick, the links line, the about key, the search tab,
    // the featured video and a playlist shelf on Home. Made-up names and ids, the service's shapes.
    private val fullHeader = """
    {"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{
       "title":{"dynamicTextViewModel":{"text":{"content":"Test Channel","attachmentRuns":[{"element":{"type":{"imageType":{"image":{"sources":[
         {"clientResource":{"imageName":"CHECK_CIRCLE_FILLED"}}]}}}}}]}}},
       "attribution":{"attributionViewModel":{"text":{"content":" example.org"},"suffix":{"content":"and 3 more links"}}},
       "description":{"descriptionPreviewViewModel":{"description":{"content":"We make test films."},
         "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"showEngagementPanelEndpoint":{"engagementPanel":{
           "content":{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"about-key"}}}}}}}}}}}}}}}},
     "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[
       {"tabRenderer":{"title":"Home","selected":true,"endpoint":{"browseEndpoint":{"params":"EghmZWF0dXJlZPIGBAoCMgA%3D"}},
         "content":{"sectionListRenderer":{"contents":[
           {"itemSectionRenderer":{"contents":[{"channelVideoPlayerRenderer":{"videoId":"Ff1_aA-2bB3","title":{"runs":[{"text":"Our showreel"}]},
             "viewCountText":{"simpleText":"5,000 views"},"publishedTimeText":{"runs":[{"text":"3 months ago"}]}}}]}},
           {"itemSectionRenderer":{"contents":[{"shelfRenderer":{"title":{"runs":[{"text":"Short films"}]},
             "endpoint":{"browseEndpoint":{"browseId":"VLPLtest_playlist"}},
             "content":{"horizontalListRenderer":{"items":[${lockup("Ss1_aA-2bB3", "A short film")}]}}}}]}}]}}}},
       {"tabRenderer":{"title":"Vídeos","endpoint":{"browseEndpoint":{"params":"EgZ2aWRlb3PyBgQKAjoA"}}}},
       {"tabRenderer":{"title":"Shorts","endpoint":{"browseEndpoint":{"params":"EgZzaG9ydHPyBgUKA5oBAA%3D%3D"}}}},
       {"tabRenderer":{"title":"Live","endpoint":{"browseEndpoint":{"params":"EgdzdHJlYW1z8gYECgJ6AA%3D%3D"}}}},
       {"tabRenderer":{"title":"Posts","endpoint":{"browseEndpoint":{"params":"EgVwb3N0c_IGBAoCSgA%3D"}}}},
       {"expandableTabRenderer":{"title":"Search","endpoint":{"browseEndpoint":{"params":"search-key"}}}}
     ]}}}
    """

    @Test
    fun readsTheTickTheLinksAndTheWayToTheAboutPanel() {
        val page = assertNotNull(readChannelPage("UC_test_channel", Json.parseToJsonElement(fullHeader)))
        assertEquals(true, page.verified)
        assertEquals("example.org and 3 more links", page.linksText)
        assertEquals("about-key", page.aboutKey)
        assertEquals("search-key", page.searchKey)
    }

    @Test
    fun readsTheFeaturedVideoAndTheHomeShelves() {
        val page = assertNotNull(readChannelPage("UC_test_channel", Json.parseToJsonElement(fullHeader)))
        val featured = assertNotNull(page.featured)
        assertEquals("Ff1_aA-2bB3", featured.id.value)
        assertEquals("Our showreel", featured.title)
        assertEquals("5,000 views", featured.viewsText)
        val shelf = page.sections.single()
        assertEquals("Short films", shelf.title)
        assertEquals("PLtest_playlist", shelf.playlistId)
        assertEquals("A short film", (shelf.items.single() as Item.Video).title)
    }

    @Test
    fun knowsEachTabByItsNameInsideWhateverItsTitleSays() {
        val page = assertNotNull(readChannelPage("UC_test_channel", Json.parseToJsonElement(fullHeader)))
        assertEquals(
            listOf(ChannelTabKind.Home, ChannelTabKind.Videos, ChannelTabKind.Shorts, ChannelTabKind.Live, ChannelTabKind.Posts),
            page.tabs.map { it.kind },
        )
        assertEquals(ChannelTabKind.Playlists, tabKind("EglwbGF5bGlzdHPyBgoKCEIGCgIQaCIA"))
        assertEquals(ChannelTabKind.Other, tabKind("not a key"))
    }

    @Test
    fun readsTheOrdersATabCanBeShownIn() {
        val sorts = readSorts(Json.parseToJsonElement("""
            {"richGridRenderer":{"header":{"chipBarViewModel":{"chips":[
              {"chipViewModel":{"text":"Latest","selected":true,"tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"latest-key"}}}}},
              {"chipViewModel":{"text":"Popular","selected":false,"tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"popular-key"}}}}}]}}}}
        """))
        assertEquals(listOf("Latest", "Popular"), sorts.map { it.title })
        assertEquals(listOf(true, false), sorts.map { it.selected })
        assertEquals("popular-key", sorts[1].key)
    }

    @Test
    fun readsWhatAChannelSaysAboutItself() {
        val about = assertNotNull(readAbout(Json.parseToJsonElement("""
            {"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[{"aboutChannelRenderer":{"metadata":{
              "aboutChannelViewModel":{"description":"The whole story.","subscriberCountText":"577K subscribers","viewCountText":"9,000,000 views",
                "joinedDateText":{"content":"Joined May 29, 2008"},"videoCountText":"287 videos","displayCanonicalChannelUrl":"www.youtube.com/@testchannel",
                "links":[{"channelExternalLinkViewModel":{"title":{"content":"Our site"},"link":{"content":"example.org"}}}]}}}}]}}]}
        """)))
        assertEquals("The whole story.", about.description)
        assertEquals("Joined May 29, 2008", about.joinedText)
        assertEquals("9,000,000 views", about.viewsText)
        assertEquals("www.youtube.com/@testchannel", about.address)
        assertEquals(listOf(ChannelLink("Our site", "https://example.org")), about.links)
    }

    @Test
    fun readsPostsWithTheirPicturesVideosAndPolls() {
        val page = readPosts(Json.parseToJsonElement("""
            {"contents":[
              {"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"P1","authorText":{"runs":[{"text":"Test Channel"}]},
                "contentText":{"runs":[{"text":"Look at "},{"text":"this"}]},"publishedTimeText":{"runs":[{"text":"3 days ago"}]},
                "voteCount":{"simpleText":"615"},
                "actionButtons":{"commentActionButtonsRenderer":{"replyButton":{"buttonRenderer":{"text":{"simpleText":"27"}}}}},
                "backstageAttachment":{"backstageImageRenderer":{"image":{"thumbnails":[{"url":"https://img.example/p","width":288,"height":288}]}}}}}}},
              {"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"P2","contentText":{"runs":[{"text":"Which one?"}]},
                "backstageAttachment":{"pollRenderer":{"choices":[{"text":{"runs":[{"text":"Red"}]}},{"text":{"runs":[{"text":"Blue"}]}}]}}}}}},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-posts"}}}}
            ]}
        """))
        assertEquals(listOf("P1", "P2"), page.posts.map { it.id })
        val first = page.posts[0]
        assertEquals("Look at this", first.text)
        assertEquals("615", first.likesText)
        assertEquals("27 comments", first.commentsText)
        assertEquals("https://img.example/p", first.images.single().first().url)
        assertEquals(listOf("Red", "Blue"), page.posts[1].poll)
        assertEquals("more-posts", page.next)
    }
}
