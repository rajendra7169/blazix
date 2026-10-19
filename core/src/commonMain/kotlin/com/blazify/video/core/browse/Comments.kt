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
)

/** A way to order comments, such as Top or Newest, and the key to the first page in that order. */
data class CommentOrder(val title: String, val key: String)

data class CommentsPage(
    /** Such as "5,205 Comments", on the first page only. */
    val countText: String?,
    val comments: List<Comment>,
    val orders: List<CommentOrder>,
    val next: String?,
)

/**
 * Reads comments and their replies, page by page. The first key comes with
 * the video's page ([VideoPage.commentsKey]); every later page, a reply page
 * or another order comes with a key of its own.
 */
class Comments(private val api: WebApi) {
    suspend fun page(key: String): CommentsPage? =
        api.call("next") { put("continuation", key) }?.let(::readCommentsPage)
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

    val header = entries.firstNotNullOfOrNull { it.obj("commentsHeaderRenderer") }
    val comments = entries.mapNotNull { entry ->
        val thread = entry.obj("commentThreadRenderer")
        val view = thread.obj("commentViewModel", "commentViewModel") ?: entry.obj("commentViewModel")
        val repliesKey = thread.obj("replies", "commentRepliesRenderer")?.arr("contents")?.firstNotNullOfOrNull(::readNextKey)
        when {
            view != null -> readComment(view, table, states, repliesKey)
            thread.obj("comment", "commentRenderer") != null -> readOlderComment(thread.obj("comment", "commentRenderer")!!, repliesKey)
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
