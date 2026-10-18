package com.blazify.video.core.browse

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
import kotlinx.serialization.json.put

data class ChannelPage(
    val id: String,
    val name: String,
    val handle: String?,
    val subscribersText: String?,
    /** Such as "287 videos". */
    val videosText: String?,
    val description: String?,
    val avatar: List<Image>,
    val banner: List<Image>,
    val tabs: List<ChannelTab>,
    /** What the channel opens on, usually its Home tab. */
    val opening: Page,
)

/** One tab of a channel, such as Videos or Playlists. [key] is how the service asks for it. */
data class ChannelTab(val title: String, internal val key: String)

/** Reads channels: the header, the tabs, and any tab's items page by page. */
class Channels(private val api: WebApi, now: () -> Long = { 0 }) {

    // A channel opened again soon after shows at once.
    private val recent = Recent<String, ChannelPage>(CHANNELS_KEPT, CHANNEL_KEEP_MS, now)

    suspend fun get(id: String): ChannelPage? =
        recent.get(id) { api.call("browse") { put("browseId", id) }?.let { readChannelPage(id, it) } }

    /** The first page of [tab] on the channel [id]. */
    suspend fun tab(id: String, tab: ChannelTab): Page? =
        api.call("browse") {
            put("browseId", id)
            put("params", tab.key)
        }?.let { collectItems(selectedTab(it)) }

    /** The page after the one whose [Page.next] key is [next]. */
    suspend fun more(next: String): Page? =
        api.call("browse") { put("continuation", next) }?.let { answer ->
            collectItems(answer.arr("onResponseReceivedActions"))
        }
}

internal fun readChannelPage(id: String, answer: JsonElement): ChannelPage? {
    val header = answer.obj("header", "pageHeaderRenderer", "content", "pageHeaderViewModel")
    val metadata = answer.obj("metadata", "channelMetadataRenderer")
    val name = header.obj("title", "dynamicTextViewModel", "text").text() ?: metadata.str("title") ?: return null
    val rows = header.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty()
        .flatMap { row -> row.arr("metadataParts").orEmpty().mapNotNull { it.obj("text").text() } }
    val tabs = answer.arr("contents", "twoColumnBrowseResultsRenderer", "tabs").orEmpty().mapNotNull { tab ->
        val renderer = tab.obj("tabRenderer") ?: return@mapNotNull null
        val title = renderer.str("title") ?: return@mapNotNull null
        val key = renderer.str("endpoint", "browseEndpoint", "params") ?: return@mapNotNull null
        ChannelTab(title, key)
    }
    return ChannelPage(
        id = id,
        name = name,
        handle = rows.firstOrNull { it.startsWith("@") },
        subscribersText = rows.firstOrNull { it.endsWith("subscribers") || it.endsWith("subscriber") },
        videosText = rows.firstOrNull { it.endsWith("videos") || it.endsWith("video") },
        description = header.obj("description", "descriptionPreviewViewModel", "description").text()
            ?: metadata.str("description"),
        avatar = readImages(header.obj("image").find("sources") as? JsonArray),
        banner = readImages(header.arr("banner", "imageBannerViewModel", "image", "sources")),
        tabs = tabs,
        opening = collectItems(selectedTab(answer)),
    )
}

/** The content of whichever tab the answer opened on. */
internal fun selectedTab(answer: JsonElement): JsonElement? =
    answer.arr("contents", "twoColumnBrowseResultsRenderer", "tabs").orEmpty()
        .mapNotNull { it.obj("tabRenderer") }
        .firstOrNull { it.bool("selected") == true }
        ?.get("content")

/** How many channels are kept for opening again, and for how long. */
private const val CHANNELS_KEPT = 20
private const val CHANNEL_KEEP_MS = 10 * 60_000L
