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

    // A page as someone signed in gets it, trimmed to what likes need: the comment's toolbar state says
    // they liked it, its toolbar surface carries the keys to like and unlike (one plain, one wrapped in
    // a list of commands, as the service sends either), and a reply in the older shape has a like button.
    private val signedInPage = """
    {"onResponseReceivedEndpoints":[
      {"reloadContinuationItemsCommand":{"continuationItems":[
        {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{
          "commentKey":"key-1","toolbarStateKey":"state-1","toolbarSurfaceKey":"surface-1"}}}},
        {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{
          "commentKey":"key-2","toolbarStateKey":"state-2","toolbarSurfaceKey":"surface-2"}}}},
        {"commentRenderer":{"commentId":"old-1","authorText":{"simpleText":"@older"},
          "contentText":{"simpleText":"Older shape"},"voteCount":{"simpleText":"999"},"isLiked":false,
          "actionButtons":{"commentActionButtonsRenderer":{"likeButton":{"toggleButtonRenderer":{"isToggled":false,
            "defaultServiceEndpoint":{"performCommentActionEndpoint":{"action":"old-like-key"}},
            "toggledServiceEndpoint":{"performCommentActionEndpoint":{"action":"old-unlike-key"}}}}}}}}]}}],
     "frameworkUpdates":{"entityBatchUpdate":{"mutations":[
       {"payload":{"commentEntityPayload":{"key":"key-1","properties":{"commentId":"c-1","content":{"content":"Liked already"}},
         "author":{"displayName":"@tester"},"toolbar":{"likeCountNotliked":"41","likeCountLiked":"42"}}}},
       {"payload":{"commentEntityPayload":{"key":"key-2","properties":{"commentId":"c-2","content":{"content":"Not liked yet"}},
         "author":{"displayName":"@other"},"toolbar":{"likeCountNotliked":" ","likeCountLiked":"1"}}}},
       {"payload":{"engagementToolbarStateEntityPayload":{"key":"state-1","likeState":"TOOLBAR_LIKE_STATE_LIKED"}}},
       {"payload":{"engagementToolbarStateEntityPayload":{"key":"state-2","likeState":"TOOLBAR_LIKE_STATE_INDIFFERENT"}}},
       {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"surface-1",
         "likeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"like-key-1"}}},
         "unlikeCommand":{"innertubeCommand":{"commandExecutorCommand":{"commands":[
           {"updateEngagementToolbarStateCommand":{}},{"performCommentActionEndpoint":{"action":"unlike-key-1"}}]}}}}}},
       {"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"surface-2",
         "likeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"like-key-2"}}},
         "dislikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"dislike-key-2"}}},
         "undislikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"undislike-key-2"}}},
         "unlikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"unlike-key-2"}}}}}}]}}}
    """

    @Test
    fun readsWhetherThePersonLikedEachCommentAndTheKeysToChangeIt() {
        val (liked, notYet, older) = readCommentsPage(Json.parseToJsonElement(signedInPage)).comments

        assertTrue(liked.liked)
        assertEquals("like-key-1", liked.likeKey)
        assertEquals("unlike-key-1", liked.unlikeKey, "found inside a list of commands too")
        assertEquals("dislike-key-2", notYet.dislikeKey, "keys to dislike come with the keys to like")
        assertEquals("undislike-key-2", notYet.undislikeKey)
        assertEquals("42", liked.likesShown(mine = true))
        assertEquals("41", liked.likesShown(mine = false))

        assertFalse(notYet.liked)
        assertEquals("like-key-2", notYet.likeKey)
        assertNull(notYet.likesShown(mine = false), "nobody liked it")
        assertEquals("1", notYet.likesShown(mine = true))

        assertFalse(older.liked)
        assertEquals("old-like-key", older.likeKey)
        assertEquals("old-unlike-key", older.unlikeKey)
        assertEquals("999", older.likesShown(mine = false))
        assertEquals("1K", older.likesShown(mine = true), "one more than 999 reads as the service writes it")
    }

    @Test
    fun aCommentReadSignedOutCarriesNoKeys() {
        val comment = readCommentsPage(Json.parseToJsonElement(firstPage)).comments.first()
        assertNull(comment.likeKey)
        assertNull(comment.unlikeKey)
        assertFalse(comment.liked)
        assertEquals("1.9K", comment.likesShown(mine = true), "a rounded count stays as it is")
    }

    @Test
    fun movesALikeCountTheWayTheServiceShowsIt() {
        assertEquals("15", stepCount("14", 1))
        assertEquals("13", stepCount("14", -1))
        assertEquals("1", stepCount(null, 1))
        assertNull(stepCount("1", -1))
        assertNull(stepCount(null, -1))
        assertEquals("1,235", stepCount("1,234", 1))
        assertEquals("2.3M", stepCount("2.3M", 1))
    }

    @Test
    fun aCommentActionFailsOnlyWhenTheServiceSaysSo() {
        assertTrue(actionWentThrough(Json.parseToJsonElement("""{"actionResults":[{"status":"STATUS_SUCCEEDED"}]}""")))
        assertTrue(actionWentThrough(Json.parseToJsonElement("{}")))
        assertFalse(actionWentThrough(Json.parseToJsonElement("""{"actionResults":[{"status":"STATUS_FAILED"}]}""")))
    }

    @Test
    fun sendsTheLikeOrUnlikeKeyToTheCommentActionEndpoint() = runTest {
        withContext(Dispatchers.Default) {
            val asked = mutableListOf<Pair<String, String>>()
            val http = Http(MockEngine { request ->
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                if (request.url.encodedPath.endsWith("/visitor_id")) {
                    return@MockEngine respond("""{"responseContext":{"visitorData":"visitor-1"}}""", HttpStatusCode.OK, json)
                }
                asked += request.url.encodedPath to (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val failed = asked.size == 2
                respond(if (failed) """{"actionResults":[{"status":"STATUS_FAILED"}]}""" else """{"actionResults":[{"status":"STATUS_SUCCEEDED"}]}""", HttpStatusCode.OK, json)
            })
            val comments = Comments(WebApi(http, Visitor(http)))
            val comment = readCommentsPage(Json.parseToJsonElement(signedInPage)).comments[1]

            assertTrue(comments.like(comment, liked = true))
            assertTrue(asked[0].first.endsWith("/youtubei/v1/comment/perform_comment_action"))
            assertTrue("\"actions\":[\"like-key-2\"]" in asked[0].second)

            assertFalse(comments.like(comment, liked = false), "the service said it failed")
            assertTrue("\"actions\":[\"unlike-key-2\"]" in asked[1].second)

            assertFalse(comments.like(comment.copy(likeKey = null), liked = true), "no key, nothing sent")
            assertEquals(2, asked.size)
        }
    }

    @Test
    fun anAnswerWithoutCommentsIsEmpty() {
        val page = readCommentsPage(Json.parseToJsonElement("{}"))
        assertEquals(emptyList(), page.comments)
        assertNull(page.next)
    }

    @Test
    fun aReplyOfEmojiAloneKeepsItsEmoji() {
        // The older shape: an emoji anyone can type, and a channel's own, each a run with no words.
        val runs = Json.parseToJsonElement(
            """{"runs":[{"emoji":{"emojiId":"\uD83D\uDE02","shortcuts":[":joy:"]}},
               {"emoji":{"emojiId":"UCx/abc","shortcuts":[":hello:"],"isCustomEmoji":true}}]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals("\uD83D\uDE02:hello:", runWords(runs))
        // The table's shape: the words already hold an emoji anyone can type; a picture over nothing gets its name.
        val typed = Json.parseToJsonElement(
            """{"content":"\uD83D\uDC4D","attachmentRuns":[{"startIndex":0,"length":2,
               "element":{"properties":{"accessibilityProperties":{"label":"\uD83D\uDC4D"}}}}]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals("\uD83D\uDC4D", attributedWords(typed))
        val sticker = Json.parseToJsonElement(
            """{"content":"","attachmentRuns":[{"startIndex":0,"length":1,
               "element":{"properties":{"accessibilityProperties":{"label":"face-blue-smiling"}}}}]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(":face-blue-smiling:", attributedWords(sticker))
        val held = Json.parseToJsonElement(
            """{"content":"hi \uFFFC!","attachmentRuns":[{"startIndex":3,"length":1,
               "element":{"properties":{"accessibilityProperties":{"label":"wave"}}}}]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals("hi :wave:!", attributedWords(held))
        assertEquals("plain", attributedWords(Json.parseToJsonElement("""{"content":"plain"}""") as kotlinx.serialization.json.JsonObject))
    }
}
