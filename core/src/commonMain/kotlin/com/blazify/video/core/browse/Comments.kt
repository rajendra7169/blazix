package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

data class Comment(
    val id: String,
    val author: String,
    val authorPicture: String?,
    val authorChannelId: String?,
    val text: String,
    /** Such as "2 years ago". */
    val published: String?,
    /** Such as "1.9K", or null when nobody liked it. */
    val likes: String?,
    /** How many replies, such as "14", or null for none. */
    val replies: String?,
    /** The key to its replies' first page. */
    val repliesKey: String?,
    /** Written by the video's own channel. */
    val byCreator: Boolean,
    val verified: Boolean,
    /** How the service marks it when the channel pinned it to the top, such as "Pinned by @name". */
    val pinned: String? = null,
    /** The video's own channel gave it a heart. */
    val hearted: Boolean = false,
    /** The key to reply to it, given only to someone signed in. */
    val replyKey: String? = null,
)

/** A way to order comments, such as Top or Newest, and the key to the first page in that order. */
data class CommentOrder(val title: String, val key: String)

data class CommentsPage(
    /** Such as "5,205 Comments", on the first page only. */
    val countText: String?,
    val comments: List<Comment>,
    val orders: List<CommentOrder>,
    val next: String?,
    /** The key to write a comment, given on the first page and only to someone signed in. */
    val writeKey: String? = null,
)

/**
 * Reads comments and their replies, page by page. The first key comes with
 * the video's page ([VideoPage.commentsKey]); every later page, a reply page
 * or another order comes with a key of its own.
 */
class Comments(private val api: WebApi) {
    suspend fun page(key: String): CommentsPage? =
        api.call("next") { put("continuation", key) }?.let(::readCommentsPage)

    /** Posts [text] as a comment with a page's [CommentsPage.writeKey], as the signed-in person; true once it is up. */
    suspend fun write(writeKey: String, text: String): Boolean =
        api.call("comment/create_comment") {
            put("createCommentParams", writeKey)
            put("commentText", text)
        }?.find("createCommentAction") != null

    /** Posts [text] as a reply with a comment's [Comment.replyKey]; true once it is up. */
    suspend fun reply(replyKey: String, text: String): Boolean =
        api.call("comment/create_comment_reply") {
            put("createReplyParams", replyKey)
            put("commentText", text)
        }?.find("createCommentReplyAction") != null
}

internal fun readCommentsPage(answer: JsonElement): CommentsPage {
    val entries = answer.arr("onResponseReceivedEndpoints").orEmpty().flatMap { action ->
        action.arr("reloadContinuationItemsCommand", "continuationItems")
            ?: action.arr("appendContinuationItemsAction", "continuationItems")
            ?: emptyList()
    }
    // The words of each comment live in a table beside the list, by key.
    val mutations = answer.arr("frameworkUpdates", "entityBatchUpdate", "mutations").orEmpty()
    val table = mutations.mapNotNull { it.obj("payload", "commentEntityPayload") }.associateBy { it.str("key").orEmpty() }
    // Whether the channel hearted each comment sits in a second table, by the comment's toolbar key.
    val states = mutations.mapNotNull { it.obj("payload", "engagementToolbarStateEntityPayload") }.associateBy { it.str("key").orEmpty() }
    // Where to reply sits in a third, by the comment's surface key, for someone signed in.
    val surfaces = mutations.mapNotNull { it.obj("payload", "commentSurfaceEntityPayload") }.associateBy { it.str("key").orEmpty() }

    val header = entries.firstNotNullOfOrNull { it.obj("commentsHeaderRenderer") }
    val comments = entries.mapNotNull { entry ->
        val thread = entry.obj("commentThreadRenderer")
        val view = thread.obj("commentViewModel", "commentViewModel") ?: entry.obj("commentViewModel")
        val repliesKey = thread.obj("replies", "commentRepliesRenderer")?.arr("contents")?.firstNotNullOfOrNull(::readNextKey)
        when {
            view != null -> readComment(view, table, states, repliesKey)?.let { comment ->
                val key = (surfaces[view.str("commentSurfaceKey")] ?: view).find("createReplyParams")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                comment.copy(replyKey = key)
            }
            thread.obj("comment", "commentRenderer") != null -> readOlderComment(thread.obj("comment", "commentRenderer")!!, repliesKey).let { comment ->
                comment.copy(replyKey = thread.find("createReplyParams")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content })
            }
            entry.obj("commentRenderer") != null -> readOlderComment(entry.obj("commentRenderer")!!, null)
            else -> null
        }
    }
    val orders = header.obj("sortMenu", "sortFilterSubMenuRenderer")?.arr("subMenuItems").orEmpty().mapNotNull { item ->
        val key = item.str("serviceEndpoint", "continuationCommand", "token") ?: return@mapNotNull null
        CommentOrder(item.str("title").orEmpty(), key)
    }
    return CommentsPage(
        countText = header.obj("countText").text(),
        comments = comments,
        orders = orders,
        next = entries.lastOrNull()?.let(::readNextKey) ?: entries.lastOrNull()?.find("buttonRenderer")?.let(::readNextKey),
        writeKey = header?.find("createCommentEndpoint")?.str("createCommentParams"),
    )
}

private fun readComment(view: JsonObject, table: Map<String, JsonObject>, states: Map<String, JsonObject>, repliesKey: String?): Comment? {
    val entity = table[view.str("commentKey")] ?: return null
    val properties = entity.obj("properties")
    val author = entity.obj("author")
    val toolbar = entity.obj("toolbar")
    return Comment(
        id = properties.str("commentId").orEmpty(),
        author = author.str("displayName").orEmpty(),
        authorPicture = author.str("avatarThumbnailUrl"),
        authorChannelId = author.str("channelId"),
        text = properties.str("content", "content").orEmpty(),
        published = properties.str("publishedTime"),
        likes = toolbar.str("likeCountNotliked")?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
        replies = toolbar.str("replyCount")?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
        repliesKey = repliesKey,
        byCreator = author.bool("isCreator") == true,
        verified = author.bool("isVerified") == true,
        pinned = view.str("pinnedText")?.takeIf { it.isNotBlank() },
        hearted = states[view.str("toolbarStateKey")]?.str("heartState") == "TOOLBAR_HEART_STATE_HEARTED",
    )
}

/** The shape comments came in before the table, which some answers still use. */
private fun readOlderComment(node: JsonObject, repliesKey: String?): Comment = Comment(
    id = node.str("commentId").orEmpty(),
    author = node.obj("authorText").text().orEmpty(),
    authorPicture = readImages(node.arr("authorThumbnail", "thumbnails")).firstOrNull()?.url,
    authorChannelId = node.str("authorEndpoint", "browseEndpoint", "browseId"),
    text = node.obj("contentText").text().orEmpty(),
    published = node.obj("publishedTimeText").text(),
    likes = node.obj("voteCount").text(),
    replies = node.str("replyCount"),
    repliesKey = repliesKey,
    byCreator = node.bool("authorIsChannelOwner") == true,
    verified = false,
    pinned = node.obj("pinnedCommentBadge")?.let { "Pinned" },
    hearted = node.obj("actionButtons", "commentActionButtonsRenderer", "creatorHeart", "creatorHeartRenderer")?.bool("isHearted") == true,
)
