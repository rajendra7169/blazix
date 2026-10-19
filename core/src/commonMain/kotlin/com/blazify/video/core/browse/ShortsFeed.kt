package com.blazify.video.core.browse

import com.blazify.video.core.net.Recent
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Short videos in the order to show them, by id, the key to more, and how many adverts were left out. */
data class ShortsPage(val ids: List<String>, val next: String?, val adverts: Int = 0)

/**
 * The endless feed of short videos. The service builds it from one short
 * video to start at, then keeps handing out more after it.
 */
class ShortsFeed(private val api: WebApi, private val search: Search, now: () -> Long = { 0 }) {

    private val details = Recent<String, ShortDetails>(DETAILS_KEPT, KEEP_MS, now)

    /** Who made the short video [id], its title and its sound, as the service shows them over it. */
    suspend fun details(id: String): ShortDetails? = details.get(id) {
        api.call("reel/reel_item_watch") {
            putJsonObject("playerRequest") { put("videoId", id) }
            put("params", ITEM_PARAMS)
            put("disablePlayerResponse", true)
        }?.let(::readShortDetails)
    }

    /** The page of a sound, from [ShortSound.pageKey]. */
    suspend fun sound(key: String): SoundPage? = api.call("browse") { put("continuation", key) }?.let(::readSoundPage)

    /** More short videos made with a sound, after its page's [Page.next] key [next]. */
    suspend fun moreWithSound(next: String): Page? = api.call("browse") { put("continuation", next) }?.let(::collectItems)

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

/** What the service's own page sends with a short video's details. */
private const val ITEM_PARAMS = "CAUwAg%3D%3D"
private const val DETAILS_KEPT = 40
private const val KEEP_MS = 30 * 60_000L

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

internal fun readShortsPage(answer: JsonElement): ShortsPage {
    val (adverts, shorts) = answer.arr("entries").orEmpty().partition(::isAdvert)
    return ShortsPage(
        ids = shorts.mapNotNull { it.str("command", "reelWatchEndpoint", "videoId") }.distinct(),
        next = answer.str("continuationEndpoint", "continuationCommand", "token"),
        adverts = adverts.size,
    )
}

/**
 * Whether an entry of the feed is an advert rather than someone's short video. Signed in, the
 * service slips adverts in among the short videos, each marked on the entry itself: advert
 * settings on what opens it, an advert slot, or an advert part or "Sponsored" label over it.
 * The prefetched player answer some entries carry is left alone, as it has advert settings
 * for every video, adverts or not.
 */
internal fun isAdvert(entry: JsonElement): Boolean {
    val opens = entry.obj("command", "reelWatchEndpoint")
    val levels = listOfNotNull(entry as? JsonObject, entry.obj("command"), opens)
    if (levels.any { level -> level.keys.any(::isAdvertPart) }) return true
    return opens?.get("overlay")?.let(::looksSponsored) == true
}

/** The service names advert parts so: `adClientParams`, `adSlotRenderer`, `adBadge`. */
private fun isAdvertPart(key: String): Boolean = key.length > 2 && key.startsWith("ad") && key[2].isUpperCase()

private fun looksSponsored(node: JsonElement): Boolean = when (node) {
    is JsonObject -> node.any { (key, value) -> isAdvertPart(key) || looksSponsored(value) }
    is JsonArray -> node.any(::looksSponsored)
    is JsonPrimitive -> node.isString && node.content.trim().equals("Sponsored", ignoreCase = true)
}
