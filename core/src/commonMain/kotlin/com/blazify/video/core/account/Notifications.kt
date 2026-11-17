package com.blazify.video.core.account

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.video.Image
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * One of the signed-in account's notifications on the service, as its bell lists them: what it says,
 * when it was sent, its pictures, and where a tap leads: a video, a reply among a video's comments, or
 * a channel.
 */
data class ServiceNotification(
    val id: String,
    /** What it says, such as "<channel> uploaded: <title>". */
    val text: String,
    /** When it was sent, as the service words it, such as "2 hours ago". */
    val sentText: String?,
    /** The picture of the channel or person it is from. */
    val channelPicture: String?,
    /** The picture of the video it is about, when it is about one. */
    val videoPicture: String?,
    /** Whether the service says it was opened already. */
    val read: Boolean,
    /** The video a tap opens, when it leads to one. */
    val videoId: String?,
    /** The comment it is about, when it is a reply or a comment on the video, to show among the video's comments. */
    val commentId: String?,
    /** The channel a tap opens, when it leads to no video, such as a post. */
    val channelId: String?,
    /** Whether the video is a short one. */
    val isShort: Boolean,
) {
    /**
     * The video a tap opens, to show in the player while its page loads, titled with what the message says
     * after its colon, such as the title after "<channel> uploaded:"; null when it leads to no video.
     */
    fun toVideo(): Item.Video? = videoId?.let { VideoId.of(it) }?.let { id ->
        Item.Video(
            id, text.substringAfter(": ", text).trim(), null, null, null, null, null, listOfNotNull(videoPicture?.let { Image(it, null, null) }),
            isLive = false, isShort = isShort, badges = emptyList(),
        )
    }
}

/** A page of the account's notifications, newest first, and the key to the next page when there is one. */
data class NotificationPage(val items: List<ServiceNotification>, val next: String?)

/**
 * The signed-in account's own notifications on the service, read only when the person opens them, and the
 * light count of those unseen, for the bell. Use only while someone is signed in.
 */
class AccountNotifications internal constructor(private val api: WebApi) {

    /** The newest notifications, or null when no one is signed in or the service didn't answer. */
    suspend fun first(): NotificationPage? = page { put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX") }

    /** The page after the one that gave [next]. */
    suspend fun more(next: String): NotificationPage? = page { put("ctoken", next) }

    /** How many notifications the service counts as unseen, or null when it didn't say. */
    suspend fun unseenCount(): Int? {
        if (!api.signedIn) return null
        val answer = api.call("notification/get_unseen_count") {} ?: return null.also { Diagnostics.warn("account", "the unseen notification count didn't come") }
        return readUnseenCount(answer)
    }

    private suspend fun page(fields: JsonObjectBuilder.() -> Unit): NotificationPage? {
        if (!api.signedIn) return null
        val answer = api.call("notification/get_notification_menu", fields = fields)
            ?: return null.also { Diagnostics.warn("account", "the account's notifications didn't load") }
        return readNotifications(answer)
    }
}

/** The notifications in an answer of the service's bell, first page or a later one, and the key to the next. */
internal fun readNotifications(answer: JsonElement): NotificationPage {
    val actions = answer.arr("actions").orEmpty()
    val list = actions.firstNotNullOfOrNull { action ->
        action.obj("openPopupAction", "popup", "multiPageMenuRenderer")?.arr("sections")
            ?.firstNotNullOfOrNull { it.arr("multiPageMenuNotificationSectionRenderer", "items") }
            ?: action.arr("appendContinuationItemsAction", "continuationItems")
    }.orEmpty()
    val items = list.mapNotNull { entry -> entry.obj("notificationRenderer")?.let(::readNotification) }
    val next = list.firstNotNullOfOrNull { entry ->
        entry.obj("continuationItemRenderer")?.let { (it.find("ctoken") ?: it.find("token")) as? JsonPrimitive }?.takeIf { it.isString }?.content
    }
    return NotificationPage(items, next)
}

private fun readNotification(node: JsonElement): ServiceNotification? {
    // Soft hyphens the service puts into long words would show as stray marks.
    val text = node.obj("shortMessage").text()?.replace("­", "")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val sent = node.obj("sentTimeText").text()
    val go = node.obj("navigationEndpoint")
    val url = (go.find("url") as? JsonPrimitive)?.takeIf { it.isString }?.content
    val videoId = (go?.obj("watchEndpoint")?.str("videoId") ?: go?.obj("reelWatchEndpoint")?.str("videoId") ?: (go.find("videoId") as? JsonPrimitive)?.takeIf { it.isString }?.content)
        ?: url?.let { VIDEO_IN_URL.find(it)?.groupValues?.get(1) }
    val channelId = (go.find("browseId") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.startsWith("UC") }
    return ServiceNotification(
        id = node.str("notificationId") ?: "${videoId ?: channelId ?: ""}|$text|${sent ?: ""}",
        text = text,
        sentText = sent,
        channelPicture = picture(node, "thumbnail"),
        videoPicture = picture(node, "videoThumbnail"),
        read = node.bool("read") ?: false,
        videoId = videoId,
        commentId = url?.let { COMMENT_IN_URL.find(it)?.groupValues?.get(1) },
        channelId = if (videoId == null) channelId else null,
        isShort = go?.obj("reelWatchEndpoint") != null || url?.startsWith("/shorts/") == true,
    )
}

/** The largest of a node's pictures under [key], as an address that loads. */
private fun picture(node: JsonElement, key: String): String? =
    node.arr(key, "thumbnails")?.lastOrNull()?.str("url")?.let { if (it.startsWith("//")) "https:$it" else it }

/** How many notifications an answer of the service counts as unseen, in either shape it uses. */
internal fun readUnseenCount(answer: JsonElement): Int? = (answer.find("unseenCount") as? JsonPrimitive)?.intOrNull

private val VIDEO_IN_URL = Regex("""(?:[?&]v=|/shorts/)([A-Za-z0-9_-]{11})""")
private val COMMENT_IN_URL = Regex("""[?&]lc=([^&#]+)""")
