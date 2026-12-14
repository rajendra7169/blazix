package com.blazify.video.core.browse

import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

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
    /** The signed-in person liked it already, as the service says. */
    val liked: Boolean = false,
    /** Its likes with the person's own among them, such as "1.9K": what shows while they like it. */
    val likesWithMine: String? = null,
    /** The key to like it, given only to someone signed in. */
    val likeKey: String? = null,
    /** The key to take the person's like back, given only to someone signed in. */
    val unlikeKey: String? = null,
    /** The signed-in person disliked it already, as the service says. */
    val disliked: Boolean = false,
    /** The key to dislike it, given only to someone signed in. */
    val dislikeKey: String? = null,
    /** The key to take the person's dislike back, given only to someone signed in. */
    val undislikeKey: String? = null,
) {
    /** The likes to show: counting the person's own while [mine] is true, without it otherwise. */
    fun likesShown(mine: Boolean): String? = if (mine) likesWithMine ?: stepCount(likes, 1) else likes
}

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

    /**
     * Likes [comment] as the signed-in person, or takes the like back when [liked] is false, with the
     * keys it came with. True once the service took it; false when it didn't, or the comment has no key.
     */
    suspend fun like(comment: Comment, liked: Boolean): Boolean {
        val key = (if (liked) comment.likeKey else comment.unlikeKey) ?: return false
        val answer = api.call("comment/perform_comment_action") { putJsonArray("actions") { add(key) } }
        val done = answer != null && actionWentThrough(answer)
        if (!done) Diagnostics.warn("comments", if (liked) "a like on a comment didn't go through" else "taking back a like on a comment didn't go through")
        return done
    }

    /**
     * Dislikes [comment] as the signed-in person, or takes the dislike back when [disliked] is false, with the
     * keys it came with. True once the service took it; false when it didn't, or the comment has no key.
     */
    suspend fun dislike(comment: Comment, disliked: Boolean): Boolean {
        val key = (if (disliked) comment.dislikeKey else comment.undislikeKey) ?: return false
        val answer = api.call("comment/perform_comment_action") { putJsonArray("actions") { add(key) } }
        val done = answer != null && actionWentThrough(answer)
        if (!done) Diagnostics.warn("comments", if (disliked) "a dislike on a comment didn't go through" else "taking back a dislike on a comment didn't go through")
        return done
    }
}

/** Whether the service did what a comment action asked: it answered, and no result in the answer says it failed. */
internal fun actionWentThrough(answer: JsonElement): Boolean =
    answer.arr("actionResults").orEmpty().none { it.str("status") == "STATUS_FAILED" }

/** The key a like or unlike button sends, wherever in the button's command the service put it. */
private fun JsonElement?.actionKey(): String? = this?.find("performCommentActionEndpoint").str("action")

/**
 * A like count such as "14" moved by [by], the way the service would show it: "999" and one more is
 * "1K". A rounded count such as "1.9K" stays as it is, as one like doesn't change it; no likes is null.
 */
internal fun stepCount(text: String?, by: Int): String? {
    val words = text?.trim().orEmpty()
    if (words.isEmpty() || words == "0") return if (by > 0) by.toString() else null
    if (!words.all { it.isDigit() || it == ',' }) return words
    val stepped = (words.filter { it.isDigit() }.toLongOrNull() ?: return words) + by
    return when {
        stepped <= 0 -> null
        ',' in words -> stepped.toString().reversed().chunked(3).joinToString(",").reversed()
        stepped >= THOUSAND -> "${stepped / THOUSAND}K"
        else -> stepped.toString()
    }
}

