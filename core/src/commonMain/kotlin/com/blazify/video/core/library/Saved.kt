package com.blazify.video.core.library

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.ChannelSummary
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.PlaylistPage
import com.blazify.video.core.video.Image
import kotlinx.serialization.Serializable

// What the library keeps about a video, a channel or a playlist: just enough to
// show it in a list without asking the service again.

@Serializable
data class SavedVideo(
    val id: String,
    val title: String,
    val channelName: String? = null,
    val channelId: String? = null,
    val lengthSeconds: Long? = null,
    val picture: String? = null,
    val isShort: Boolean = false,
    /** Where the person stopped, in seconds. */
    val positionSeconds: Long = 0,
    /** When it was saved or last watched, in milliseconds since 1970. */
    val at: Long = 0,
) {
    /** True once it has been watched past its opening and not to the end. */
    val isUnfinished: Boolean
        get() = positionSeconds >= 10 && (lengthSeconds == null || positionSeconds < lengthSeconds * 0.95)

    /** How far along it is, from 0 to 1, or null when its length is unknown. */
    val progress: Double?
        get() = lengthSeconds?.takeIf { it > 0 }?.let { (positionSeconds.toDouble() / it).coerceIn(0.0, 1.0) }

    /** As an item for the lists that show search results and feeds. */
    fun toItem(): Item.Video? = VideoId.of(id)?.let { videoId ->
        Item.Video(
            id = videoId, title = title, channelName = channelName, channelId = channelId,
            lengthSeconds = lengthSeconds, viewsText = null, publishedText = null,
            thumbnails = listOfNotNull(picture?.let { Image(it, null, null) }),
            isLive = false, isShort = isShort, badges = emptyList(),
        )
    }

    companion object {
        fun from(video: Item.Video): SavedVideo = SavedVideo(
            id = video.id.value, title = video.title, channelName = video.channelName, channelId = video.channelId,
            lengthSeconds = video.lengthSeconds, picture = video.thumbnails.firstOrNull()?.url, isShort = video.isShort,
        )
    }
}

@Serializable
data class SavedChannel(
    val id: String,
    val name: String,
    val picture: String? = null,
    val at: Long = 0,
) {
    fun toItem(): Item.Channel = Item.Channel(
        id = id, name = name, handle = null, subscribersText = null, description = null,
        thumbnails = listOfNotNull(picture?.let { Image(it, null, null) }),
    )

    companion object {
        fun from(channel: Item.Channel): SavedChannel = SavedChannel(channel.id, channel.name, channel.thumbnails.firstOrNull()?.url)

        fun from(channel: ChannelSummary): SavedChannel = SavedChannel(channel.id, channel.name, channel.thumbnails.firstOrNull()?.url)
    }
}

/** A playlist the person made, kept on the device. Videos stay in the order they were added. */
@Serializable
data class MyPlaylist(
    val id: String,
    val name: String,
    val videos: List<SavedVideo> = emptyList(),
    val at: Long = 0,
) {
    /** The first video's picture, as the playlist's cover. */
    val picture: String? get() = videos.firstOrNull()?.picture

    fun has(videoId: String): Boolean = videos.any { it.id == videoId }
}

@Serializable
data class SavedPlaylist(
    val id: String,
    val title: String,
    val channelName: String? = null,
    val picture: String? = null,
    val sizeText: String? = null,
    val at: Long = 0,
) {
    fun toItem(): Item.Playlist = Item.Playlist(
        id = id, title = title, channelName = channelName, sizeText = sizeText,
        thumbnails = listOfNotNull(picture?.let { Image(it, null, null) }),
    )

    companion object {
        fun from(playlist: Item.Playlist): SavedPlaylist =
            SavedPlaylist(playlist.id, playlist.title, playlist.channelName, playlist.thumbnails.firstOrNull()?.url, playlist.sizeText)

        fun from(page: PlaylistPage): SavedPlaylist =
            SavedPlaylist(page.id, page.title, page.ownerName, page.cover.firstOrNull()?.url, page.sizeText)
    }
}

/** A second of a video the person marked, with a note of their own if they wrote one. */
@Serializable
data class Moment(
    val videoId: String,
    val title: String,
    val channelName: String? = null,
    val picture: String? = null,
    /** Where in the video, in milliseconds. */
    val atMs: Long,
    val note: String = "",
    /** When it was marked, in milliseconds since 1970. */
    val at: Long = 0,
) {
    /** Which moment this is: its video and its second. */
    val key: String get() = "$videoId@${atMs / 1000}"

    /** A link that opens the video at this moment, to share. */
    val link: String get() = "https://youtu.be/$videoId?t=${atMs / 1000}"
}

/** The orders a person's own playlist can be put in. */
enum class PlaylistOrder(val title: String) {
    OldestAdded("Oldest added first"),
    NewestAdded("Newest added first"),
    ByTitle("By title"),
    Shortest("Shortest first"),
    Longest("Longest first"),
}

/** A group of the channels a person follows, such as News or Music, shown as a chip on the subscriptions feed. */
@Serializable
data class ChannelGroup(
    val id: String,
    val name: String,
    val channelIds: List<String> = emptyList(),
    /** When it was made or last changed, in milliseconds since 1970. */
    val at: Long = 0,
)

/**
 * A sound of short videos the person saved: its name and picture to list it by, the key to its page,
 * and the short video it was found on, to find the page again should the key stop working.
 */
@Serializable
data class SavedSound(
    val key: String,
    val title: String,
    val artist: String? = null,
    val picture: String? = null,
    val fromShort: String,
    val at: Long = 0,
)
