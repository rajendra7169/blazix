package com.blazify.video.core.browse

import com.blazify.video.core.net.Recent
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.video.Image
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

data class PlaylistPage(
    val id: String,
    val title: String,
    val ownerName: String?,
    val ownerId: String?,
    /** Such as "32 videos". */
    val sizeText: String?,
    /** Such as "17,763 views". */
    val viewsText: String?,
    val description: String?,
    val cover: List<Image>,
    val items: Page,
)

/** Reads playlists: the header, and the videos page by page. */
class Playlists(private val api: WebApi, now: () -> Long = { 0 }) {

    // A playlist opened again soon after shows at once.
    private val recent = Recent<String, PlaylistPage>(PLAYLISTS_KEPT, PLAYLIST_KEEP_MS, now)

    suspend fun get(id: String): PlaylistPage? =
        recent.get(id) { api.call("browse") { put("browseId", "VL$id") }?.let { readPlaylistPage(id, it) } }

    /** The videos after the page whose [Page.next] key is [next]. */
    suspend fun more(next: String): Page? =
        api.call("browse") { put("continuation", next) }?.let { collectItems(it.arr("onResponseReceivedActions")) }
}

internal fun readPlaylistPage(id: String, answer: JsonElement): PlaylistPage? {
    answer.obj("header", "playlistHeaderRenderer")?.let { return readOlderPlaylistPage(id, it, answer) }
    val header = answer.obj("header", "pageHeaderRenderer", "content", "pageHeaderViewModel")
    val metadata = answer.obj("metadata", "playlistMetadataRenderer")
    val title = header.obj("title", "dynamicTextViewModel", "text").text() ?: metadata.str("title") ?: return null

    // The owner sits beside an avatar, so its words are one level deeper than the other parts.
    val parts = header.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty()
        .flatMap { it.arr("metadataParts").orEmpty() }
    val ownerPart = parts.firstOrNull { it.obj("avatarStack") != null }
    val words = parts.mapNotNull { it.obj("text").text() }

    return PlaylistPage(
        id = id,
        title = title,
        ownerName = ownerPart.obj("avatarStack", "avatarStackViewModel", "text").text()?.removePrefix("by "),
        ownerId = (ownerPart.find("browseId") as? JsonPrimitive)?.content,
        sizeText = words.firstOrNull { it.endsWith(" videos") || it.endsWith(" video") },
        viewsText = words.firstOrNull { it.endsWith(" views") || it.endsWith(" view") },
        description = header.obj("description", "descriptionPreviewViewModel", "description").text()
            ?: metadata.str("description"),
        cover = readImages(header.obj("heroImage").find("sources") as? JsonArray),
        items = collectItems(answer.obj("contents")),
    )
}

/** The older header, still used for some lists such as a channel's uploads. */
private fun readOlderPlaylistPage(id: String, header: JsonElement, answer: JsonElement): PlaylistPage? {
    val title = header.obj("title").text() ?: return null
    val owner = header.obj("ownerText")
    return PlaylistPage(
        id = id,
        title = title,
        ownerName = owner.text(),
        ownerId = owner.arr("runs")?.firstOrNull().str("navigationEndpoint", "browseEndpoint", "browseId"),
        sizeText = header.obj("numVideosText").text(),
        viewsText = header.obj("viewCountText").text(),
        description = header.obj("descriptionText").text(),
        cover = readImages(header.find("thumbnails") as? JsonArray),
        items = collectItems(answer.obj("contents")),
    )
}

/** How many playlists are kept for opening again, and for how long. */
private const val PLAYLISTS_KEPT = 20
private const val PLAYLIST_KEEP_MS = 10 * 60_000L
