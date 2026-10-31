package com.blazify.video.core.browse

import com.blazify.video.core.net.Http
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.service.WebApi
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchTest {

    private fun video(id: String, short: Boolean) = Item.Video(com.blazify.video.core.VideoId.fromLink(id)!!, id, null, null, null, null, null, emptyList(), false, short, emptyList())

    @Test
    fun shortsGoTogetherInOneShelfUnderAChannelPutFirst() {
        val channel = Item.Channel("UC_test", "Test", null, null, null, emptyList())
        val mixed = listOf(channel, video("Video_aaaa1", false), video("Short_aaaa1", true), video("Video_aaaa2", false), video("Short_aaaa2", true))
        val arranged = withOneShortsShelf(mixed, listOf(video("Short_aaaa2", true), video("Short_aaaa3", true)))
        assertEquals(listOf("UC_test", "Short_aaaa1", "Short_aaaa2", "Short_aaaa3", "Video_aaaa1", "Video_aaaa2"), arranged.map { if (it is Item.Video) it.id.value else (it as Item.Channel).id })
    }

    @Test
    fun aSearchWithFewShortsAsksForMore() {
        assertFalse(needsMoreShorts(emptyList()), "nothing found yet, nothing to add to")
        assertTrue(needsMoreShorts(listOf(video("Video_aaaa1", false))))
        assertFalse(needsMoreShorts(List(5) { video("Short_aaaa$it", true) }))
    }

    @Test
    fun aChipsAnswerReplacesTheResultsAndNamesTheChips() {
        val answer = Json.parseToJsonElement("""
        {"onResponseReceivedCommands":[
          {"reloadContinuationItemsCommand":{"slot":"RELOAD_CONTINUATION_SLOT_BODY","continuationItems":[{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[
            {"itemSectionRenderer":{"contents":[{"videoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"runs":[{"text":"A test video"}]}}}]}}
          ]}}}}]}},
          {"reloadContinuationItemsCommand":{"slot":"RELOAD_CONTINUATION_SLOT_HEADER","continuationItems":[{"searchHeaderRenderer":{"chipBar":{"chipCloudRenderer":{"chips":[
            {"chipCloudChipRenderer":{"text":{"simpleText":"All"},"navigationEndpoint":{"continuationCommand":{"token":"all-key"}}}},
            {"chipCloudChipRenderer":{"text":{"simpleText":"Videos"},"isSelected":true,"navigationEndpoint":{}}}
          ]}}}}]}}
        ]}
        """)
        val page = readSearchPage(answer)
        assertEquals(1, page.items.size)
        assertEquals(listOf(SearchChip("All", "all-key", false), SearchChip("Videos", null, true)), page.chips)
    }

    // Shaped like the service's answer, filled with made-up names and ids.
    private val firstPage = """
    {"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[
      {"itemSectionRenderer":{"contents":[
        {"channelRenderer":{"channelId":"UC_test_channel","title":{"simpleText":"Test Channel"},
          "subscriberCountText":{"simpleText":"@testchannel"},"videoCountText":{"simpleText":"12K subscribers"},
          "descriptionSnippet":{"runs":[{"text":"Films "},{"text":"made here","bold":true}]},
          "thumbnail":{"thumbnails":[{"url":"//img.example/c88","width":88,"height":88},{"url":"//img.example/c176","width":176,"height":176}]}}},
        {"videoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"runs":[{"text":"A test video"}]},
          "ownerText":{"runs":[{"text":"Test Channel","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_test_channel"}}}]},
          "lengthText":{"simpleText":"1:02:03"},"viewCountText":{"simpleText":"1,234 views"},
          "publishedTimeText":{"simpleText":"3 days ago"},
          "badges":[{"metadataBadgeRenderer":{"label":"4K"}},{"metadataBadgeRenderer":{"label":"CC"}}],
          "thumbnail":{"thumbnails":[{"url":"https://img.example/v360","width":360,"height":202},{"url":"https://img.example/v720","width":720,"height":404}]}}},
        {"videoRenderer":{"videoId":"Zz9_yY-8xX7","title":{"runs":[{"text":"A live test"}]},
          "thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{"style":"LIVE"}}]}},
        {"lockupViewModel":{"contentId":"PL_test_list","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST",
          "contentImage":{"collectionThumbnailViewModel":{"primaryThumbnail":{"thumbnailViewModel":{
            "image":{"sources":[{"url":"https://img.example/p","width":360,"height":202}]},
            "overlays":[{"thumbnailOverlayBadgeViewModel":{"thumbnailBadges":[{"thumbnailBadgeViewModel":{"text":"17 videos"}}]}}]}}}},
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"A test playlist"},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Test Channel"}},{"text":{"content":"Playlist"}}]}]}}}}}},
        {"lockupViewModel":{"contentId":"RD_mix","contentType":"LOCKUP_CONTENT_TYPE_SOMETHING_ELSE"}},
        {"gridShelfViewModel":{"contents":[
          {"shortsLockupViewModel":{"entityId":"shorts-shelf-item-Sh0rt_id-1",
            "onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"Sh0rt_id-12"}}},
            "overlayMetadata":{"primaryText":{"content":"A short test"},"secondaryText":{"content":"303 views"}}}}
        ]}},
        {"adSlotRenderer":{}},
        {"videoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"runs":[{"text":"A test video again"}]}}}
      ]}},
      {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-page-key"}}}}
    ]}}}}}
    """

    private val laterPage = """
    {"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":[
      {"itemSectionRenderer":{"contents":[{"videoRenderer":{"videoId":"Cc3_dD-4eE5","title":{"simpleText":"Page two"}}}]}}
    ]}}]}
    """

    private fun read(text: String) = readSearchPage(Json.parseToJsonElement(text))

    @Test
    fun readsEveryKindOfResult() {
        val page = read(firstPage)
        assertEquals("next-page-key", page.next)
        val kinds = page.items.map { it::class.simpleName }
        assertEquals(listOf("Channel", "Video", "Video", "Playlist", "Video"), kinds, "ads, mixes and repeats are left out")
    }

    @Test
    fun readsAVideo() {
        val video = assertIs<Item.Video>(read(firstPage).items[1])
        assertEquals("Ab3_dE-6gH9", video.id.value)
        assertEquals("A test video", video.title)
        assertEquals("Test Channel", video.channelName)
        assertEquals("UC_test_channel", video.channelId)
        assertEquals(3723, video.lengthSeconds)
        assertEquals("1,234 views", video.viewsText)
        assertEquals("3 days ago", video.publishedText)
        assertEquals(listOf("4K", "CC"), video.badges)
        assertEquals("https://img.example/v720", video.thumbnails.first().url)
        assertFalse(video.isLive)
        assertTrue(assertIs<Item.Video>(read(firstPage).items[2]).isLive)
    }

    @Test
    fun readsAChannelWithItsHandleAndCountSortedOut() {
        val channel = assertIs<Item.Channel>(read(firstPage).items[0])
        assertEquals("@testchannel", channel.handle)
        assertEquals("12K subscribers", channel.subscribersText)
        assertEquals("Films made here", channel.description)
        assertEquals("https://img.example/c176", channel.thumbnails.first().url)
    }

    @Test
    fun readsAPlaylistAndAShortVideo() {
        val items = read(firstPage).items
        val playlist = assertIs<Item.Playlist>(items[3])
        assertEquals("PL_test_list", playlist.id)
        assertEquals("A test playlist", playlist.title)
        assertEquals("Test Channel", playlist.channelName)
        assertEquals("17 videos", playlist.sizeText)

        val short = assertIs<Item.Video>(items[4])
        assertEquals("Sh0rt_id-12", short.id.value)
        assertTrue(short.isShort)
        assertEquals("303 views", short.viewsText)
    }

    @Test
    fun readsALaterPage() {
        val page = read(laterPage)
        assertEquals("Page two", assertIs<Item.Video>(page.items.single()).title)
        assertNull(page.next)
    }

    @Test
    fun anUnknownAnswerIsAnEmptyPage() {
        assertEquals(Page(emptyList(), null), read("""{"somethingElse":{}}"""))
    }

    @Test
    fun durations() {
        assertEquals(45, parseDuration("0:45"))
        assertEquals(465, parseDuration("7:45"))
        assertEquals(3723, parseDuration("1:02:03"))
        assertNull(parseDuration("LIVE"))
    }

    @Test
    fun asksForTheQueryAndThenTheNextPage() = runTest {
        withContext(Dispatchers.Default) {
            val bodies = mutableListOf<String>()
            val http = Http(MockEngine { request ->
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                if (request.url.encodedPath.endsWith("/visitor_id")) {
                    return@MockEngine respond("""{"responseContext":{"visitorData":"visitor-1"}}""", HttpStatusCode.OK, json)
                }
                bodies += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                respond(if (bodies.size == 1) firstPage else laterPage, HttpStatusCode.OK, json)
            })
            val search = Search(WebApi(http, Visitor(http)))

            val first = assertNotNull(search.first("open films"))
            assertTrue("\"query\":\"open films\"" in bodies[0])
            assertTrue("\"visitorData\":\"visitor-1\"" in bodies[0])

            search.more(first.next!!)
            assertTrue("\"continuation\":\"next-page-key\"" in bodies[1])
            assertTrue("params" !in bodies[0], "an unfiltered search sends no filter")

            search.first("open films", SearchFilter.Shorts)
            assertTrue("\"params\":\"EgIQCQ==\"" in bodies[2])
        }
    }
}
