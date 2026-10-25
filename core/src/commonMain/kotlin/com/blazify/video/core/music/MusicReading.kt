package com.blazify.video.core.music

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.parseDuration
import com.blazify.video.core.browse.readImages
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

// Reading the music side's answers. Every step allows for a missing piece, so a
// changed shape loses one field rather than the whole page.

private val LENGTH = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
private val PLAYS = Regex("""\b(plays|views|watching)\b""", RegexOption.IGNORE_CASE)
private val KIND_WORDS = setOf("Song", "Video", "Album", "Single", "EP", "Playlist", "Artist", "Episode", "Podcast", "Profile")
private const val SEPARATOR = " • "

/** The page kind a link opens, such as MUSIC_PAGE_TYPE_ALBUM. */
private fun JsonElement?.pageType(): String? =
    obj("browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig").str("pageType")

private fun JsonElement?.runs(): List<JsonObject> = arr("runs").orEmpty().mapNotNull { it as? JsonObject }

/** A song row, as lists, search results, albums and playlists show it. Null when the row isn't something to play. */
internal fun readSong(row: JsonObject, albumPicture: List<Image> = emptyList(), albumArtists: List<ArtistLink> = emptyList(), album: AlbumLink? = null): Song? {
    val columns = row.arr("flexColumns").orEmpty().map { it.obj("musicResponsiveListItemFlexColumnRenderer", "text") }
    val titleRuns = columns.firstOrNull().runs()
    val id = row.str("playlistItemData", "videoId")
        ?: titleRuns.firstNotNullOfOrNull { it.str("navigationEndpoint", "watchEndpoint", "videoId") }
        ?: row.str("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId")
    val videoId = id?.let(VideoId::of) ?: return null
    val title = titleRuns.joinToString("") { it.str("text").orEmpty() }.ifEmpty { return null }
    val artists = mutableListOf<ArtistLink>()
    var foundAlbum: AlbumLink? = null
    var length: Long? = null
    var plays: String? = null
    val plain = mutableListOf<String>()
    val rest = columns.drop(1).flatMap { it.runs() } +
        row.arr("fixedColumns").orEmpty().flatMap { it.obj("musicResponsiveListItemFixedColumnRenderer", "text").runs() }
    for (run in rest) {
        val words = run.str("text")?.trim().orEmpty()
        if (words.isEmpty() || run.str("text") == SEPARATOR || words == "•") continue
        val link = run.obj("navigationEndpoint")
        val browseId = link.str("browseEndpoint", "browseId")
        when {
            link.pageType() == "MUSIC_PAGE_TYPE_ARTIST" || link.pageType() == "MUSIC_PAGE_TYPE_USER_CHANNEL" || browseId?.startsWith("UC") == true ->
                artists += ArtistLink(words, browseId)
            link.pageType() == "MUSIC_PAGE_TYPE_ALBUM" || browseId?.startsWith("MPREb") == true -> foundAlbum = AlbumLink(words, browseId)
            LENGTH.matches(words) -> length = parseDuration(words)
            PLAYS.containsMatchIn(words) -> plays = words
            words in KIND_WORDS -> Unit
            else -> plain += words
        }
    }
    // Some rows name their artist without a link, such as "Various Artists".
    if (artists.isEmpty()) plain.firstOrNull()?.let { artists += ArtistLink(it, null) }
    val pictures = readImages(row.arr("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")).ifEmpty { albumPicture }
    return Song(
        id = videoId,
        title = title,
        artists = artists.ifEmpty { albumArtists },
        album = foundAlbum ?: album,
        lengthSeconds = length,
        thumbnails = pictures,
        plays = plays,
    )
}

/** A row that isn't a song, such as an artist or an album in search results, as a card. */
internal fun readRowCard(row: JsonObject): MusicCard? {
    val columns = row.arr("flexColumns").orEmpty().map { it.obj("musicResponsiveListItemFlexColumnRenderer", "text") }
    val title = columns.firstOrNull().text() ?: return null
    val link = row.obj("navigationEndpoint")
    val browseId = link.str("browseEndpoint", "browseId") ?: return null
    val kind = kindOf(link.pageType(), browseId) ?: return null
    val subtitle = columns.drop(1).mapNotNull { it.text() }.joinToString(SEPARATOR).ifEmpty { null }
    return MusicCard(kind, cardId(kind, browseId), title, subtitle, readImages(row.arr("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")))
}

