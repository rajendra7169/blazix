package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Recent
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.video.Image
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/** What the page under the player shows: the details, the channel, and what to watch next. */
data class VideoPage(
    val id: VideoId,
    val title: String,
    /** Such as "10,935,661 views". */
    val viewsText: String?,
    /** The full date line, such as "Premiered Apr 4, 2019". */
    val dateText: String?,
    /** Such as "7 years ago". */
    val relativeDateText: String?,
    /** The exact count when the service gives it. */
    val likes: Long?,
    /** The short form, such as "381K". */
    val likesText: String?,
    val description: String,
    val channel: ChannelSummary?,
    val related: Page,
    /** The key to the first page of comments, or null when they are off. */
    val commentsKey: String? = null,
    /** How many comments there are, as the service words it, such as "436" or "1.2K". */
    val commentsText: String? = null,
    /** For someone signed in: LIKE, DISLIKE or INDIFFERENT. */
    val likeStatus: String? = null,
    /** For someone signed in: whether they subscribe to the channel. */
    val subscribed: Boolean = false,
    /** The video's chapters, in order, when it has them. */
    val chapters: List<Chapter> = emptyList(),
    /**
     * How much each stretch of the video is played again, from 0 to 1, in equal
     * stretches from start to end. Empty when the service has no measure yet.
     */
    val replays: List<Float> = emptyList(),
    /** The moments the service marks as most replayed, in milliseconds, in order. */
    val mostReplayedMs: List<Long> = emptyList(),
    /** The key to the video's live chat, or to its chat replay when [chatReplay], or null when it has none. */
    val chatKey: String? = null,
    /** True when [chatKey] is a past broadcast's chat, replayed as the video plays. */
    val chatReplay: Boolean = false,
    /** True for a premiere or a live broadcast still to come, which people are waiting for. */
    val waiting: Boolean = false,
)

/** A named part of a video, from where it starts. */
data class Chapter(val title: String, val startMs: Long, val picture: String?)

data class ChannelSummary(
    val id: String,
    val name: String,
    val subscribersText: String?,
    val thumbnails: List<Image>,
    /** The channel's handle, such as "@name", where the page gives it. */
    val handle: String? = null,
)

/**
 * Reads the page under the player for a video, and more of its related videos. [heard] is told each page's
 * title as the service shows it, which may be translated, to compare with the player's.
 */
class VideoPages(private val api: WebApi, now: () -> Long = { 0 }, private val heard: suspend (id: String, title: String) -> Unit = { _, _ -> }) {

    // A page looked up ahead, or opened again soon after, shows at once.
    private val recent = Recent<String, VideoPage>(PAGES_KEPT, KEEP_MS, now)

    suspend fun get(id: VideoId): VideoPage? =
        recent.get(id.value) {
            api.call("next") { put("videoId", id.value) }?.let { readVideoPage(id, it) }?.also { page -> heard(id.value, page.title) }
        }

    /** The related videos after the page whose [Page.next] key is [next]. */
    suspend fun moreRelated(next: String): Page? =
        api.call("next") { put("continuation", next) }?.let(::readRelatedMore)
}

/**
 * A video made by several channels names its owner "A and 4 more", and a tap lists them all; the first one listed
 * stands for the video, as on the service's own page.
 */
private fun readFirstCollaborator(owner: JsonObject): ChannelSummary? {
    val first = owner.obj("navigationEndpoint", "showDialogCommand", "panelLoadingStrategy", "inlineContent", "dialogViewModel")
        .obj("customContent", "listViewModel").arr("listItems")?.firstOrNull().obj("listItemViewModel") ?: return null
    val title = first.obj("title")
    val channelId = title.arr("commandRuns")?.firstOrNull().str("onTap", "innertubeCommand", "browseEndpoint", "browseId") ?: return null
    // "@handle • 33.4M subscribers", wrapped in the marks that keep the direction of the writing.
    val subtitle = first.obj("subtitle").text().orEmpty().filterNot { it in "\u200e\u200f\u2066\u2067\u2068\u2069" }
    val parts = subtitle.split("•").map { it.trim() }
    return ChannelSummary(
        id = channelId,
        name = title.text().orEmpty(),
        subscribersText = parts.firstOrNull { "subscriber" in it },
        thumbnails = readImages(first.arr("leadingAccessory", "avatarViewModel", "image", "sources")),
        handle = parts.firstOrNull { it.startsWith("@") },
    )
}

