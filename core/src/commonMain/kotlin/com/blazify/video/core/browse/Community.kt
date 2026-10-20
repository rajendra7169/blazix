package com.blazify.video.core.browse

import com.blazify.video.core.net.Http
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** How many liked and disliked a video, as estimated by the open Return YouTube Dislike project. */
data class Votes(val likes: Long, val dislikes: Long)

/** A part of a video that viewers marked on the open SponsorBlock project, such as a sponsor read. */
data class Segment(val startMs: Long, val endMs: Long, val category: String)

/** The kind viewers give the best part of a video, a moment to jump to rather than a part to skip. */
const val HIGHLIGHT = "poi_highlight"

/** A kind of part viewers mark to skip: its key with the community project, and how to name it to people. */
enum class SkipKind(val key: String, val title: String, val help: String, val skipped: String) {
    Sponsor("sponsor", "Sponsors", "Paid promotions and paid referrals", "a sponsor"),
    SelfPromotion("selfpromo", "Self promotion", "The creator's own merch, donations or shout-outs", "a self promotion"),
    Interaction("interaction", "Reminders to interact", "Asking you to like, subscribe or follow", "a reminder to subscribe"),
    Intro("intro", "Intros", "Intro animations, and pauses with nothing in them", "the intro"),
    Outro("outro", "Endings", "End cards, credits and outros", "the ending"),
    Preview("preview", "Previews and recaps", "What is coming up, or what happened before", "a preview"),
    Hook("hook", "Hooks", "Teasers at the start that show what is coming", "a hook"),
    Filler("filler", "Tangents and filler", "Asides and jokes not needed to follow the video", "a tangent"),
    OffTopic("music_offtopic", "Talking in music videos", "The parts of a music video that aren't music", "a part without music"),
    ;

    companion object {
        /** The kind with [key], or null for one this app doesn't know. */
        fun of(key: String): SkipKind? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Help from open community projects: dislike counts, which the service no
 * longer shows, and the parts of videos viewers marked to skip. Both are
 * optional and can be turned off in Settings.
 */
class Community(private val http: Http) {

    suspend fun votes(videoId: String): Votes? =
        getJson("https://returnyoutubedislikeapi.com/votes") { parameter("videoId", videoId) }?.let(::readVotes)

    /** The marked parts of [videoId] in [categories], such as "sponsor"; empty when there are none. */
    suspend fun segments(videoId: String, categories: List<String>): List<Segment> =
        getJson("https://sponsor.ajay.app/api/skipSegments") {
            parameter("videoID", videoId)
            parameter("categories", categories.joinToString(",", "[", "]") { "\"$it\"" })
        }?.let(::readSegments).orEmpty()

    private suspend fun getJson(url: String, query: io.ktor.client.request.HttpRequestBuilder.() -> Unit): JsonElement? =
        try {
            val response = http.client.get(url, query)
            if (response.status.isSuccess()) Json.parseToJsonElement(response.bodyAsText()) else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}

internal fun readVotes(answer: JsonElement): Votes? {
    val node = answer as? JsonObject ?: return null
    val likes = (node["likes"] as? JsonPrimitive)?.longOrNull ?: return null
    val dislikes = (node["dislikes"] as? JsonPrimitive)?.longOrNull ?: return null
    return Votes(likes, dislikes)
}

internal fun readSegments(answer: JsonElement): List<Segment> =
    (answer as? JsonArray).orEmpty().mapNotNull { entry ->
        val node = entry as? JsonObject ?: return@mapNotNull null
        val range = runCatching { node["segment"]!!.jsonArray }.getOrNull() ?: return@mapNotNull null
        val start = range.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
        val end = range.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
        Segment((start * 1000).toLong(), (end * 1000).toLong(), node["category"]?.jsonPrimitive?.content.orEmpty())
    }.sortedBy { it.startMs }

/** 1234 as "1.2K", 3400000 as "3.4M", the way the service writes counts. */
fun compactCount(count: Long): String = when {
    count >= 1_000_000_000 -> shortened(count, 1_000_000_000) + "B"
    count >= 1_000_000 -> shortened(count, 1_000_000) + "M"
    count >= 1_000 -> shortened(count, 1_000) + "K"
    else -> count.toString()
}

private fun shortened(count: Long, unit: Long): String {
    val tenths = count * 10 / unit
    return if (tenths >= 100 || tenths % 10 == 0L) (tenths / 10).toString() else "${tenths / 10}.${tenths % 10}"
}