/** A song in a play queue, as the radio lists them. */
internal fun readQueueSong(node: JsonObject): Song? {
    val videoId = node.str("videoId")?.let(VideoId::of) ?: return null
    val artists = mutableListOf<ArtistLink>()
    var album: AlbumLink? = null
    for (run in node.obj("longBylineText").runs()) {
        val words = run.str("text")?.trim().orEmpty()
        val link = run.obj("navigationEndpoint")
        val browseId = link.str("browseEndpoint", "browseId")
        when {
            link.pageType() == "MUSIC_PAGE_TYPE_ARTIST" || browseId?.startsWith("UC") == true -> artists += ArtistLink(words, browseId)
            link.pageType() == "MUSIC_PAGE_TYPE_ALBUM" || browseId?.startsWith("MPREb") == true -> album = AlbumLink(words, browseId)
        }
    }
    if (artists.isEmpty()) node.obj("shortBylineText").text()?.let { artists += ArtistLink(it, null) }
    return Song(
        id = videoId,
        title = node.obj("title").text().orEmpty(),
        artists = artists,
        album = album,
        lengthSeconds = node.obj("lengthText").text()?.let(::parseDuration),
        thumbnails = readImages(node.arr("thumbnail", "thumbnails")),
    )
}

private fun kindOf(pageType: String?, browseId: String): MusicKind? = when {
    pageType == "MUSIC_PAGE_TYPE_ALBUM" || browseId.startsWith("MPREb") -> MusicKind.Album
    pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" || browseId.startsWith("UC") -> MusicKind.Artist
    pageType == "MUSIC_PAGE_TYPE_PLAYLIST" || browseId.startsWith("VL") -> MusicKind.Playlist
    else -> null
}

/** Playlists open by their own id, without the page prefix. */
private fun cardId(kind: MusicKind, browseId: String) = if (kind == MusicKind.Playlist) browseId.removePrefix("VL") else browseId