internal fun readVideoPage(id: VideoId, answer: JsonElement): VideoPage? {
    val watch = answer.obj("contents", "twoColumnWatchNextResults") ?: return null
    val blocks = watch.arr("results", "results", "contents").orEmpty()
    val primary = blocks.firstNotNullOfOrNull { it.obj("videoPrimaryInfoRenderer") }
    val secondary = blocks.firstNotNullOfOrNull { it.obj("videoSecondaryInfoRenderer") }
    val owner = secondary.obj("owner", "videoOwnerRenderer")
    val like = primary.obj("videoActions").find("likeButtonViewModel")
    val chat = watch.obj("conversationBar", "liveChatRenderer")
    val dateText = primary.obj("dateText").text()

    return VideoPage(
        id = id,
        title = primary.obj("title").text().orEmpty(),
        viewsText = primary.obj("viewCount", "videoViewCountRenderer", "viewCount").text(),
        dateText = dateText,
        relativeDateText = primary.obj("relativeDateText").text(),
        likes = (like.find("accessibilityText") as? JsonPrimitive)?.content?.let(::firstNumber),
        likesText = (like.find("title") as? JsonPrimitive)?.content,
        description = secondary.obj("attributedDescription").text()
            ?: secondary.obj("description").text().orEmpty(),
        channel = owner?.let { node ->
            val name = node.obj("title") ?: return@let readFirstCollaborator(node)
            val channelId = name.arr("runs")?.firstOrNull().str("navigationEndpoint", "browseEndpoint", "browseId")
                ?: return@let null
            ChannelSummary(
                id = channelId,
                name = name.text().orEmpty(),
                subscribersText = node.obj("subscriberCountText").text(),
                thumbnails = readImages(node.arr("thumbnail", "thumbnails")),
                handle = name.arr("runs")?.firstOrNull().str("navigationEndpoint", "browseEndpoint", "canonicalBaseUrl")
                    ?.removePrefix("/")?.takeIf { it.startsWith("@") },
            )
        },
        related = readRelated(watch.arr("secondaryResults", "secondaryResults", "results").orEmpty()),
        commentsKey = blocks.firstOrNull { it.str("itemSectionRenderer", "sectionIdentifier") == "comment-item-section" }
            ?.arr("itemSectionRenderer", "contents")?.firstNotNullOfOrNull(::readNextKey),
        commentsText = readCommentsText(answer),
        likeStatus = (like.find("likeStatus") as? JsonPrimitive)?.content,
        subscribed = (secondary.find("subscribeButtonRenderer").find("subscribed") as? JsonPrimitive)?.content == "true",
        chapters = readChapters(answer),
        replays = readReplays(answer),
        mostReplayedMs = readMostReplayed(answer),
        chatKey = chat?.arr("continuations")?.firstNotNullOfOrNull { it.str("reloadContinuationData", "continuation") },
        chatReplay = chat?.bool("isReplay") == true,
        waiting = primary.obj("viewCount", "videoViewCountRenderer", "viewCount").text()?.contains("waiting", ignoreCase = true) == true ||
            dateText?.let { it.startsWith("Scheduled for") || it.startsWith("Premieres ") } == true,
    )
}

/** The comment count the service puts on the comments panel's header. */
internal fun readCommentsText(answer: JsonElement): String? =
    answer.arr("engagementPanels")?.firstNotNullOfOrNull { panel ->
        panel.obj("engagementPanelSectionListRenderer")
            ?.takeIf { it.str("panelIdentifier") == "engagement-panel-comments-section" }
            ?.obj("header", "engagementPanelTitleHeaderRenderer", "contextualInfo")?.text()
    }

/** The heatmap the service sends with a page: one intensity for each equal stretch of the video. */
private fun heatmapOf(answer: JsonElement): JsonObject? =
    answer.arr("frameworkUpdates", "entityBatchUpdate", "mutations")?.firstNotNullOfOrNull { mutation ->
        mutation.obj("payload", "macroMarkersListEntity", "markersList")?.takeIf { it.str("markerType") == "MARKER_TYPE_HEATMAP" }
    }

internal fun readReplays(answer: JsonElement): List<Float> =
    heatmapOf(answer)?.arr("markers").orEmpty().mapNotNull { marker ->
        (marker.obj()?.get("intensityScoreNormalized") as? JsonPrimitive)?.content?.toFloatOrNull()?.coerceIn(0f, 1f)
    }

internal fun readMostReplayed(answer: JsonElement): List<Long> =
    heatmapOf(answer)?.arr("markersDecoration", "timedMarkerDecorations").orEmpty().mapNotNull { decoration ->
        (decoration.obj()?.get("decorationTimeMillis") as? JsonPrimitive)?.content?.toLongOrNull()
    }.sorted()

/** The chapters the player bar marks, from the page's player overlay. */
internal fun readChapters(answer: JsonElement): List<Chapter> =
    (answer.obj("playerOverlays").find("chapters") as? JsonArray).orEmpty().mapNotNull { entry ->
        val chapter = entry.obj("chapterRenderer") ?: return@mapNotNull null
        val start = (chapter["timeRangeStartMillis"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return@mapNotNull null
        Chapter(chapter.obj("title").text().orEmpty(), start, readImages(chapter.arr("thumbnail", "thumbnails")).firstOrNull()?.url)
    }.sortedBy { it.startMs }

private fun readRelatedMore(answer: JsonElement): Page {
    val entries = answer.arr("onResponseReceivedEndpoints")
        ?.firstNotNullOfOrNull { it.arr("appendContinuationItemsAction", "continuationItems") }
        .orEmpty()
    return readRelated(entries)
}

private fun readRelated(entries: List<JsonElement>): Page {
    // Related videos come either straight in the list or wrapped in a section.
    val flat = entries.flatMap { entry -> entry.arr("itemSectionRenderer", "contents") ?: listOf(entry) }
    val items = flat.flatMap(::readItems).distinctBy(::itemKey)
    val next = flat.firstNotNullOfOrNull(::readNextKey)
    return Page(items, next)
}

/** The first whole number in [text], ignoring thousands separators: "along with 381,669 other people" is 381669. */
internal fun firstNumber(text: String): Long? =
    Regex("""\d[\d,.  ]*\d|\d""").find(text)?.value?.filter(Char::isDigit)?.toLongOrNull()

/** How many pages are kept for opening again, and for how long. */
private const val PAGES_KEPT = 30
private const val KEEP_MS = 10 * 60_000L
