package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.account.PlaylistPrivacy
import com.blazify.video.core.account.privacyOf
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
    /** The page shows the signs of the signed-in person's own playlist, whose name and videos they can change. */
    val editable: Boolean = false,
    /** Who can see it, where the page says, as it does for the person's own playlist. */
    val privacy: PlaylistPrivacy? = null,
)

/** Reads playlists: the header, and the videos page by page. */
class Playlists(private val api: WebApi, now: () -> Long = { 0 }) {

    // A playlist opened again soon after shows at once.
    private val recent = Recent<String, PlaylistPage>(PLAYLISTS_KEPT, PLAYLIST_KEEP_MS, now)

    suspend fun get(id: String): PlaylistPage? =
        recent.get(id) {
            // The service's mixes have no page of their own; they come with a video's page, as when one plays.
            if (id.startsWith(MIX_PREFIX)) return@get mix(id)
            api.call("browse") { put("browseId", "VL$id") }?.let { readPlaylistPage(id, it) }
        }

    private suspend fun mix(id: String): PlaylistPage? =
        api.call("next") {
            // A mix made from one video is named after it: its id after the prefix.
            id.removePrefix(MIX_PREFIX).takeIf { it.length == VIDEO_ID_LENGTH }?.let { put("videoId", it) }
            put("playlistId", id)
        }?.let { readMix(id, it) }

    /** Lets go of the playlist [id] kept for opening again, once it was changed, so it is read afresh. */
    suspend fun forget(id: String) = recent.forget(id)

    /** The videos after the page whose [Page.next] key is [next]. */
    suspend fun more(next: String): Page? =
        api.call("browse") { put("continuation", next) }?.let { readMoreRows(it) }
}

/**
 * A playlist's own videos on its first page, and the key to the next. Below them the service may put
 * suggestions, videos and other playlists in sections of their own, so only the first run of rows is read.
 */
internal fun readPlaylistRows(contents: JsonElement?): Page {
    val rows = firstRowList(contents) ?: return collectItems(contents)
    return Page(rows.flatMap(::readItems).filterIsInstance<Item.Video>(), rows.firstNotNullOfOrNull(::readNextKey))
}

/**
 * A later page of a playlist. Its rows come straight in the list to add; once the list has ended, the
 * next page holds only suggestions in sections of their own, and that is where the playlist stops.
 */
internal fun readMoreRows(answer: JsonElement): Page {
    val added = answer.arr("onResponseReceivedActions").orEmpty().flatMap { action ->
        action.arr("appendContinuationItemsAction", "continuationItems") ?: action.arr("reloadContinuationItemsCommand", "continuationItems").orEmpty()
    }
    val videos = added.flatMap(::readItems).filterIsInstance<Item.Video>()
    return Page(videos, if (videos.isEmpty()) null else added.firstNotNullOfOrNull(::readNextKey))
}

/** The first list under [node] that holds a playlist row itself, rather than sections around rows. */
private fun firstRowList(node: JsonElement?): JsonArray? = when (node) {
    is JsonArray -> if (node.any { entry -> PLAYLIST_ROWS.any { entry.obj(it) != null } }) node else node.firstNotNullOfOrNull(::firstRowList)
    is JsonObject -> node.values.firstNotNullOfOrNull(::firstRowList)
    else -> null
}

private val PLAYLIST_ROWS = listOf("playlistVideoRenderer", "lockupViewModel", "videoRenderer")

/** A mix as the side panel of a video's page lists it: its name, who made it, and its videos in order. */
internal fun readMix(id: String, answer: JsonElement): PlaylistPage? {
    val panel = answer.obj("contents", "twoColumnWatchNextResults", "playlist", "playlist") ?: return null
    val videos = panel.arr("contents").orEmpty().mapNotNull { entry ->
        (entry.obj("playlistPanelVideoRenderer") ?: entry.obj("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer"))?.let(::readPanelVideo)
    }
    if (videos.isEmpty()) return null
    return PlaylistPage(
        id = id,
        title = panel.obj("titleText").text() ?: panel.str("title") ?: "Mix",
        ownerName = panel.obj("ownerName").text() ?: panel.obj("shortBylineText").text(),
        ownerId = null,
        sizeText = "Mix",
        viewsText = null,
        description = null,
        cover = videos.first().thumbnails,
        items = Page(videos, null),
    )
}

private fun readPanelVideo(node: JsonElement): Item.Video? {
    val id = node.str("videoId")?.let(VideoId::of) ?: return null
    val byline = node.arr("shortBylineText", "runs")?.firstOrNull()
    return Item.Video(
        id = id,
        title = node.obj("title").text().orEmpty(),
        channelName = node.obj("shortBylineText").text(),
        channelId = byline.str("navigationEndpoint", "browseEndpoint", "browseId"),
        lengthSeconds = node.obj("lengthText").text()?.let(::parseDuration),
        viewsText = null,
        publishedText = null,
        thumbnails = readImages(node.arr("thumbnail", "thumbnails")),
        isLive = false,
        isShort = false,
        badges = emptyList(),
    )
}

private const val MIX_PREFIX = "RD"
private const val VIDEO_ID_LENGTH = 11

internal fun readPlaylistPage(id: String, answer: JsonElement): PlaylistPage? {
    answer.obj("header", "playlistHeaderRenderer")?.let { header ->
        return readOlderPlaylistPage(id, header, answer)?.let { page ->
            page.copy(
                editable = canEdit(id) && (header.bool("isEditable") == true || header.obj("editableDetails") != null || editsItself(id, answer)),
                privacy = privacyOf(header.str("privacy")),
            )
        }
    }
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
        items = readPlaylistRows(answer.obj("contents")),
        editable = canEdit(id) && editsItself(id, answer),
        privacy = words.firstNotNullOfOrNull { word -> PlaylistPrivacy.entries.firstOrNull { it.title == word.trim() } },
    )
}

/** Only the person's own playlists can be changed; Watch later, Liked videos and mixes are the service's. */
private fun canEdit(id: String): Boolean = id.startsWith(OWN_PREFIX)

/**
 * Whether the page holds the person's own ways to change the playlist: a row's "Remove from" or the
 * header's name editing sends a change to this very playlist, which no one else's page offers.
 */
private fun editsItself(id: String, answer: JsonElement): Boolean {
    fun walk(node: JsonElement?): Boolean = when (node) {
        is JsonObject -> node.obj("playlistEditEndpoint")?.str("playlistId") == id || node.values.any(::walk)
        is JsonArray -> node.any(::walk)
        else -> false
    }
    return walk(answer)
}

/** The start of every playlist a person makes. */
private const val OWN_PREFIX = "PL"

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
        items = readPlaylistRows(answer.obj("contents")),
    )
}

/** How many playlists are kept for opening again, and for how long. */
private const val PLAYLISTS_KEPT = 20
private const val PLAYLIST_KEEP_MS = 10 * 60_000L
