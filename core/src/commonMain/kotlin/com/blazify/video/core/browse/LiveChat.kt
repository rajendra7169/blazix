package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What a chat message is: words, a paid message, a paid sticker, a new member, gifted memberships, or the service's own note. */
enum class ChatKind { Text, SuperChat, Sticker, Membership, Gift, Notice }

/**
 * One piece of a chat message: words, or an emoji. An emoji anyone can type comes as its own
 * character in [text]; the channel's own emoji comes as its shortcut, such as ":hello:", with its
 * picture in [emoji], to show in its place where it can be.
 */
data class ChatPiece(val text: String, val emoji: String? = null)

/** One message in a live chat or a chat replay. */
data class ChatMessage(
    val id: String,
    val kind: ChatKind,
    val author: String,
    val authorPicture: String?,
    val authorChannelId: String?,
    val pieces: List<ChatPiece>,
    /** Written by the channel that is streaming. */
    val isOwner: Boolean = false,
    val isModerator: Boolean = false,
    /** Written by a member of the channel; [memberBadge] is the picture of their badge. */
    val isMember: Boolean = false,
    val isVerified: Boolean = false,
    val memberBadge: String? = null,
    /** What a Super Chat or a sticker cost, as the service words it, such as "$5.00". */
    val amount: String? = null,
    /** The colour of a Super Chat's card, as 0xAARRGGBB, its top part in [headerColour] and its words in [textColour]. */
    val colour: Long? = null,
    val headerColour: Long? = null,
    val textColour: Long? = null,
    /** The line over a membership or a gift, such as "New member", "Member for 6 months" or "Gifted 5 memberships". */
    val header: String? = null,
    /** The picture of a paid sticker. */
    val sticker: String? = null,
    /** When it was written, in milliseconds since 1970. */
    val atMs: Long = 0,
    /** In a chat replay, how far into the video it was written, in milliseconds. */
    val offsetMs: Long? = null,
) {
    /** The message as plain words, with emoji as their characters or shortcuts. */
    val text: String get() = pieces.joinToString("") { it.text }
}

/** A way to read the chat, such as Top chat or Live chat, and the key to start it from. */
data class ChatMode(val title: String, val key: String, val selected: Boolean)

/** One answer from the chat: what came in, what was taken away, and how to ask for more. */
data class ChatPage(
    val messages: List<ChatMessage>,
    /** Messages the channel took down, by id. */
    val removed: List<String> = emptyList(),
    /** People whose every message the channel took down, by channel id. */
    val removedAuthors: List<String> = emptyList(),
    /** The key to what comes next, or null once the chat is over. */
    val next: String?,
    /** How long the service asks to wait before asking again, in milliseconds. */
    val waitMs: Long = DEFAULT_CHAT_WAIT_MS,
    /** In a chat replay, the key to start again from another moment of the video. */
    val seekKey: String? = null,
    /** The ways the chat can be read, on the first answer. */
    val modes: List<ChatMode> = emptyList(),
)

/**
 * Reads the chat of a broadcast, live or as a replay, as anyone watching sees it. The first key
 * comes with the video's page ([VideoPage.chatKey]); every answer has the key to the next one.
 * It only reads: nothing is ever sent to the chat.
 */
class LiveChat(private val api: WebApi) {

    /** The live chat after [key], or null when the service didn't answer. */
    suspend fun page(key: String): ChatPage? =
        api.call("live_chat/get_live_chat") { put("continuation", key) }?.let(::readChatPage)

    /** The chat replay of a past broadcast after [key], from [positionMs] into the video, or null when the service didn't answer. */
    suspend fun replay(key: String, positionMs: Long): ChatPage? =
        api.call("live_chat/get_live_chat_replay") {
            put("continuation", key)
            putJsonObject("currentPlayerState") { put("playerOffsetMs", positionMs.toString()) }
        }?.let(::readChatPage)
}

/** How long to wait between asks when the service doesn't say. */
internal const val DEFAULT_CHAT_WAIT_MS = 5_000L

