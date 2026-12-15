package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoPagesTest {

    private val id = VideoId.of("Ab3_dE-6gH9")!!

    // Shaped like the service's answer, filled with made-up names and ids.
    private val page = """
    {"contents":{"twoColumnWatchNextResults":{
      "results":{"results":{"contents":[
        {"videoPrimaryInfoRenderer":{
          "title":{"runs":[{"text":"A test video"}]},
          "viewCount":{"videoViewCountRenderer":{"viewCount":{"simpleText":"1,234,567 views"}}},
          "dateText":{"simpleText":"Premiered Apr 4, 2019"},
          "relativeDateText":{"simpleText":"7 years ago"},
          "videoActions":{"menuRenderer":{"topLevelButtons":[{"segmentedLikeDislikeButtonViewModel":{
            "likeButtonViewModel":{"likeButtonViewModel":{"toggleButtonViewModel":{"toggleButtonViewModel":{
              "defaultButtonViewModel":{"buttonViewModel":{"title":"381K",
                "accessibilityText":"like this video along with 381,669 other people"}}}}}}}}]}}}},
        {"videoSecondaryInfoRenderer":{
          "owner":{"videoOwnerRenderer":{
            "title":{"runs":[{"text":"Test Channel","navigationEndpoint":{"browseEndpoint":{"browseId":"UC_test_channel"}}}]},
            "subscriberCountText":{"simpleText":"577K subscribers"},
            "thumbnail":{"thumbnails":[{"url":"https://img.example/a48","width":48,"height":48}]}}},
          "attributedDescription":{"content":"Line one\nLine two"}}}
      ]}},
      "secondaryResults":{"secondaryResults":{"results":[
        {"lockupViewModel":{"contentId":"Rr1_aA-2bB3","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
          "contentImage":{"thumbnailViewModel":{
            "image":{"sources":[{"url":"https://img.example/r","width":168,"height":94}]},
            "overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[{"thumbnailBadgeViewModel":{"text":"11:46","badgeStyle":"THUMBNAIL_OVERLAY_BADGE_STYLE_DEFAULT"}}]}}]}},
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"A related test"},
            "image":{"decoratedAvatarViewModel":{"rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UC_other"}}}}}}},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[
              {"metadataParts":[{"text":{"content":"Other Channel"}}]},
              {"metadataParts":[{"text":{"content":"9.2M"}},{"text":{"content":"10mo ago"}}]}]}}}}}},
        {"lockupViewModel":{"contentId":"Ll1_vV-2eE3","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
          "contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[
            {"thumbnailBadgeViewModel":{"text":"LIVE","badgeStyle":"THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE"}}]}}]}},
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"A live related test"}}}}},
        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-related"}}}}
      ]}}
    }}}
    """

    private fun read() = assertNotNull(readVideoPage(id, Json.parseToJsonElement(page)))

    @Test
    fun readsTheDetails() {
        val video = read()
        assertEquals("A test video", video.title)
        assertEquals("1,234,567 views", video.viewsText)
        assertEquals("Premiered Apr 4, 2019", video.dateText)
        assertEquals("7 years ago", video.relativeDateText)
        assertEquals("Line one\nLine two", video.description)
    }

    @Test
    fun readsTheLikes() {
        val video = read()
        assertEquals(381669, video.likes)
        assertEquals("381K", video.likesText)
    }

    @Test
    fun readsTheChannel() {
        val channel = assertNotNull(read().channel)
        assertEquals("UC_test_channel", channel.id)
        assertEquals("Test Channel", channel.name)
        assertEquals("577K subscribers", channel.subscribersText)
    }

    @Test
    fun readsTheRelatedVideos() {
        val related = read().related
        assertEquals("more-related", related.next)
        val first = assertIs<Item.Video>(related.items[0])
        assertEquals("Rr1_aA-2bB3", first.id.value)
        assertEquals("A related test", first.title)
        assertEquals("Other Channel", first.channelName)
        assertEquals("UC_other", first.channelId)
        assertEquals(706, first.lengthSeconds)
        assertEquals("9.2M", first.viewsText)
        assertEquals("10mo ago", first.publishedText)

        val live = assertIs<Item.Video>(related.items[1])
        assertTrue(live.isLive)
        assertNull(live.lengthSeconds)
    }

    @Test
    fun aPageWithoutWatchResultsIsNull() {
        assertNull(readVideoPage(id, Json.parseToJsonElement("""{"contents":{}}""")))
    }

    @Test
    fun numbersInWords() {
        assertEquals(381669, firstNumber("like this video along with 381,669 other people"))
        assertEquals(7, firstNumber("7 likes"))
        assertNull(firstNumber("no numbers"))
    }

    @Test
    fun readsChaptersInOrder() {
        val answer = """
        {"playerOverlays":{"playerOverlayRenderer":{"decoratedPlayerBarRenderer":{"decoratedPlayerBarRenderer":{"playerBar":{
          "multiMarkersPlayerBarRenderer":{"markersMap":[{"key":"DESCRIPTION_CHAPTERS","value":{"chapters":[
            {"chapterRenderer":{"title":{"simpleText":"Second part"},"timeRangeStartMillis":95000,
              "thumbnail":{"thumbnails":[{"url":"https://img.example/c2","width":168,"height":94}]}}},
            {"chapterRenderer":{"title":{"simpleText":"Opening"},"timeRangeStartMillis":0}}
          ]}}]}}}}}}}
        """
        val chapters = readChapters(Json.parseToJsonElement(answer))
        assertEquals(listOf(Chapter("Opening", 0, null), Chapter("Second part", 95_000, "https://img.example/c2")), chapters)
        assertEquals(emptyList(), readChapters(Json.parseToJsonElement("{}")))
    }

    @Test
    fun readsHowMuchEachStretchIsReplayed() {
        val answer = Json.parseToJsonElement(
            """
            {"frameworkUpdates":{"entityBatchUpdate":{"mutations":[
              {"payload":{"commentEntityPayload":{}}},
              {"payload":{"macroMarkersListEntity":{"markersList":{
                "markerType":"MARKER_TYPE_HEATMAP",
                "markers":[
                  {"startMillis":"0","durationMillis":"1000","intensityScoreNormalized":0.25},
                  {"startMillis":"1000","durationMillis":"1000","intensityScoreNormalized":1},
                  {"startMillis":"2000","durationMillis":"1000","intensityScoreNormalized":0.5}
                ],
                "markersDecoration":{"timedMarkerDecorations":[
                  {"decorationTimeMillis":2500,"label":{"runs":[{"text":"Most replayed"}]}},
                  {"decorationTimeMillis":1500,"label":{"runs":[{"text":"Most replayed"}]}}
                ]}
              }}}}
            ]}}}
            """,
        )
        assertEquals(listOf(0.25f, 1f, 0.5f), readReplays(answer))
        assertEquals(listOf(1500L, 2500L), readMostReplayed(answer))
        assertEquals(emptyList(), readReplays(Json.parseToJsonElement("""{"contents":{}}""")))
    }

    @Test
    fun readsTheCommentCountFromTheCommentsPanel() {
        val answer = Json.parseToJsonElement(
            """
            {"engagementPanels":[
              {"engagementPanelSectionListRenderer":{"panelIdentifier":"engagement-panel-structured-description"}},
              {"engagementPanelSectionListRenderer":{"panelIdentifier":"engagement-panel-comments-section",
                "header":{"engagementPanelTitleHeaderRenderer":{"title":{"runs":[{"text":"Comments"}]},"contextualInfo":{"runs":[{"text":"1.2K"}]}}}}}
            ]}
            """,
        )
        assertEquals("1.2K", readCommentsText(answer))
        assertEquals(null, readCommentsText(Json.parseToJsonElement("""{"engagementPanels":[]}""")))
    }

    @Test
    fun readsTheKeyToTheLiveChatAndWhetherItIsAReplay() {
        val answer = """{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
          {"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Soon"}]},
            "viewCount":{"videoViewCountRenderer":{"viewCount":{"runs":[{"text":"12 waiting"}]},"isLive":true}},
            "dateText":{"simpleText":"Scheduled for Oct 20, 2026"}}}]}},
          "conversationBar":{"liveChatRenderer":{"continuations":[{"reloadContinuationData":{"continuation":"chat-key"}}],"isReplay":true}}}}}"""
        val video = assertNotNull(readVideoPage(id, Json.parseToJsonElement(answer)))
        assertEquals("chat-key", video.chatKey)
        assertTrue(video.chatReplay)
        assertTrue(video.waiting)
    }

    @Test
    fun aVideoWithoutAChatHasNoKey() {
        val video = read()
        assertNull(video.chatKey)
        assertEquals(false, video.waiting)
    }

    @Test
    fun aVideoBySeveralChannelsIsOwnedByTheFirstOneListed() {
        val answer = """{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
          {"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Made together"}]}}},
          {"videoSecondaryInfoRenderer":{"owner":{"videoOwnerRenderer":{
            "attributedTitle":{"content":"First Maker and 2 more"},
            "navigationEndpoint":{"showDialogCommand":{"panelLoadingStrategy":{"inlineContent":{"dialogViewModel":{
              "customContent":{"listViewModel":{"listItems":[
                {"listItemViewModel":{
                  "title":{"content":"First Maker","commandRuns":[{"startIndex":0,"length":11,
                    "onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UC_first_maker"}}}}]},
                  "subtitle":{"content":"\u200e\u2068@firstmaker\u2069 \u2022 \u20681.2M subscribers\u2069"},
                  "leadingAccessory":{"avatarViewModel":{"image":{"sources":[{"url":"https://example.com/first.jpg"}]}}}}},
                {"listItemViewModel":{"title":{"content":"Second Maker"}}}
              ]}}}}}}}}}}}
        ]}}}}}"""
        val channel = assertNotNull(assertNotNull(readVideoPage(id, Json.parseToJsonElement(answer))).channel)
        assertEquals("UC_first_maker", channel.id)
        assertEquals("First Maker", channel.name)
        assertEquals("@firstmaker", channel.handle)
        assertEquals("1.2M subscribers", channel.subscribersText)
        assertEquals("https://example.com/first.jpg", channel.thumbnails.single().url)
    }
}