/** A tile on a shelf: an album, playlist or artist that opens, or a song or video that plays. */
internal fun readCard(node: JsonObject): MusicCard? {
    val title = node.obj("title").text() ?: return null
    val subtitle = node.obj("subtitle").text()
    val pictures = readImages(node.arr("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
    val link = node.obj("navigationEndpoint")
    link.str("watchEndpoint", "videoId")?.let { videoId ->
        val type = link.str("watchEndpoint", "watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType")
        return MusicCard(if (type == "MUSIC_VIDEO_TYPE_ATV") MusicKind.Song else MusicKind.Video, videoId, title, subtitle, pictures)
    }
    val browseId = link.str("browseEndpoint", "browseId") ?: return null
    val kind = kindOf(link.pageType(), browseId) ?: return null
    return MusicCard(kind, cardId(kind, browseId), title, subtitle, pictures)
}

/** Every shelf on a page, in order: rows of cards, lists of songs, grids, and a search's top result. */
internal fun readShelves(root: JsonElement?): List<MusicShelf> {
    val shelves = mutableListOf<MusicShelf>()
    // A search for everything lists its results one to a section, all kinds mixed: they are gathered into one shelf.
    val loose = mutableListOf<JsonElement>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> {
                val carousel = node.obj("musicCarouselShelfRenderer") ?: node.obj("musicImmersiveCarouselShelfRenderer")
                val list = node.obj("musicShelfRenderer") ?: node.obj("musicPlaylistShelfRenderer")
                val grid = node.obj("gridRenderer")
                val top = node.obj("musicCardShelfRenderer")
                val section = node.obj("itemSectionRenderer")
                when {
                    carousel != null -> readShelf(carousel, carousel.obj("header", "musicCarouselShelfBasicHeaderRenderer"), carousel.arr("contents"))?.let(shelves::add)
                    list != null -> readShelf(list, list, list.arr("contents"))?.let(shelves::add)
                    grid != null -> readShelf(grid, grid.obj("header", "gridHeaderRenderer"), grid.arr("items"))?.let(shelves::add)
                    top != null -> readTop(top)?.let(shelves::add)
                    section != null && section.arr("contents").orEmpty().any { it.obj("musicResponsiveListItemRenderer") != null } ->
                        loose += section.arr("contents").orEmpty()
                    else -> node.values.forEach(::walk)
                }
            }
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(root)
    if (loose.isNotEmpty()) readShelf(JsonObject(emptyMap()), null, JsonArray(loose))?.let { shelves += it.copy(title = "Results") }
    return shelves
}

private fun readShelf(shelf: JsonObject, header: JsonObject?, contents: JsonArray?): MusicShelf? {
    val songs = mutableListOf<Song>()
    val cards = mutableListOf<MusicCard>()
    contents.orEmpty().forEach { entry ->
        entry.obj("musicResponsiveListItemRenderer")?.let { row ->
            readSong(row)?.let(songs::add) ?: readRowCard(row)?.let(cards::add)
        }
        entry.obj("musicTwoRowItemRenderer")?.let { readCard(it)?.let(cards::add) }
    }
    if (songs.isEmpty() && cards.isEmpty()) return null
    val title = header.obj("title").text() ?: shelf.obj("title").text() ?: ""
    val more = header.obj("moreContentButton", "buttonRenderer", "navigationEndpoint").str("browseEndpoint", "browseId")
        ?: header.obj("title").runs().firstNotNullOfOrNull { it.str("navigationEndpoint", "browseEndpoint", "browseId") }
        ?: shelf.obj("bottomEndpoint").str("browseEndpoint", "browseId")
    return MusicShelf(title, songs, cards, more)
}

/** A search's best match, as a one-card shelf, with the songs it offers under it. */
private fun readTop(top: JsonObject): MusicShelf? {
    val title = top.obj("title").text() ?: return null
    val link = top.obj("title").runs().firstOrNull()?.obj("navigationEndpoint") ?: top.obj("onTap")
    val pictures = readImages(top.arr("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
    val subtitle = top.obj("subtitle").text()
    val card = link.str("watchEndpoint", "videoId")?.let { MusicCard(MusicKind.Song, it, title, subtitle, pictures) }
        ?: link.str("browseEndpoint", "browseId")?.let { browseId ->
            kindOf(link.pageType(), browseId)?.let { kind -> MusicCard(kind, cardId(kind, browseId), title, subtitle, pictures) }
        }
        ?: return null
    val songs = top.arr("contents").orEmpty().mapNotNull { entry -> entry.obj("musicResponsiveListItemRenderer")?.let { readSong(it) } }
    return MusicShelf(top.obj("header", "musicCardShelfHeaderBasicRenderer", "title").text() ?: "Top result", songs, listOf(card))
}

/** The key to a page's next part, in any of the shapes the service uses. */
internal fun readNext(root: JsonElement?): String? =
    root.find("nextContinuationData").str("continuation")
        ?: root.find("nextRadioContinuationData").str("continuation")
        ?: root.find("continuationCommand").str("token")

/** Moods and genres, each with its colour. */
internal fun readMoods(root: JsonElement?): MoodGroups {
    val moods = mutableListOf<Mood>()
    val genres = mutableListOf<Mood>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> node.obj("gridRenderer")?.let { grid ->
                val title = grid.obj("header", "gridHeaderRenderer", "title").text().orEmpty()
                val found = grid.arr("items").orEmpty().mapNotNull { it.obj("musicNavigationButtonRenderer")?.let(::readMood) }
                if (title.contains("genre", ignoreCase = true)) genres += found else moods += found
            } ?: node.values.forEach(::walk)
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(root)
    return MoodGroups(moods, genres)
}

private fun readMood(button: JsonObject): Mood? {
    val title = button.obj("buttonText").text() ?: return null
    val link = button.obj("clickCommand", "browseEndpoint") ?: return null
    val browseId = link.str("browseId") ?: return null
    val color = (button.obj("solid")?.get("leftStripeColor") as? JsonPrimitive)?.content?.toLongOrNull()?.toInt()
    return Mood(title, browseId, link.str("params"), color)
}

/** An album's page: its header, then its songs, each given the album's picture and artists. */
internal fun readAlbum(id: String, root: JsonObject): AlbumPage? {
    val header = root.find("musicResponsiveHeaderRenderer") ?: root.find("musicDetailHeaderRenderer") ?: return null
    val title = header.obj("title").text() ?: return null
    val artists = header.obj("straplineTextOne").runs()
        .filter { it.obj("navigationEndpoint") != null }
        .map { ArtistLink(it.str("text").orEmpty(), it.str("navigationEndpoint", "browseEndpoint", "browseId")) }
        .ifEmpty { header.obj("straplineTextOne").text()?.let { listOf(ArtistLink(it, null)) }.orEmpty() }
    val pictures = readImages(
        header.arr("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")
            ?: header.find("musicThumbnailRenderer").arr("thumbnail", "thumbnails"),
    )
    val albumLink = AlbumLink(title, id)
    val songs = root.find("musicShelfRenderer").arr("contents").orEmpty()
        .mapNotNull { entry -> entry.obj("musicResponsiveListItemRenderer")?.let { readSong(it, pictures, artists, albumLink) } }
    val playlistId = Regex(""""playlistId":"(OLAK5uy_[\w-]+)"""").find(root.toString())?.groupValues?.get(1)
    return AlbumPage(
        id = id,
        title = title,
        subtitle = header.obj("subtitle").text(),
        artists = artists,
        thumbnails = pictures,
        songs = songs,
        playlistId = playlistId,
        description = header.find("musicDescriptionShelfRenderer").obj("description").text(),
    )
}

/** An artist's page: their picture, their top songs, and shelves of their music and artists like them. */
internal fun readArtist(id: String, root: JsonObject): ArtistPage? {
    val header = root.find("musicImmersiveHeaderRenderer") ?: root.find("musicVisualHeaderRenderer") ?: return null
    val name = header.obj("title").text() ?: return null
    val pictures = readImages(header.find("musicThumbnailRenderer").arr("thumbnail", "thumbnails"))
    val shelves = readShelves(root)
    val top = shelves.firstOrNull { it.songs.isNotEmpty() }
    return ArtistPage(
        id = id,
        name = name,
        thumbnails = pictures,
        subscribers = header.find("subscriberCountText").text(),
        description = header.obj("description").text(),
        songs = top?.songs.orEmpty(),
        songsPlaylistId = top?.moreId?.removePrefix("VL"),
        shelves = shelves.filter { it !== top },
    )
}

/** A playlist's page: its header and its songs. */
internal fun readPlaylist(id: String, root: JsonObject): MusicPlaylistPage? {
    val header = root.find("musicResponsiveHeaderRenderer") ?: root.find("musicDetailHeaderRenderer") ?: root.find("musicEditablePlaylistDetailHeaderRenderer").find("musicResponsiveHeaderRenderer")
    val title = header.obj("title").text() ?: return null
    val songs = (root.find("musicPlaylistShelfRenderer") ?: root.find("musicShelfRenderer")).arr("contents").orEmpty()
        .mapNotNull { entry -> entry.obj("musicResponsiveListItemRenderer")?.let { readSong(it) } }
    return MusicPlaylistPage(
        id = id,
        title = title,
        author = header.obj("straplineTextOne").text() ?: header.obj("facepile", "avatarStackViewModel", "text").str("content"),
        subtitle = header.obj("subtitle").text() ?: header.obj("secondSubtitle").text(),
        thumbnails = readImages(header.find("musicThumbnailRenderer").arr("thumbnail", "thumbnails")),
        songs = songs,
        next = readNext(root.find("musicPlaylistShelfRenderer")),
    )
}

/**
 * The next part of a playlist's songs, in either shape the service answers in: the shelf's own continuation,
 * or rows to append, the last of which holds the key to the part after.
 */
internal fun readPlaylistMore(root: JsonObject): MusicSongs? {
    val rows = root.find("musicPlaylistShelfContinuation")?.arr("contents")
        ?: root.find("appendContinuationItemsAction")?.arr("continuationItems")
        ?: return null
    val songs = rows.mapNotNull { entry -> entry.obj("musicResponsiveListItemRenderer")?.let { readSong(it) } }
    val next = root.find("musicPlaylistShelfContinuation")?.let(::readNext) ?: readNext(rows)
    return MusicSongs(songs, next)
}