internal fun readChatPage(answer: JsonElement): ChatPage? {
    val chat = answer.obj("continuationContents", "liveChatContinuation") ?: return null
    val messages = mutableListOf<ChatMessage>()
    val removed = mutableListOf<String>()
    val removedAuthors = mutableListOf<String>()

    fun readAction(action: JsonElement, offsetMs: Long?) {
        action.obj("addChatItemAction", "item")?.let { item -> readChatItem(item, offsetMs)?.let(messages::add) }
        // A message held back for a moment comes later in place of its stand-in.
        action.obj("replaceChatItemAction")?.let { replace ->
            replace.str("targetItemId")?.let(removed::add)
            replace.obj("replacementItem")?.let { item -> readChatItem(item, offsetMs)?.let(messages::add) }
        }
        action.str("removeChatItemAction", "targetItemId")?.let(removed::add)
        action.str("markChatItemAsDeletedAction", "targetItemId")?.let(removed::add)
        action.str("removeChatItemByAuthorAction", "externalChannelId")?.let(removedAuthors::add)
        action.str("markChatItemsByAuthorAsDeletedAction", "externalChannelId")?.let(removedAuthors::add)
    }

    chat.arr("actions").orEmpty().forEach { action ->
        val replayed = action.obj("replayChatItemAction")
        if (replayed != null) {
            val offset = replayed.str("videoOffsetTimeMsec")?.toLongOrNull()
            replayed.arr("actions").orEmpty().forEach { readAction(it, offset) }
        } else {
            readAction(action, null)
        }
    }

    val continuations = chat.arr("continuations").orEmpty()
    val following = continuations.firstNotNullOfOrNull { entry ->
        NEXT_KINDS.firstNotNullOfOrNull { kind -> entry.obj(kind) }
    }
    val seek = continuations.firstNotNullOfOrNull { it.obj("playerSeekContinuationData") }
    val modes = chat.obj("header", "liveChatHeaderRenderer", "viewSelector", "sortFilterSubMenuRenderer")
        ?.arr("subMenuItems").orEmpty().mapNotNull { item ->
            val key = item.str("continuation", "reloadContinuationData", "continuation") ?: return@mapNotNull null
            ChatMode(item.str("title").orEmpty(), key, item.bool("selected") == true)
        }
    return ChatPage(
        messages = messages.distinctBy { it.id },
        removed = removed,
        removedAuthors = removedAuthors,
        next = following?.str("continuation"),
        waitMs = (following?.get("timeoutMs") as? JsonPrimitive)?.content?.toLongOrNull()
            ?: (following?.get("timeUntilLastMessageMsec") as? JsonPrimitive)?.content?.toLongOrNull()
            ?: DEFAULT_CHAT_WAIT_MS,
        seekKey = seek?.str("continuation"),
        modes = modes,
    )
}

/** The kinds of key that lead to the chat's next answer, live or replayed. */
private val NEXT_KINDS = listOf(
    "invalidationContinuationData", "timedContinuationData", "reloadContinuationData", "liveChatReplayContinuationData",
)

private fun readChatItem(item: JsonObject, offsetMs: Long?): ChatMessage? {
    item.obj("liveChatTextMessageRenderer")?.let { return readMessage(it, ChatKind.Text, offsetMs) }
    item.obj("liveChatPaidMessageRenderer")?.let { node ->
        return readMessage(node, ChatKind.SuperChat, offsetMs)?.copy(
            amount = node.obj("purchaseAmountText").text(),
            colour = colourAt(node, "bodyBackgroundColor"),
            headerColour = colourAt(node, "headerBackgroundColor"),
            textColour = colourAt(node, "bodyTextColor") ?: colourAt(node, "headerTextColor"),
        )
    }
    item.obj("liveChatPaidStickerRenderer")?.let { node ->
        return readMessage(node, ChatKind.Sticker, offsetMs)?.copy(
            amount = node.obj("purchaseAmountText").text(),
            colour = colourAt(node, "backgroundColor") ?: colourAt(node, "moneyChipBackgroundColor"),
            headerColour = colourAt(node, "moneyChipBackgroundColor"),
            textColour = colourAt(node, "moneyChipTextColor"),
            sticker = readImages(node.arr("sticker", "thumbnails")).firstOrNull()?.url?.let(::absoluteLink),
        )
    }
    item.obj("liveChatMembershipItemRenderer")?.let { node ->
        // A milestone says how long they have been a member and may carry words; a new member is welcomed.
        val header = node.obj("headerPrimaryText").text() ?: node.obj("headerSubtext").text() ?: "New member"
        return readMessage(node, ChatKind.Membership, offsetMs)?.copy(header = header)
    }
    item.obj("liveChatSponsorshipsGiftPurchaseAnnouncementRenderer")?.let { node ->
        val head = node.obj("header", "liveChatSponsorshipsHeaderRenderer") ?: return null
        val id = node.str("id") ?: return null
        return ChatMessage(
            id = id,
            kind = ChatKind.Gift,
            author = head.obj("authorName").text().orEmpty(),
            authorPicture = readImages(head.arr("authorPhoto", "thumbnails")).firstOrNull()?.url,
            authorChannelId = node.str("authorExternalChannelId"),
            pieces = emptyList(),
            header = head.obj("primaryText").text(),
            atMs = timeAt(node),
            offsetMs = offsetMs,
        ).withBadges(head)
    }
    item.obj("liveChatSponsorshipsGiftRedemptionAnnouncementRenderer")?.let { node ->
        return readMessage(node, ChatKind.Membership, offsetMs)?.copy(header = "Gift membership")
    }
    item.obj("liveChatViewerEngagementMessageRenderer")?.let { node ->
        val id = node.str("id") ?: return null
        return ChatMessage(id, ChatKind.Notice, "", null, null, readPieces(node.obj("message")), atMs = timeAt(node), offsetMs = offsetMs)
    }
    item.obj("liveChatModeChangeMessageRenderer")?.let { node ->
        val id = node.str("id") ?: return null
        val words = listOfNotNull(node.obj("text").text(), node.obj("subtext").text()).joinToString(" · ")
        return ChatMessage(id, ChatKind.Notice, "", null, null, listOf(ChatPiece(words)), atMs = timeAt(node), offsetMs = offsetMs)
    }
    return null
}

