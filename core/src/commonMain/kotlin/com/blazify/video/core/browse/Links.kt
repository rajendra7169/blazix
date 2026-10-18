package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.video.Image

/**
 * What a link to one of the service's own pages points at: a video, with the
 * moment it asks to start from, a playlist, or a channel. Read from links as
 * they are shared in from other apps, pasted, or written in descriptions.
 */
sealed interface Link {
    /** A video, which a player can open at once; [startSeconds] when the link names a moment. */
    data class Video(val video: Item.Video, val startSeconds: Long?) : Link

    data class Playlist(val id: String) : Link

    data class Channel(val id: String) : Link

    companion object {
        /** What [text] links to, or null when it isn't a link to one of these. */
        fun of(text: String): Link? {
            val link = text.trim()
            val list = Regex("""[?&]list=([\w-]+)""").find(link)?.groupValues?.get(1)
            val id = VideoId.fromLink(link)
            if (id == null) {
                list?.let { return Playlist(it) }
                Regex("""/channel/(UC[\w-]{22})""").find(link)?.groupValues?.get(1)?.let { return Channel(it) }
                // A handle or an old channel address: opened by name, and the channel page asks the service whose it is.
                Regex("""youtube\.com/(@[\w.\-]+|c/[\w.\-]+|user/[\w.\-]+)""").find(link)?.groupValues?.get(1)?.let { return Channel(it) }
                Regex("""^(@[\w.\-]+)$""").find(link)?.groupValues?.get(1)?.let { return Channel(it) }
                return null
            }
            val picture = listOf(Image("https://i.ytimg.com/vi/${id.value}/hqdefault.jpg", null, null))
            val video = Item.Video(id, "", null, null, null, null, null, picture, isLive = false, isShort = "/shorts/" in link, badges = emptyList())
            return Video(video, startSeconds(link))
        }

        /** Where a link asks to start, in seconds, from t=90, t=1m30s or start=90, or null. */
        internal fun startSeconds(link: String): Long? {
            val value = Regex("""[?&#](?:t|start)=([\dhms]+)""").find(link)?.groupValues?.get(1) ?: return null
            value.toLongOrNull()?.let { return it }
            val parts = Regex("""(\d+)([hms])""").findAll(value).toList()
            if (parts.isEmpty()) return null
            return parts.sumOf { part ->
                val number = part.groupValues[1].toLong()
                when (part.groupValues[2]) {
                    "h" -> number * 3600
                    "m" -> number * 60
                    else -> number
                }
            }
        }
    }
}

/** What [text] links to, or null, for apps that can't reach a companion's functions. */
fun linkTo(text: String): Link? = Link.of(text)
