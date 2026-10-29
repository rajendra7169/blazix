package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.video.Image
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The items in one entry of a result list. Most entries are one item; a shelf
 * of short videos is several. Entries Blazix doesn't show, such as ads or
 * "people also searched for", come back empty.
 */
internal fun readItems(entry: JsonElement): List<Item> {
    entry.obj("videoRenderer")?.let { return listOfNotNull(readVideo(it)) }
    entry.obj("gridVideoRenderer")?.let { return listOfNotNull(readVideo(it)) }
    entry.obj("compactVideoRenderer")?.let { return listOfNotNull(readVideo(it)) }
    entry.obj("playlistVideoRenderer")?.let { return listOfNotNull(readPlaylistVideo(it)) }
    entry.obj("channelRenderer")?.let { return listOfNotNull(readChannel(it)) }
    entry.obj("gridChannelRenderer")?.let { return listOfNotNull(readChannel(it)) }
    entry.obj("gridPlaylistRenderer")?.let { return listOfNotNull(readPlaylist(it)) }
    entry.obj("playlistRenderer")?.let { return listOfNotNull(readPlaylist(it)) }
    entry.obj("lockupViewModel")?.let { return listOfNotNull(readLockup(it)) }
    entry.obj("shortsLockupViewModel")?.let { return listOfNotNull(readShort(it)) }
    entry.obj("gridShelfViewModel")?.let { shelf ->
        return shelf.arr("contents").orEmpty().flatMap(::readItems)
    }
    entry.obj("reelShelfRenderer")?.let { shelf ->
        return shelf.arr("items").orEmpty().flatMap(::readItems)
    }
    return emptyList()
}

private fun readVideo(node: JsonObject): Item.Video? {
    val id = node.str("videoId")?.let(VideoId::of) ?: return null
    val owner = node.obj("ownerText") ?: node.obj("longBylineText") ?: node.obj("shortBylineText")
    val badges = node.arr("badges").orEmpty().mapNotNull { it.str("metadataBadgeRenderer", "label") }
    val overlayStyles = node.arr("thumbnailOverlays").orEmpty()
        .mapNotNull { it.str("thumbnailOverlayTimeStatusRenderer", "style") }
    val lengthText = node.obj("lengthText").text()
    return Item.Video(
        id = id,
        title = node.obj("title").text().orEmpty(),
        channelName = owner.text(),
        channelId = owner.arr("runs")?.firstOrNull().str("navigationEndpoint", "browseEndpoint", "browseId"),
        lengthSeconds = lengthText?.let(::parseDuration),
        viewsText = node.obj("viewCountText").text(),
        publishedText = node.obj("publishedTimeText").text(),
        thumbnails = readImages(node.arr("thumbnail", "thumbnails")),
        isLive = "LIVE" in overlayStyles || badges.any { it.equals("LIVE", ignoreCase = true) },
        isShort = "SHORTS" in overlayStyles,
        badges = badges,
        channelPicture = smallest(
            node.arr("channelThumbnailSupportedRenderers", "channelThumbnailWithLinkRenderer", "thumbnail", "thumbnails")
                ?: node.arr("channelThumbnail", "thumbnails")
                ?: node.obj("avatar", "decoratedAvatarViewModel", "avatar", "avatarViewModel").arr("image", "sources"),
        ),
        upcomingSeconds = node.str("upcomingEventData", "startTime")?.toLongOrNull(),
        snippet = node.arr("detailedMetadataSnippets")?.firstOrNull().obj("snippetText").text() ?: node.obj("descriptionSnippet").text(),
    )
}

/**
 * A row of a playlist's own page. It has a video's fields, except that its views and age come
 * together in one line ("1.2M views • 3 years ago") and its length may come only in seconds.
 */
private fun readPlaylistVideo(node: JsonObject): Item.Video? {
    val video = readVideo(node) ?: return null
    val info = node.arr("videoInfo", "runs").orEmpty().mapNotNull { it.str("text") }.filter { it.isNotBlank() && it.trim() != "•" }
    return video.copy(
        lengthSeconds = video.lengthSeconds ?: node.str("lengthSeconds")?.toLongOrNull(),
        viewsText = video.viewsText ?: info.firstOrNull { VIEWS.containsMatchIn(it) },
        publishedText = video.publishedText ?: info.firstOrNull { !VIEWS.containsMatchIn(it) },
    )
}