private const val THOUSAND = 1000L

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
    // The keys to like and unlike sit in a fourth, by the comment's toolbar surface key, for someone signed in.
    val toolbars = mutations.mapNotNull { it.obj("payload", "engagementToolbarSurfaceEntityPayload") }.associateBy { it.str("key").orEmpty() }

    val header = entries.firstNotNullOfOrNull { it.obj("commentsHeaderRenderer") }
    val comments = entries.mapNotNull { entry ->
        val thread = entry.obj("commentThreadRenderer")
        val view = thread.obj("commentViewModel", "commentViewModel") ?: entry.obj("commentViewModel")
        val repliesKey = thread.obj("replies", "commentRepliesRenderer")?.arr("contents")?.firstNotNullOfOrNull(::readNextKey)
        when {
            view != null -> readComment(view, table, states, toolbars, repliesKey)?.let { comment ->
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

private fun readComment(
    view: JsonObject,
    table: Map<String, JsonObject>,
    states: Map<String, JsonObject>,
    toolbars: Map<String, JsonObject>,
    repliesKey: String?,
): Comment? {
    val entity = table[view.str("commentKey")] ?: return null
    val properties = entity.obj("properties")
    val author = entity.obj("author")
    val toolbar = entity.obj("toolbar")
    val state = states[view.str("toolbarStateKey")]
    val buttons = toolbars[view.str("toolbarSurfaceKey")]
    val likes = toolbar.str("likeCountNotliked")?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    return Comment(
        id = properties.str("commentId").orEmpty(),
        author = author.str("displayName").orEmpty(),
        authorPicture = author.str("avatarThumbnailUrl"),
        authorChannelId = author.str("channelId"),
        text = attributedWords(properties.obj("content")),
        published = properties.str("publishedTime"),
        likes = likes,
        replies = toolbar.str("replyCount")?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
        repliesKey = repliesKey,
        byCreator = author.bool("isCreator") == true,
        verified = author.bool("isVerified") == true,
        pinned = view.str("pinnedText")?.takeIf { it.isNotBlank() },
        hearted = state?.str("heartState") == "TOOLBAR_HEART_STATE_HEARTED",
        liked = state?.str("likeState") == "TOOLBAR_LIKE_STATE_LIKED",
        likesWithMine = toolbar.str("likeCountLiked")?.trim()?.takeIf { it.isNotEmpty() && it != "0" } ?: stepCount(likes, 1),
        likeKey = buttons.obj("likeCommand").actionKey(),
        unlikeKey = buttons.obj("unlikeCommand").actionKey(),
        disliked = state?.str("likeState") == "TOOLBAR_LIKE_STATE_DISLIKED",
        dislikeKey = buttons.obj("dislikeCommand").actionKey(),
        undislikeKey = buttons.obj("undislikeCommand").actionKey(),
    )
}

/**
 * A comment's words as the table gives them, with each emoji drawn as a picture put back where its place in the words
 * is empty: a channel's own emoji, or a reply of a sticker alone, would otherwise leave the comment blank.
 */
internal fun attributedWords(content: JsonObject?): String {
    val text = content.str("content").orEmpty()
    val pictures = content.arr("attachmentRuns").orEmpty().mapNotNull { run ->
        val start = (run.obj()?.get("startIndex") as? JsonPrimitive)?.content?.toIntOrNull() ?: return@mapNotNull null
        val length = (run.obj()?.get("length") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
        val label = run.str("element", "properties", "accessibilityProperties", "label")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        Triple(start, start + length.coerceAtLeast(0), emojiWords(label))
    }.sortedBy { it.first }
    if (pictures.isEmpty()) return text
    val words = StringBuilder()
    var at = 0
    for ((start, end, label) in pictures) {
        if (start < at) continue
        if (start >= text.length) {
            words.append(text, at, text.length)
            at = text.length
            words.append(label)
            continue
        }
        val until = end.coerceAtMost(text.length)
        words.append(text, at, start)
        val held = text.substring(start, until)
        words.append(if (held.all { it.isWhitespace() || it in HOLDERS }) label else held)
        at = until
    }
    words.append(text, at, text.length)
    return words.toString()
}

/**
 * A comment's words from its runs, as the older shape has them: an emoji anyone can type as its own character, and a
 * channel's own as its shortcut, such as ":hello:", where reading only the words left a reply of emoji alone blank.
 */
internal fun runWords(node: JsonObject?): String? {
    node.str("simpleText")?.let { return it }
    node.str("content")?.let { return it }
    return node.arr("runs")?.mapNotNull { run ->
        run.str("text") ?: run.obj("emoji")?.let { emoji ->
            (if (emoji.bool("isCustomEmoji") == true) null else emoji.str("emojiId"))
                ?: emoji.arr("shortcuts")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
                ?: emoji.str("image", "accessibility", "accessibilityData", "label")?.let(::emojiWords)
        }
    }?.joinToString("")?.takeIf { it.isNotEmpty() }
}

/** A picture's label as words: an emoji's own character as it is, a name such as "face-blue-smiling" as ":face-blue-smiling:". */
private fun emojiWords(label: String): String {
    val name = label.trim()
    return if (name.all { it.isLetterOrDigit() || it == '-' || it == '_' }) ":${name.trim(':')}:" else name
}

/** What the words may hold in a picture's place: nothing to see, or the sign for something put there. */
private val HOLDERS = setOf('\uFFFC', '\u200B', '\uFEFF')

/**
 * The shape comments came in before the table, which some answers still use. Its count holds the
 * person's own like when they gave one, and its like button carries the keys to like and unlike.
 */
private fun readOlderComment(node: JsonObject, repliesKey: String?): Comment {
    val button = node.obj("actionButtons", "commentActionButtonsRenderer", "likeButton", "toggleButtonRenderer")
    val down = node.obj("actionButtons", "commentActionButtonsRenderer", "dislikeButton", "toggleButtonRenderer")
    val liked = node.bool("isLiked") == true || button?.bool("isToggled") == true
    val count = node.obj("voteCount").text()?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    return Comment(
        id = node.str("commentId").orEmpty(),
        author = node.obj("authorText").text().orEmpty(),
        authorPicture = readImages(node.arr("authorThumbnail", "thumbnails")).firstOrNull()?.url,
        authorChannelId = node.str("authorEndpoint", "browseEndpoint", "browseId"),
        text = runWords(node.obj("contentText")).orEmpty(),
        published = node.obj("publishedTimeText").text(),
        likes = if (liked) stepCount(count, -1) else count,
        replies = node.str("replyCount"),
        repliesKey = repliesKey,
        byCreator = node.bool("authorIsChannelOwner") == true,
        verified = false,
        pinned = node.obj("pinnedCommentBadge")?.let { "Pinned" },
        hearted = node.obj("actionButtons", "commentActionButtonsRenderer", "creatorHeart", "creatorHeartRenderer")?.bool("isHearted") == true,
        liked = liked,
        likesWithMine = if (liked) count else stepCount(count, 1),
        likeKey = button.obj("defaultServiceEndpoint").actionKey(),
        unlikeKey = button.obj("toggledServiceEndpoint").actionKey(),
        disliked = down?.bool("isToggled") == true,
        dislikeKey = down.obj("defaultServiceEndpoint").actionKey(),
        undislikeKey = down.obj("toggledServiceEndpoint").actionKey(),
    )
}
