package com.blazify.video.core.home

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.browse.Topics
import com.blazify.video.core.browse.VideoPages
import com.blazify.video.core.library.LibraryState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** One shelf on Home. [reason] is the small line over the title saying why it is there. */
data class HomeShelf(val reason: String, val title: String, val items: List<Item>)

/**
 * Builds Home without an account. The service shows a signed-out visitor an
 * empty page, so Home is made here from what the person did on this device:
 * videos like the ones they watched last, new uploads from the channels they
 * follow, and what is on the topic pages today. Someone who has done nothing
 * yet still gets a full page from the topics.
 */
class HomeFeed internal constructor(
    private val videos: VideoPages,
    private val playlists: Playlists,
    private val topics: Topics,
) {

    /** The shelves for [library], in the order to show them. Shelves that fail to load are left out. */
    suspend fun build(library: LibraryState): List<HomeShelf> = coroutineScope {
        val recent = library.history.filter { !it.isShort }.distinctBy { it.channelId ?: it.id }.take(2)
        val because = recent.map { watched ->
            async {
                val related = VideoId.of(watched.id)?.let { videos.get(it) }?.related?.items.orEmpty()
                    .filterIsInstance<Item.Video>()
                    .filter { !it.isShort && it.id.value != watched.id }
                    .take(SHELF_SIZE)
                related.takeIf { it.isNotEmpty() }?.let { HomeShelf("Because you watched", watched.title, it) }
            }
        }
        val uploads = library.subscriptions.take(FOLLOWED_CHANNELS).map { channel ->
            async { uploadsPlaylist(channel.id)?.let { playlists.get(it) }?.items?.items.orEmpty().filterIsInstance<Item.Video>().take(3) }
        }
        val topical = HOME_TOPICS.map { topic ->
            async { topics.get(topic)?.firstOrNull()?.let { HomeShelf(topic.title, it.title, it.items.take(SHELF_SIZE)) } }
        }

        val followed = roundRobin(uploads.awaitAll()).filter { !it.isShort }.take(SHELF_SIZE)
        listOfNotNull(
            because.getOrNull(0)?.await(),
            followed.takeIf { it.isNotEmpty() }?.let { HomeShelf("Your subscriptions", "New from channels you follow", it) },
        ) + because.drop(1).awaitAll().filterNotNull() + topical.awaitAll().filterNotNull()
    }

    private companion object {
        const val SHELF_SIZE = 8
        const val FOLLOWED_CHANNELS = 8
        val HOME_TOPICS = listOf(Topic.Music, Topic.News, Topic.Learning, Topic.Sports, Topic.Live)
    }
}

/** A channel's uploads are a playlist whose id is the channel's with "UU" in place of "UC". */
internal fun uploadsPlaylist(channelId: String): String? =
    channelId.takeIf { it.startsWith("UC") }?.let { "UU" + it.removePrefix("UC") }

/** The first of every list, then the second of every list, and so on, so no one channel fills the shelf. */
internal fun <T> roundRobin(lists: List<List<T>>): List<T> =
    (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