private fun readMessage(node: JsonObject, kind: ChatKind, offsetMs: Long?): ChatMessage? {
    val id = node.str("id") ?: return null
    return ChatMessage(
        id = id,
        kind = kind,
        author = node.obj("authorName").text().orEmpty(),
        authorPicture = readImages(node.arr("authorPhoto", "thumbnails")).firstOrNull()?.url,
        authorChannelId = node.str("authorExternalChannelId"),
        pieces = readPieces(node.obj("message")),
        atMs = timeAt(node),
        offsetMs = offsetMs,
    ).withBadges(node)
}

/** The owner, moderator, verified and member marks beside the author's name. */
private fun ChatMessage.withBadges(node: JsonObject): ChatMessage {
    val badges = node.arr("authorBadges").orEmpty().mapNotNull { it.obj("liveChatAuthorBadgeRenderer") }
    val icons = badges.mapNotNull { it.str("icon", "iconType") }
    val member = badges.firstOrNull { it.obj("customThumbnail") != null }
    return copy(
        isOwner = "OWNER" in icons,
        isModerator = "MODERATOR" in icons,
        isVerified = "VERIFIED" in icons,
        isMember = member != null,
        memberBadge = member?.let { badge ->
            val pictures = readImages(badge.arr("customThumbnail", "thumbnails"))
            (pictures.lastOrNull { (it.width ?: 0) >= BADGE_SIZE } ?: pictures.firstOrNull())?.url
        },
    )
}

private fun readPieces(message: JsonObject?): List<ChatPiece> {
    message?.str("simpleText")?.let { return listOf(ChatPiece(it)) }
    return message.arr("runs").orEmpty().mapNotNull { run ->
        run.str("text")?.let { return@mapNotNull ChatPiece(it) }
        val emoji = run.obj("emoji") ?: return@mapNotNull null
        val shortcut = emoji.arr("shortcuts")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
        if (emoji.bool("isCustomEmoji") == true) {
            val picture = readImages(emoji.arr("image", "thumbnails")).lastOrNull { (it.width ?: 0) >= EMOJI_SIZE }
                ?: readImages(emoji.arr("image", "thumbnails")).firstOrNull()
            ChatPiece(shortcut ?: emoji.str("image", "accessibility", "accessibilityData", "label")?.let { ":$it:" } ?: "", picture?.url)
        } else {
            ChatPiece(emoji.str("emojiId") ?: shortcut ?: "")
        }
    }.filter { it.text.isNotEmpty() || it.emoji != null }
}

private fun timeAt(node: JsonObject): Long = node.str("timestampUsec")?.toLongOrNull()?.div(1000) ?: 0

/** A colour the service gives as a whole number, 0xAARRGGBB. */
private fun colourAt(node: JsonObject, key: String): Long? = (node[key] as? JsonPrimitive)?.content?.toLongOrNull()

private fun absoluteLink(url: String) = if (url.startsWith("//")) "https:$url" else url

/** The smallest pictures read for a member's badge and the channel's own emoji, in pixels. */
private const val BADGE_SIZE = 32
private const val EMOJI_SIZE = 48
