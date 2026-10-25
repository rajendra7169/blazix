package com.blazify.video.core.music

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.video.Image

// What the music side of the service shows: songs, albums, artists, playlists
// and the shelves they come on. Songs are the service's own videos, so any of
// them plays through the same player as every other video.

/** A song: its video, who made it, the album it is on, and its square picture. */
data class Song(
    val id: VideoId,
    val title: String,
    val artists: List<ArtistLink>,
    val album: AlbumLink?,
    val lengthSeconds: Long?,
    val thumbnails: List<Image>,
    /** How the service words its popularity, such as "466M plays", where it says. */
    val plays: String? = null,
) {
    /** The artists' names together, such as "Ana, Ben". */
    val artistNames: String get() = artists.joinToString(", ") { it.name }

    /** Its square picture at its largest. */
    val picture: String? get() = thumbnails.maxByOrNull { it.width ?: 0 }?.url?.let(::largeSquare)

    /** The song as a video, for the player, the library and the queue. */
    fun toVideo(): Item.Video = Item.Video(
        id = id,
        title = title,
        channelName = artistNames.ifEmpty { null },
        channelId = artists.firstNotNullOfOrNull { it.id },
        lengthSeconds = lengthSeconds,
        viewsText = plays,
        publishedText = album?.title,
        thumbnails = picture?.let { listOf(Image(it, 544, 544)) } ?: thumbnails,
        isLive = false,
        isShort = false,
        badges = listOf(SONG_BADGE),
    )
}

/** Marks a video that came from the music side, so the player can show it as a song. */
const val SONG_BADGE = "Song"

/** True for a video that is one of the music side's songs. */
val Item.Video.isSong: Boolean get() = SONG_BADGE in badges

data class ArtistLink(val name: String, val id: String?)

data class AlbumLink(val title: String, val id: String?)

/** A tile on a music shelf: an album, a playlist, an artist, or a song or video to play. */
data class MusicCard(
    val kind: MusicKind,
    /** What opens it: an album's or artist's page id, a playlist's id, or a video's id. */
    val id: String,
    val title: String,
    val subtitle: String?,
    val thumbnails: List<Image>,
) {
    val picture: String? get() = thumbnails.maxByOrNull { it.width ?: 0 }?.url?.let(::largeSquare)
}

enum class MusicKind { Album, Playlist, Artist, Song, Video }

/** A song or video tile as a song to play; null for albums, artists and playlists. */
fun MusicCard.asSong(): Song? {
    if (kind != MusicKind.Song && kind != MusicKind.Video) return null
    val videoId = VideoId.of(id) ?: return null
    val parts = subtitle?.split(" • ").orEmpty().filter { it.isNotBlank() && it !in setOf("Song", "Video") }
    return Song(videoId, title, parts.take(1).map { ArtistLink(it, null) }, null, null, thumbnails)
}

/** A shelf of the music side: its title, and its songs in a list or its cards in a row. */
data class MusicShelf(
    val title: String,
    val songs: List<Song>,
    val cards: List<MusicCard>,
    /** A page with all of it, when the shelf has a "More" link. */
    val moreId: String? = null,
)

/** A page of shelves, and the key to the next page when there is one. */
data class MusicPage(val shelves: List<MusicShelf>, val next: String?)

/** A mood or a genre: its name, its colour, and the page it opens. */
data class Mood(val title: String, val browseId: String, val params: String?, val argb: Int?)

data class MoodGroups(val moods: List<Mood>, val genres: List<Mood>)

data class AlbumPage(
    val id: String,
    val title: String,
    /** Such as "Album • 2024" or "Single • 2026". */
    val subtitle: String?,
    val artists: List<ArtistLink>,
    val thumbnails: List<Image>,
    val songs: List<Song>,
    /** The playlist of its songs, for playing it all. */
    val playlistId: String?,
    val description: String?,
) {
    val picture: String? get() = thumbnails.maxByOrNull { it.width ?: 0 }?.url?.let(::largeSquare)
}

data class ArtistPage(
    val id: String,
    val name: String,
    val thumbnails: List<Image>,
    val subscribers: String?,
    val description: String?,
    val songs: List<Song>,
    /** Every song of theirs, as a playlist, for playing them all. */
    val songsPlaylistId: String?,
    /** Albums, singles, videos, playlists and artists like them. */
    val shelves: List<MusicShelf>,
) {
    val picture: String? get() = thumbnails.maxByOrNull { it.width ?: 0 }?.url
}

data class MusicPlaylistPage(
    val id: String,
    val title: String,
    val author: String?,
    val subtitle: String?,
    val thumbnails: List<Image>,
    val songs: List<Song>,
    val next: String?,
) {
    val picture: String? get() = thumbnails.maxByOrNull { it.width ?: 0 }?.url?.let(::largeSquare)
}

/** More of a playlist's songs, and the key to the part after them when there is one. */
data class MusicSongs(val songs: List<Song>, val next: String?)

/** What plays after a song, endlessly, and where its words and related music are. */
data class Radio(val songs: List<Song>, val lyricsId: String?, val relatedId: String?, val next: String?)

/** A song's words: lines that light up in time when they are known, else the words as they are. */
data class Lyrics(val lines: List<LyricLine>, val text: String?, val source: String?) {
    val synced: Boolean get() = lines.isNotEmpty()
}

/** One line of words and the moment it is sung. */
data class LyricLine(val atMs: Long, val text: String)

/** What a music search looks for. */
enum class MusicFilter(internal val params: String?) {
    All(null),
    Songs("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
    Videos("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D"),
    Albums("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D"),
    Artists("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D"),
    Playlists("EgeKAQQoAEABagoQCRAKEAUQAxAE"),
}

/** A square picture's link asked for at a good size: the service sizes them from the link's w/h. */
internal fun largeSquare(url: String): String = url.replace(Regex("""=w\d+-h\d+"""), "=w544-h544")