/** The smallest picture of a list that is at least big enough for a small round avatar, made absolute. */
internal fun smallest(images: JsonArray?): String? {
    val all = readImages(images)
    val chosen = all.filter { (it.width ?: 0) >= AVATAR_MIN }.minByOrNull { it.width ?: 0 } ?: all.firstOrNull()
    return chosen?.url?.let(::absolute)
}

private const val AVATAR_MIN = 68

private fun readChannel(node: JsonObject): Item.Channel? {
    val id = node.str("channelId") ?: return null
    // Search shows the handle where the subscriber count used to be, and the
    // count where the video count was. Whichever starts with @ is the handle.
    val small = listOfNotNull(node.obj("subscriberCountText").text(), node.obj("videoCountText").text())
    return Item.Channel(
        id = id,
        name = node.obj("title").text().orEmpty(),
        handle = small.firstOrNull { it.startsWith("@") },
        subscribersText = small.firstOrNull { !it.startsWith("@") },
        description = node.obj("descriptionSnippet").text(),
        thumbnails = readImages(node.arr("thumbnail", "thumbnails")).map { it.copy(url = absolute(it.url)) },
    )
}

/** The older playlist shapes, still used on some account pages. */
private fun readPlaylist(node: JsonObject): Item.Playlist? {
    val id = node.str("playlistId") ?: return null
    return Item.Playlist(
        id = id,
        title = node.obj("title").text().orEmpty(),
        channelName = node.obj("shortBylineText").text() ?: node.obj("longBylineText").text(),
        sizeText = node.obj("videoCountText").text() ?: node.obj("videoCountShortText").text()?.let { "$it videos" },
        thumbnails = readImages(
            node.arr("thumbnail", "thumbnails") ?: node.arr("thumbnails")?.firstOrNull()?.arr("thumbnails"),
        ).map { it.copy(url = absolute(it.url)) },
    )
}

/** The newer result shape, used for related videos, playlists and mixes. */
private fun readLockup(node: JsonObject): Item? = when (node.str("contentType")) {
    "LOCKUP_CONTENT_TYPE_VIDEO" -> readVideoLockup(node)
    "LOCKUP_CONTENT_TYPE_PLAYLIST" -> readPlaylistLockup(node)
    else -> null
}

private fun readVideoLockup(node: JsonObject): Item.Video? {
    val id = node.str("contentId")?.let(VideoId::of) ?: return null
    val metadata = node.obj("metadata", "lockupMetadataViewModel")
    val rows = metadata.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty()
        .map { row -> row.arr("metadataParts").orEmpty().mapNotNull { it.obj("text").text() } }
        .filter { it.isNotEmpty() }
    // The stats row (views, then when) is found by what it says, not where it
    // is: on a channel's own tab a solo upload has no channel row above it.
    val statsRow = rows.indexOfLast { row -> row.size >= 2 || row.any { VIEWS.containsMatchIn(it) } }
    val stats = rows.getOrNull(statsRow).orEmpty()
    val channelName = rows.take(if (statsRow >= 0) statsRow else rows.size).firstOrNull { it.size == 1 }?.single()
    val image = node.obj("contentImage", "thumbnailViewModel")
    val badges = image.arr("overlays").orEmpty()
        .flatMap { it.arr("thumbnailBottomOverlayViewModel", "badges").orEmpty() }
        .mapNotNull { it.obj("thumbnailBadgeViewModel") }
    val live = badges.any { it.str("badgeStyle")?.contains("LIVE") == true || it.str("text") == "LIVE" }
    val length = badges.firstNotNullOfOrNull { badge -> badge.str("text")?.let(::parseDuration) }
    return Item.Video(
        id = id,
        title = metadata.obj("title").text().orEmpty(),
        channelName = channelName,
        channelId = metadata.obj("image").find("browseId")?.let { (it as? JsonPrimitive)?.content },
        lengthSeconds = length,
        viewsText = stats.getOrNull(0),
        publishedText = stats.getOrNull(1),
        thumbnails = readImages(image.arr("image", "sources")),
        isLive = live,
        isShort = false,
        badges = emptyList(),
        channelPicture = smallest(metadata.obj("image", "decoratedAvatarViewModel", "avatar", "avatarViewModel").arr("image", "sources")),
    )
}

