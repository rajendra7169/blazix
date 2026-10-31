package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.video.Image

/** One thing in a list the app shows: a search result, a channel's upload, a related video. */
sealed interface Item {

    /** Tells items apart: the same video on two pages has the same key. */
    val key: String
        get() = when (this) {
            is Video -> "v:${id.value}"
            is Channel -> "c:$id"
            is Playlist -> "p:$id"
        }

    data class Video(
        val id: VideoId,
        val title: String,
        val channelName: String?,
        val channelId: String?,
        val lengthSeconds: Long?,
        /** How the service words the view count, such as "10,935,658 views". */
        val viewsText: String?,
        /** How long ago it was published, as the service words it, such as "7 years ago". */
        val publishedText: String?,
        val thumbnails: List<Image>,
        val isLive: Boolean,
        val isShort: Boolean,
        /** Labels the service puts on it, such as "4K" or "CC". */
        val badges: List<String>,
        /** The channel's own small round picture, where the result shows it. */
        val channelPicture: String? = null,
        /** For a premiere or a live broadcast still to come, when it starts, in seconds since 1970, where the list says. */
        val upcomingSeconds: Long? = null,
        /** The lines of its description a search shows under it, with the words searched for among them. */
        val snippet: String? = null,
    ) : Item

    data class Channel(
        val id: String,
        val name: String,
        val handle: String?,
        val subscribersText: String?,
        val description: String?,
        val thumbnails: List<Image>,
    ) : Item

    data class Playlist(
        val id: String,
        val title: String,
        val channelName: String?,
        /** Such as "17 videos". */
        val sizeText: String?,
        val thumbnails: List<Image>,
    ) : Item
}

/** One page of a list, and the key to the next page when there is one. */
data class Page(val items: List<Item>, val next: String?, val chips: List<SearchChip> = emptyList())

/** This video with its title and channel filled in, for apps that can't call copy with names. */
fun Item.Video.titled(title: String, channelName: String?, channelId: String?): Item.Video =
    copy(title = title, channelName = channelName ?: this.channelName, channelId = channelId ?: this.channelId)
