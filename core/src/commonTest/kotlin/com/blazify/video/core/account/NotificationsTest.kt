package com.blazify.video.core.account

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationsTest {

    // Made-up answers shaped like the service's bell: an upload, a reply to a comment, a post and a short.
    private val first = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
          "header":{"simpleMenuHeaderRenderer":{"title":{"simpleText":"Notifications"}}},
          "sections":[{"multiPageMenuNotificationSectionRenderer":{"items":[
            {"notificationRenderer":{
              "thumbnail":{"thumbnails":[{"url":"//yt3.example/avatar-s48","width":48},{"url":"https://yt3.example/avatar-s88","width":88}]},
              "videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg"}]},
              "shortMessage":{"simpleText":"Test Channel uploaded: A long­word title"},
              "sentTimeText":{"simpleText":"2 hours ago"},
              "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/watch?v=AAAAAAAAAAA"}},"watchEndpoint":{"videoId":"AAAAAAAAAAA"}},
              "read":false,
              "notificationId":"1001"}},
            {"notificationRenderer":{
              "thumbnail":{"thumbnails":[{"url":"https://yt3.example/person"}]},
              "videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/BBBBBBBBBBB/hqdefault.jpg"}]},
              "shortMessage":{"runs":[{"text":"Someone"},{"text":" replied to you: "},{"text":"thanks!"}]},
              "sentTimeText":{"simpleText":"1 day ago"},
              "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/watch?v=BBBBBBBBBBB&lc=UgxReply123.456"}},
                "watchEndpoint":{"videoId":"BBBBBBBBBBB","params":"abc"}},
              "read":true,
              "notificationId":"1002"}},
            {"notificationRenderer":{
              "thumbnail":{"thumbnails":[{"url":"https://yt3.example/channel"}]},
              "shortMessage":{"simpleText":"Test Channel posted: Hello"},
              "sentTimeText":{"simpleText":"3 days ago"},
              "navigationEndpoint":{"browseEndpoint":{"browseId":"UC_testchannel","canonicalBaseUrl":"/post/Ugkx1"}},
              "read":false,
              "notificationId":"1003"}},
            {"notificationRenderer":{
              "shortMessage":{"simpleText":"Test Channel uploaded a short"},
              "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/shorts/CCCCCCCCCCC"}},"reelWatchEndpoint":{"videoId":"CCCCCCCCCCC"}},
              "notificationId":"1004"}},
            {"notificationRenderer":{"sentTimeText":{"simpleText":"no message"}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"getNotificationMenuEndpoint":{"ctoken":"NEXT_PAGE_1"}}}}
          ]}}]}}}}]}
    """.trimIndent()

    private val later = """
        {"actions":[{"appendContinuationItemsAction":{"continuationItems":[
          {"notificationRenderer":{"shortMessage":{"simpleText":"Test Channel uploaded: Older"},
            "navigationEndpoint":{"watchEndpoint":{"videoId":"DDDDDDDDDDD"}},"notificationId":"1005","read":true}}
        ]}}]}
    """.trimIndent()

    @Test
    fun readsTheFirstPageAndTheKeyToTheNext() {
        val page = readNotifications(Json.parseToJsonElement(first))
        assertEquals(listOf("1001", "1002", "1003", "1004"), page.items.map { it.id })
        assertEquals("NEXT_PAGE_1", page.next)
    }

    @Test
    fun anUploadOpensItsVideo() {
        val upload = readNotifications(Json.parseToJsonElement(first)).items[0]
        assertEquals("Test Channel uploaded: A longword title", upload.text)
        assertEquals("2 hours ago", upload.sentText)
        assertEquals("https://yt3.example/avatar-s88", upload.channelPicture)
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", upload.videoPicture)
        assertEquals("AAAAAAAAAAA", upload.videoId)
        assertNull(upload.commentId)
        assertNull(upload.channelId)
        assertFalse(upload.read)
        assertFalse(upload.isShort)
    }

    @Test
    fun theVideoOpensTitledWithWhatFollowsTheColon() {
        val items = readNotifications(Json.parseToJsonElement(first)).items
        val video = items[0].toVideo()
        assertEquals("AAAAAAAAAAA", video?.id?.value)
        assertEquals("A longword title", video?.title)
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", video?.thumbnails?.single()?.url)
        assertTrue(items[3].toVideo()?.isShort == true)
        assertNull(items[2].toVideo())
    }

    @Test
    fun aReplyOpensItsVideoAtTheComment() {
        val reply = readNotifications(Json.parseToJsonElement(first)).items[1]
        assertEquals("Someone replied to you: thanks!", reply.text)
        assertEquals("BBBBBBBBBBB", reply.videoId)
        assertEquals("UgxReply123.456", reply.commentId)
        assertTrue(reply.read)
    }

    @Test
    fun aPostOpensItsChannelAndAShortIsKnown() {
        val items = readNotifications(Json.parseToJsonElement(first)).items
        assertNull(items[2].videoId)
        assertEquals("UC_testchannel", items[2].channelId)
        assertNull(items[2].videoPicture)
        assertEquals("CCCCCCCCCCC", items[3].videoId)
        assertTrue(items[3].isShort)
        assertNull(items[3].sentText)
    }

    @Test
    fun readsALaterPageWithNoMoreAfterIt() {
        val page = readNotifications(Json.parseToJsonElement(later))
        assertEquals(listOf("DDDDDDDDDDD"), page.items.map { it.videoId })
        assertNull(page.next)
    }

    @Test
    fun anAnswerWithoutNotificationsIsAnEmptyPage() {
        val page = readNotifications(Json.parseToJsonElement("""{"responseContext":{}}"""))
        assertTrue(page.items.isEmpty())
        assertNull(page.next)
    }

    @Test
    fun readsTheUnseenCountInEitherShape() {
        assertEquals(4, readUnseenCount(Json.parseToJsonElement("""{"responseContext":{},"unseenCount":4}""")))
        assertEquals(
            9,
            readUnseenCount(Json.parseToJsonElement("""{"actions":[{"updateNotificationsUnseenCountAction":{"handlerData":"x","unseenCount":9,"timeoutMs":60000}}]}""")),
        )
        assertNull(readUnseenCount(Json.parseToJsonElement("""{"responseContext":{}}""")))
    }
}