private fun readPlaylistLockup(node: JsonObject): Item.Playlist? {
    val id = node.str("contentId") ?: return null
    val metadata = node.obj("metadata", "lockupMetadataViewModel")
    val rows = metadata.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty()
    val image = node.obj("contentImage", "collectionThumbnailViewModel", "primaryThumbnail", "thumbnailViewModel")
    val badge = image.arr("overlays").orEmpty()
        .flatMap { it.arr("thumbnailOverlayBadgeViewModel", "thumbnailBadges").orEmpty() }
        .firstNotNullOfOrNull { it.str("thumbnailBadgeViewModel", "text") }
    return Item.Playlist(
        id = id,
        title = metadata.obj("title").text().orEmpty(),
        // Search results put the kind after the name in the same words: "Name • Playlist".
        channelName = rows.firstOrNull().arr("metadataParts")?.firstOrNull().obj("text").text()
            ?.substringBefore(" • ")?.substringBefore(" · "),
        sizeText = badge,
        thumbnails = readImages(image.arr("image", "sources")),
    )
}

private fun readShort(node: JsonObject): Item.Video? {
    val id = node.str("onTap", "innertubeCommand", "reelWatchEndpoint", "videoId")?.let(VideoId::of)
        ?: node.str("entityId")?.substringAfterLast('-')?.let(VideoId::of)
        ?: return null
    val overlay = node.obj("overlayMetadata")
    return Item.Video(
        id = id,
        // The slim tiles of a sound's page carry no title of their own, only the words read aloud for it.
        title = overlay.obj("primaryText").text()
            ?: node.str("accessibilityText")?.replace(SPOKEN_TAIL, "").orEmpty(),
        channelName = null,
        channelId = null,
        lengthSeconds = null,
        viewsText = overlay.obj("secondaryText").text(),
        publishedText = null,
        thumbnails = readImages(node.arr("thumbnailViewModel", "thumbnailViewModel", "image", "sources")),
        isLive = false,
        isShort = true,
        badges = emptyList(),
    )
}

/** The end of a short's spoken words after its title: ", 6.5 million views - play Short". */
private val SPOKEN_TAIL = Regex(""",[^,]*\bviews?\b[^,]*$""")

private val VIEWS = Regex("""\b(views?|watching)\b""", RegexOption.IGNORE_CASE)

/** The result shapes [readItems] understands, so a walk can stop at them instead of looking inside. */
private val ITEM_KEYS = setOf(
    "videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer", "channelRenderer",
    "gridChannelRenderer", "gridPlaylistRenderer", "playlistRenderer",
    "lockupViewModel", "shortsLockupViewModel",
)

/**
 * Every item anywhere under [node], in order, and the first next-page key.
 * Channel tabs nest their results differently from one tab to the next (grids,
 * sections, shelves), so instead of following each nesting this walks the
 * whole tree and stops at every shape it knows.
 */
internal fun collectItems(node: JsonElement?): Page {
    val items = mutableListOf<Item>()
    var next: String? = null

    fun walk(element: JsonElement?) {
        when (element) {
            is JsonObject -> {
                if (element.keys.any { it in ITEM_KEYS }) {
                    items += readItems(element)
                    return
                }
                if (next == null) next = readNextKey(element)
                element.values.forEach(::walk)
            }
            is JsonArray -> element.forEach(::walk)
            else -> Unit
        }
    }

    walk(node)
    return Page(items.distinctBy(::itemKey), next)
}

/**
 * The next-page key in [entry], in either of the shapes the service uses: the
 * older `continuationItemRenderer` and the newer `continuationItemViewModel`.
 * The older one sometimes bundles its key with other commands, as a playlist of
 * one's own does.
 */
internal fun readNextKey(entry: JsonElement?): String? =
    entry.str("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token")
        ?: entry.obj("continuationItemRenderer", "continuationEndpoint", "commandExecutorCommand").arr("commands")
            ?.firstNotNullOfOrNull { it.str("continuationCommand", "token") }
        ?: entry.str("continuationItemViewModel", "continuationCommand", "innertubeCommand", "continuationCommand", "token")

internal fun itemKey(item: Item) = item.key

internal fun readImages(list: List<JsonElement>?): List<Image> = list.orEmpty()
    .mapNotNull { node ->
        val url = node.str("url") ?: return@mapNotNull null
        Image(url, intAt(node, "width"), intAt(node, "height"))
    }
    .sortedByDescending { (it.width ?: 0) * (it.height ?: 0) }

private fun intAt(node: JsonElement, key: String): Int? =
    (node as? JsonObject)?.get(key)?.toString()?.toIntOrNull()

/** Some image links come without a scheme, as `//host/path`. */
private fun absolute(url: String) = if (url.startsWith("//")) "https:$url" else url

/** "7:45" or "1:02:03" as seconds; null when it isn't a duration. */
internal fun parseDuration(text: String): Long? {
    val parts = text.trim().split(':')
    if (parts.size !in 1..3) return null
    return parts.fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: return null) }
}
