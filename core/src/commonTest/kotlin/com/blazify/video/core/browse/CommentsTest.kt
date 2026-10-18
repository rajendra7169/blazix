package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentsTest {

    // Shaped like the service's answer, with made-up names: a header with the
    // count and two orders, a thread whose words live in the table beside it,
    // a thread in the older shape, and the key to more.
    private val firstPage = """
    {"onResponseReceivedEndpoints":[
      {"reloadContinuationItemsCommand":{"continuationItems":[{"commentsHeaderRenderer":{
        "countText":{"runs":[{"text":"1,234"},{"text":" Comments"}]},
        "sortMenu":{"sortFilterSubMenuRenderer":{"subMenuItems":[
          {"title":"Top","serviceEndpoint":{"continuationCommand":{"token":"top-key"}}},
          {"title":"Newest","serviceEndpoint":{"continuationCommand":{"token":"new-key"}}}]}}}}]}},
      {"reloadContinuationItemsCommand":{"continuationItems":[
        {"commentThreadRenderer":{
          "commentViewModel":{"commentViewModel":{"commentKey":"key-1"}},
          "replies":{"commentRepliesRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"replies-key"}}}}]}}}},
        {"commentThreadRenderer":{"comment":{"commentRenderer":{"commentId":"old-1",
          "authorText":{"simpleText":"@older"},"contentText":{"runs":[{"text":"Older "},{"text":"shape"}]},
          "publishedTimeText":{"runs":[{"text":"1 day ago"}]},"voteCount":{"simpleText":"3"},"authorIsChannelOwner":true}}}},
        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"more-key"}}}}]}}],
     "frameworkUpdates":{"entityBatchUpdate":{"mutations":[
       {"entityKey":"key-1","payload":{"commentEntityPayload":{"key":"key-1",
         "properties":{"commentId":"c-1","content":{"content":"A test comment"},"publishedTime":"2 years ago"},
         "author":{"channelId":"UC_test_author","displayName":"@tester","avatarThumbnailUrl":"https://img.example/a","isVerified":true,"isCreator":false},
         "toolbar":{"likeCountNotliked":"1.9K","replyCount":"14"}}}}]}}}
    """

    @Test
    fun readsTheCountTheOrdersTheCommentsAndTheKeyToMore() {
        val page = readCommentsPage(Json.parseToJsonElement(firstPage))
        assertEquals("1,234 Comments", page.countText)
        assertEquals(listOf("Top", "Newest"), page.orders.map { it.title })
        assertEquals("more-key", page.next)
        assertEquals(2, page.comments.size)

        val first = page.comments[0]
        assertEquals("A test comment", first.text)
        assertEquals("@tester", first.author)
        assertEquals("1.9K", first.likes)
        assertEquals("14", first.replies)
        assertEquals("replies-key", first.repliesKey)
        assertTrue(first.verified)

        val older = page.comments[1]
        assertEquals("Older shape", older.text)
        assertTrue(older.byCreator)
        assertNull(older.repliesKey)
    }

    @Test
    fun anAnswerWithoutCommentsIsEmpty() {
        val page = readCommentsPage(Json.parseToJsonElement("{}"))
        assertEquals(emptyList(), page.comments)
        assertNull(page.next)
    }
}
