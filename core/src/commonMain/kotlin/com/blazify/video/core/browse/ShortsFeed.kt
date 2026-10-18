package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.str
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Short videos in the order to show them, by id, and the key to more. */
data class ShortsPage(val ids: List<String>, val next: String?)

/**
 * The endless feed of short videos. The service builds it from one short
 * video to start at, then keeps handing out more after it.
 */
class ShortsFeed(private val api: WebApi, private val search: Search) {

    /** Short videos to show after [seed], the id of a short video. */
    suspend fun after(seed: String): ShortsPage? =
        api.call("reel/reel_watch_sequence") { put("sequenceParams", sequenceParams(seed)) }?.let(::readShortsPage)

    /** The short videos after the page whose [ShortsPage.next] key is [next]. */
    suspend fun more(next: String): ShortsPage? =
        api.call("reel/reel_watch_sequence") { put("continuation", next) }?.let(::readShortsPage)

    /** Short videos about [query], to start the feed from. */
    suspend fun seeds(query: String): List<String> =
        search.first(query)?.items.orEmpty()
            .filterIsInstance<Item.Video>()
            .filter { it.isShort }
            .map { it.id.value }
}

/**
 * What the service's own page sends to start a feed: a small message holding
 * the short video to start at (field 1) and a fixed option (field 5).
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun sequenceParams(seed: String): String {
    val id = seed.encodeToByteArray()
    val message = byteArrayOf(0x0A, id.size.toByte()) + id + byteArrayOf(0x2A, 0x02, 0x18, 0x0C)
    return Base64.encode(message)
}

internal fun readShortsPage(answer: JsonElement): ShortsPage = ShortsPage(
    ids = answer.arr("entries").orEmpty()
        .mapNotNull { it.str("command", "reelWatchEndpoint", "videoId") }
        .distinct(),
    next = answer.str("continuationEndpoint", "continuationCommand", "token"),
)
