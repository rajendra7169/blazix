package com.blazify.video.core.account

import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.collectItems
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What the signed-in person keeps on the service, brought to the device. */
data class AccountLibrary(
    val subscriptions: List<Item.Channel>,
    val liked: List<Item.Video>,
    val watchLater: List<Item.Video>,
    val history: List<Item.Video>,
    val playlists: List<Item.Playlist>,
    /** How far into each video of the history the person got, in percent, by video id, where the service says. */
    val watchedPercent: Map<String, Int> = emptyMap(),
)

/**
 * The signed-in person's own actions, sent to the service so their account
 * stays the same everywhere: likes, subscriptions and Watch later, and their
 * library read back. Each returns false when the service didn't take it.
 */
class AccountActions internal constructor(private val api: WebApi, private val playlists: Playlists) {

    suspend fun like(videoId: String): Boolean = rate("like/like", videoId)

    suspend fun dislike(videoId: String): Boolean = rate("like/dislike", videoId)

    /** Takes back a like or a dislike. */
    suspend fun unrate(videoId: String): Boolean = rate("like/removelike", videoId)

    suspend fun subscribe(channelId: String): Boolean = subscription("subscription/subscribe", channelId, "EgIIAhgA")

    suspend fun unsubscribe(channelId: String): Boolean = subscription("subscription/unsubscribe", channelId, "CgIIAhgA")

    suspend fun addToWatchLater(videoId: String): Boolean = api.call("browse/edit_playlist") {
        put("playlistId", "WL")
        putJsonArray("actions") {
            addJsonObject {
                put("addedVideoId", videoId)
                put("action", "ACTION_ADD_VIDEO")
            }
        }
    } != null

    suspend fun removeFromWatchLater(videoId: String): Boolean = api.call("browse/edit_playlist") {
        put("playlistId", "WL")
        putJsonArray("actions") {
            addJsonObject {
                put("removedVideoId", videoId)
                put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID")
            }
        }
    } != null

    /**
     * Only what the person watched, with how far into each, for the frequent look at the account: one
     * request, so what another device played shows here soon after. Null when the service didn't answer.
     */
    suspend fun history(): AccountLibrary? {
        val answer = api.call("browse") { put("browseId", "FEhistory") } ?: return null
        noteHistory(answer)
        return AccountLibrary(
            subscriptions = emptyList(),
            liked = emptyList(),
            watchLater = emptyList(),
            history = collectItems(answer).items.filterIsInstance<Item.Video>(),
            playlists = emptyList(),
            watchedPercent = readWatchedPercent(answer),
        )
    }

    /** Everything the person keeps on the service, or null when the service didn't answer at all. */
    suspend fun library(): AccountLibrary? {
        val subscriptions = browse("FEchannels")
        val historyAnswer = api.call("browse") { put("browseId", "FEhistory") }
        historyAnswer?.let(::noteHistory)
        val history = historyAnswer?.let(::collectItems)
        val lists = browse("FEplaylist_aggregation") ?: browse("FElibrary")
        if (subscriptions == null && history == null && lists == null) return null
        return AccountLibrary(
            subscriptions = subscriptions?.items.orEmpty().filterIsInstance<Item.Channel>(),
            liked = playlists.get("LL")?.items?.items.orEmpty().filterIsInstance<Item.Video>(),
            watchLater = playlists.get("WL")?.items?.items.orEmpty().filterIsInstance<Item.Video>(),
            history = history?.items.orEmpty().filterIsInstance<Item.Video>(),
            playlists = lists?.items.orEmpty().filterIsInstance<Item.Playlist>().filter { it.id != "LL" && it.id != "WL" },
            watchedPercent = historyAnswer?.let(::readWatchedPercent).orEmpty(),
        )
    }

    private suspend fun browse(id: String): Page? = api.call("browse") { put("browseId", id) }?.let { collectItems(it) }

    private suspend fun rate(endpoint: String, videoId: String): Boolean =
        noted(endpoint, api.call(endpoint) { putJsonObject("target") { put("videoId", videoId) } } != null)

    private suspend fun subscription(endpoint: String, channelId: String, params: String): Boolean =
        noted(endpoint, api.call(endpoint) {
            putJsonArray("channelIds") { add(channelId) }
            put("params", params)
        } != null)

    /** Notes an action on the account that didn't go through, for the problem report. */
    private fun noted(endpoint: String, done: Boolean): Boolean {
        if (!done) Diagnostics.warn("account", "$endpoint didn't go through")
        return done
    }
}

/**
 * How far into each video of a history page the person got, by video id: the red bar the service
 * draws under a picture, in either of the shapes it uses.
 */
internal fun readWatchedPercent(answer: JsonElement): Map<String, Int> {
    val found = LinkedHashMap<String, Int>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> {
                val item = WATCHED_SHAPES.firstNotNullOfOrNull { node.obj(it) }
                if (item != null) {
                    val id = item.str("videoId") ?: item.str("contentId")
                    val percent = ((item.find("percentDurationWatched") ?: item.find("startPercent")) as? JsonPrimitive)?.doubleOrNull?.toInt()
                    if (id != null && percent != null && percent > 0 && id !in found) found[id] = percent.coerceAtMost(100)
                    return
                }
                node.values.forEach(::walk)
            }
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(answer)
    return found
}

private val WATCHED_SHAPES = listOf("videoRenderer", "lockupViewModel", "compactVideoRenderer", "gridVideoRenderer", "reelItemRenderer", "shortsLockupViewModel")

/**
 * Notes for the problem report how much the account's history page held, and when it held no videos,
 * the names of the parts it was made of (never their words), so a new layout can be read.
 */
private fun noteHistory(answer: JsonElement) {
    val found = collectItems(answer).items.filterIsInstance<Item.Video>()
    if (found.isNotEmpty()) {
        val watched = readWatchedPercent(answer)
        // The newest few, by id, with how far in each is, to tell whether a viewing elsewhere came through.
        val newest = found.take(NEWEST_NOTED).joinToString(", ") { video -> "${video.id.value} ${watched[video.id.value]?.let { "$it%" } ?: "-"} of ${video.lengthSeconds ?: "?"} s" }
        Diagnostics.info("account", "history page: ${found.size} videos, ${watched.size} with how far they were watched; newest: $newest")
        return
    }
    val parts = LinkedHashSet<String>()
    fun walk(node: JsonElement?, depth: Int) {
        if (depth > PART_DEPTH || parts.size > PART_COUNT) return
        when (node) {
            is JsonObject -> node.forEach { (key, value) ->
                if (key.endsWith("Renderer") || key.endsWith("ViewModel") || key.endsWith("Model")) parts += key
                walk(value, depth + 1)
            }
            is JsonArray -> node.forEach { walk(it, depth + 1) }
            else -> Unit
        }
    }
    walk(answer, 0)
    Diagnostics.warn("account", "history page held no videos; its parts: ${parts.joinToString(", ")}")
}

private const val NEWEST_NOTED = 3
private const val PART_DEPTH = 40
private const val PART_COUNT = 60
