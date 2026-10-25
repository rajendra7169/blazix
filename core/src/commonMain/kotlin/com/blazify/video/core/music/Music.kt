package com.blazify.video.core.music

import com.blazify.video.core.net.Http
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.net.find
import com.blazify.video.core.net.arr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

/**
 * The music side of the service: its home shelves, charts, moods and genres,
 * albums, artists and playlists, a music search, endless radio after any song,
 * and the words to songs, timed when they can be.
 */
class Music internal constructor(private val api: MusicApi, http: Http) {

    private val synced = SyncedLyrics(http)

    /** The music home: new releases, quick picks, mixes and charts, a page at a time. */
    suspend fun home(): MusicPage? = page { put("browseId", "FEmusic_home") }

    /** The page after the one whose [MusicPage.next] key is [next]. */
    suspend fun more(next: String): MusicPage? = page { put("continuation", next) }

    /** The charts: top songs, videos and artists. */
    suspend fun charts(): MusicPage? = page { put("browseId", "FEmusic_charts") }

    /** New albums and singles. */
    suspend fun latestReleases(): MusicPage? = page { put("browseId", "FEmusic_new_releases_albums") }

    /** Every mood and genre there is, for the chips and tiles. */
    suspend fun moods(): MoodGroups? = api.call("browse") { put("browseId", "FEmusic_moods_and_genres") }?.let(::readMoods)

    /** The playlists for one [mood] or genre. */
    suspend fun mood(mood: Mood): MusicPage? = page {
        put("browseId", mood.browseId)
        mood.params?.let { put("params", it) }
    }

    /** Whatever a shelf's "More" opens, by its page id. */
    suspend fun shelf(browseId: String): MusicPage? = page { put("browseId", browseId) }

    /** Songs, videos, albums, artists or playlists for [query], or the best of each with [MusicFilter.All]. */
    suspend fun search(query: String, filter: MusicFilter = MusicFilter.All): MusicPage? =
        api.call("search") {
            put("query", query)
            filter.params?.let { put("params", it) }
        }?.let { MusicPage(readShelves(it), readNext(it)) }

    suspend fun album(id: String): AlbumPage? = api.call("browse") { put("browseId", id) }?.let { readAlbum(id, it) }

    suspend fun artist(id: String): ArtistPage? = api.call("browse") { put("browseId", id) }?.let { readArtist(id, it) }

    suspend fun playlist(id: String): MusicPlaylistPage? = api.call("browse") { put("browseId", "VL$id") }?.let { readPlaylist(id, it) }

    /** More of a playlist's songs, after those its [MusicPlaylistPage.next] or [MusicSongs.next] key followed. */
    suspend fun playlistMore(next: String): MusicSongs? = api.call("browse") { put("continuation", next) }?.let(::readPlaylistMore)

    /**
     * What plays after the song [videoId]: songs like it, endlessly, from the
     * playlist [playlistId] when one is given, else the song's own radio.
     */
    suspend fun radio(videoId: String, playlistId: String? = null): Radio? =
        api.call("next") {
            put("videoId", videoId)
            put("playlistId", playlistId ?: "RDAMVM$videoId")
            put("isAudioOnly", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }?.let(::readRadio)

    /** More of a radio, after the songs its [Radio.next] key followed. */
    suspend fun moreRadio(next: String): Radio? =
        api.call("next") {
            put("continuation", next)
            put("isAudioOnly", true)
        }?.let(::readRadio)

    /**
     * The words of the song [videoId]: lines timed to the music when they are
     * known, else the service's own words as they are, else null.
     */
    suspend fun lyrics(videoId: String, title: String, artist: String, album: String? = null, seconds: Long? = null): Lyrics? {
        synced.find(title, artist, album, seconds)?.takeIf { it.synced }?.let { return it }
        val lyricsId = radio(videoId)?.lyricsId ?: return synced.find(title, artist, album, seconds)
        val answer = api.call("browse") { put("browseId", lyricsId) } ?: return null
        val shelf = answer.find("musicDescriptionShelfRenderer") ?: return null
        val text = shelf.obj("description").text() ?: return null
        return Lyrics(emptyList(), text, shelf.obj("footer").text())
    }

    private suspend fun page(fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): MusicPage? =
        api.call("browse", fields)?.let { MusicPage(readShelves(it), readNext(it)) }

    private fun readRadio(root: JsonObject): Radio {
        val panel = root.find("playlistPanelRenderer")
        val songs = panel.arr("contents").orEmpty().mapNotNull { entry ->
            (entry.obj("playlistPanelVideoRenderer") ?: entry.obj("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer"))?.let(::readQueueSong)
        }
        // Read the tabs by what they open, never by where they sit: the service moves them.
        val tabs = root.find("watchNextTabbedResultsRenderer").arr("tabs").orEmpty().mapNotNull { it.obj("tabRenderer", "endpoint", "browseEndpoint").str("browseId") }
        return Radio(
            songs = songs,
            lyricsId = tabs.firstOrNull { it.startsWith("MPLY") },
            relatedId = tabs.firstOrNull { it.startsWith("MPTR") },
            next = readNext(panel),
        )
    }
}
