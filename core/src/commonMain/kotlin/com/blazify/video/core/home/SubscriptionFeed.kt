package com.blazify.video.core.home

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.compactCount
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.Recent
import com.blazify.video.core.net.Trouble
import com.blazify.video.core.video.Image
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * What the channels a person follows on this device have put out lately,
 * newest first, with no account: each channel's own news feed gives what is new
 * and exactly when, and its uploads give each video's length. A channel is read
 * again at most every few minutes, a few channels at a time.
 */
class SubscriptionFeed internal constructor(private val http: Http, private val playlists: Playlists, private val now: () -> Long) {

    private val news = Recent<String, List<Dated>>(CHANNELS_KEPT, KEEP_MS, now)

    /** One video and when it came out, in milliseconds. */
    internal data class Dated(val video: Item.Video, val at: Long)

    /** The newest videos of every channel in [channels], newest first; short videos only when [shorts]. */
    suspend fun latest(channels: List<SavedChannel>, shorts: Boolean = true): List<Item.Video> = coroutineScope {
        val gate = Semaphore(PARALLEL)
        val moment = now()
        channels.distinctBy { it.id }
            .map { channel -> async { gate.withPermit { news.get(channel.id) { read(channel) } }.orEmpty() } }
            .awaitAll()
            .flatten()
            .filter { shorts || !it.video.isShort }
            .sortedByDescending { it.at }
            .map { it.video.copy(publishedText = ago(it.at, moment)) }
    }

    /**
     * What [channels] put out after [since], in milliseconds, newest first, each with the moment it
     * came out; short videos only when [shorts]. Read from the channels' news feeds alone, fresh,
     * which is quick: lengths are left out. For telling the person about new videos.
     */
    suspend fun uploadsSince(channels: List<SavedChannel>, since: Long, shorts: Boolean): List<Pair<Item.Video, Long>> = coroutineScope {
        val gate = Semaphore(PARALLEL)
        channels.distinctBy { it.id }
            .map { channel -> async { gate.withPermit { newsOf(channel) }.orEmpty() } }
            .awaitAll()
            .flatten()
            .filter { it.at > since && (shorts || !it.video.isShort) }
            .sortedByDescending { it.at }
            .map { it.video to it.at }
    }

    private suspend fun read(channel: SavedChannel): List<Dated>? = coroutineScope {
        val lengths = async {
            uploadsPlaylist(channel.id)?.let { playlists.get(it) }?.items?.items.orEmpty()
                .filterIsInstance<Item.Video>()
                .associate { it.id to it.lengthSeconds }
        }
        val fresh = newsOf(channel) ?: return@coroutineScope null
        val known = lengths.await()
        fresh.map { dated -> known[dated.video.id]?.let { dated.copy(video = dated.video.copy(lengthSeconds = it)) } ?: dated }
    }

    /** The channel's news feed: its latest uploads, each with the moment it came out. */
    @OptIn(ExperimentalTime::class)
    private suspend fun newsOf(channel: SavedChannel): List<Dated>? {
        val text = try {
            val response = http.client.get("https://www.youtube.com/feeds/videos.xml?channel_id=${channel.id}") {
                header(HttpHeaders.UserAgent, AGENT)
            }
            if (!response.status.isSuccess()) {
                Trouble.note("subscriptions: ${channel.name}'s feed answered ${response.status.value}")
                return null
            }
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Trouble.note("subscriptions: ${e::class.simpleName}: ${e.message?.take(120)}")
            return null
        }
        return ENTRY.findAll(text).mapNotNull { match ->
            val entry = match.value
            val id = tag(entry, "yt:videoId")?.let(VideoId::of) ?: return@mapNotNull null
            val at = tag(entry, "published")?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() } ?: return@mapNotNull null
            val views = Regex("""<media:statistics views="(\d+)"""").find(entry)?.groupValues?.get(1)?.toLongOrNull()
            val video = Item.Video(
                id = id,
                title = unescape(tag(entry, "title").orEmpty()),
                channelName = channel.name,
                channelId = channel.id,
                lengthSeconds = null,
                viewsText = views?.let { "${compactCount(it)} views" },
                publishedText = null,
                thumbnails = listOf(Image("https://i.ytimg.com/vi/${id.value}/hqdefault.jpg", 480, 360)),
                isLive = false,
                isShort = "/shorts/" in entry,
                badges = emptyList(),
                channelPicture = channel.picture,
            )
            Dated(video, at)
        }.toList()
    }

    private companion object {
        const val PARALLEL = 8
        const val CHANNELS_KEPT = 400
        const val KEEP_MS = 10 * 60_000L
        const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val ENTRY = Regex("""<entry>[\s\S]*?</entry>""")
    }
}

private fun tag(entry: String, name: String): String? = Regex("<$name>([\\s\\S]*?)</$name>").find(entry)?.groupValues?.get(1)?.trim()

private fun unescape(text: String) = text
    .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

/** How long ago [at] was, the way the service words it, such as "3 days ago". */
internal fun ago(at: Long, now: Long): String {
    val minutes = ((now - at) / 60_000).coerceAtLeast(0)
    fun words(count: Long, unit: String) = "$count $unit${if (count == 1L) "" else "s"} ago"
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> words(minutes, "minute")
        minutes < 60 * 24 -> words(minutes / 60, "hour")
        minutes < 60 * 24 * 7 -> words(minutes / (60 * 24), "day")
        minutes < 60 * 24 * 30 -> words(minutes / (60 * 24 * 7), "week")
        minutes < 60 * 24 * 365 -> words(minutes / (60 * 24 * 30), "month")
        else -> words(minutes / (60 * 24 * 365), "year")
    }
}
