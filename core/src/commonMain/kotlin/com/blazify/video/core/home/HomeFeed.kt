package com.blazify.video.core.home

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.net.arr
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.browse.Topics
import com.blazify.video.core.browse.VideoPages
import com.blazify.video.core.browse.collectItems
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.put
import com.blazify.video.core.library.LibraryState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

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
    private val api: WebApi,
    private val signedIn: () -> Boolean,
    private val random: Random = Random.Default,
) {

    /**
     * The shelves for [library], in the order to show them. Someone signed in
     * gets their own recommendations and subscriptions first. Shelves that
     * fail to load are left out.
     */
    suspend fun build(library: LibraryState): List<HomeShelf> = coroutineScope {
        val account = if (signedIn()) {
            listOf(
                async { accountShelf("FEwhat_to_watch", "Your YouTube", "Recommended for you") },
                async { accountShelf("FEsubscriptions", "Your YouTube", "Latest from your subscriptions") },
            )
        } else {
            emptyList()
        }
        // Two of the last dozen videos, not always the last two, so Home is different each time.
        val recent = library.history.filter { !it.isShort && it.title.isNotBlank() }.distinctBy { it.channelId ?: it.id }.take(RECENT_POOL).shuffled(random).take(2)
        val because = recent.map { watched ->
            async {
                val related = VideoId.of(watched.id)?.let { videos.get(it) }?.related?.items.orEmpty()
                    .filterIsInstance<Item.Video>()
                    .filter { !it.isShort && it.id.value != watched.id }
                    .take(SHELF_SIZE)
                related.takeIf { it.isNotEmpty() }?.let { HomeShelf("Because you watched", watched.title, it) }
            }
        }
        val uploads = library.subscriptions.shuffled(random).take(FOLLOWED_CHANNELS).map { channel ->
            async { uploadsPlaylist(channel.id)?.let { playlists.get(it) }?.items?.items.orEmpty().filterIsInstance<Item.Video>().take(3) }
        }
        // Each topic gives one of its first shelves, a different one from visit to visit, in a shuffled order.
        val topical = HOME_TOPICS.shuffled(random).map { topic ->
            async {
                topics.get(topic)?.take(TOPIC_POOL)?.randomOrNull(random)?.let { HomeShelf(topic.title, it.title, it.items.shuffled(random).take(SHELF_SIZE)) }
            }
        }

        val followed = roundRobin(uploads.awaitAll()).filter { !it.isShort }.take(SHELF_SIZE)
        account.awaitAll().filterNotNull() + listOfNotNull(
            because.getOrNull(0)?.await(),
            followed.takeIf { it.isNotEmpty() }?.let { HomeShelf("Your subscriptions", "New from channels you follow", it) },
        ) + because.drop(1).awaitAll().filterNotNull() + topical.awaitAll().filterNotNull()
    }

    /**
     * A few videos picked for the person, for the top of Explore: the service's own picks for someone
     * signed in, then videos like the ones they watched lately, taken in turn so no one video fills the
     * list, leaving out short videos and what they have already watched. Someone who has watched nothing
     * yet gets the first videos from the topic pages.
     */
    suspend fun picks(library: LibraryState, count: Int = PICKS): List<Item.Video> = coroutineScope {
        val account = if (signedIn()) async { browsePage("FEwhat_to_watch")?.items.orEmpty().filterIsInstance<Item.Video>() } else null
        val recent = library.history.filter { !it.isShort && it.title.isNotBlank() }.distinctBy { it.channelId ?: it.id }.take(PICK_SOURCES)
        val related = recent.map { seen ->
            async { VideoId.of(seen.id)?.let { videos.get(it) }?.related?.items.orEmpty().filterIsInstance<Item.Video>() }
        }
        val watched = library.history.mapTo(HashSet()) { it.id }
        val fitting = { video: Item.Video -> !video.isShort && video.id.value !in watched }
        val liked = (account?.await().orEmpty() + roundRobin(related.awaitAll())).filter(fitting).distinctBy { it.id }
        if (liked.size >= count) return@coroutineScope liked.take(count)
        val topical = HOME_TOPICS.map { topic ->
            async { topics.get(topic)?.firstOrNull()?.items.orEmpty().filterIsInstance<Item.Video>() }
        }
        (liked + roundRobin(topical.awaitAll()).filter(fitting)).distinctBy { it.id }.take(count)
    }

    /**
     * The signed-in person's own home feed, the same one the service's app
     * shows them, a page at a time. Null when no one is signed in or the
     * service didn't answer.
     */
    suspend fun recommended(): Page? = if (signedIn()) browsePage("FEwhat_to_watch") else null

    /** The latest from the signed-in person's subscriptions, a page at a time. */
    suspend fun subscriptions(): Page? = if (signedIn()) browsePage("FEsubscriptions") else null

    /** The page after the one whose [Page.next] key is [next], for either feed. */
    suspend fun more(next: String): Page? =
        api.call("browse") { put("continuation", next) }?.let { collectItems(it.arr("onResponseReceivedActions")) }

    private suspend fun browsePage(id: String): Page? = api.call("browse") { put("browseId", id) }?.let { collectItems(it) }

    /** A feed only the signed-in person has, as one shelf. */
    private suspend fun accountShelf(browseId: String, reason: String, title: String): HomeShelf? =
        api.call("browse") { put("browseId", browseId) }
            ?.let { collectItems(it).items.filterIsInstance<Item.Video>() }
            ?.takeIf { it.isNotEmpty() }
            ?.let { HomeShelf(reason, title, it) }

    private companion object {
        const val SHELF_SIZE = 8
        const val RECENT_POOL = 12
        const val TOPIC_POOL = 3
        const val FOLLOWED_CHANNELS = 8
        const val PICKS = 7
        const val PICK_SOURCES = 4
        val HOME_TOPICS = listOf(Topic.Music, Topic.News, Topic.Learning, Topic.Sports, Topic.Live)
    }
}

/** A channel's uploads are a playlist whose id is the channel's with "UU" in place of "UC". */
internal fun uploadsPlaylist(channelId: String): String? =
    channelId.takeIf { it.startsWith("UC") }?.let { "UU" + it.removePrefix("UC") }

/** The first of every list, then the second of every list, and so on, so no one channel fills the shelf. */
internal fun <T> roundRobin(lists: List<List<T>>): List<T> =
    (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
