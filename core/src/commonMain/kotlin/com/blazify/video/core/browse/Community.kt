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

/** What viewers say a whole video is, rather than a part of it: its key with the community project, and the label it shows under the video's title. */
enum class WholeVideo(val key: String, val label: String) {
    Sponsored("sponsor", "Sponsored video"),
    ExclusiveAccess("exclusive_access", "Exclusive access"),
    SelfPromotion("selfpromo", "Self promotion"),
    ;

    companion object {
        /** The label with [key], or null for one this app doesn't show. */
        fun of(key: String): WholeVideo? = entries.firstOrNull { it.key == key }
    }
}

/** The parts of a video viewers marked, in order, and what they say the whole video is. */
data class Marks(val parts: List<Segment>, val whole: List<WholeVideo>)

/** The parts of [parts] to skip or offer as they play: none shorter than [shortestSeconds], and never the highlight, which is a moment to jump to. */
fun skippableParts(parts: List<Segment>, shortestSeconds: Int): List<Segment> =
    parts.filter { it.category != HIGHLIGHT && it.endMs - it.startMs >= shortestSeconds * 1000L }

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
    suspend fun segments(videoId: String, categories: List<String>): List<Segment> = marks(videoId, categories).parts

    /**
     * The marked parts of [videoId] in [categories], such as "sponsor", and what viewers say the whole video
     * is, whichever kinds are skipped: the whole-video labels are asked for with the parts, in one request.
     * Empty when there are none.
     */
    suspend fun marks(videoId: String, categories: List<String>): Marks =
        getJson("https://sponsor.ajay.app/api/skipSegments") {
            parameter("videoID", videoId)
            parameter("categories", (categories + WholeVideo.entries.map { it.key }).distinct().joinToString(",", "[", "]") { "\"$it\"" })
            parameter("actionTypes", ACTIONS.joinToString(",", "[", "]") { "\"$it\"" })
        }?.let { readMarks(it, categories.toSet()) } ?: Marks(emptyList(), emptyList())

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

/** What the community project is asked for: parts to skip, parts it would mute, the highlight, and labels for whole videos. */
private val ACTIONS = listOf("skip", "mute", "poi", "full")

internal fun readSegments(answer: JsonElement): List<Segment> = readMarks(answer).parts

/**
 * The parts in the project's [answer], in order, of the kinds in [partsOf] or of every kind when null, and
 * the labels it gives the whole video, each once, in the order the app names them.
 */
internal fun readMarks(answer: JsonElement, partsOf: Set<String>? = null): Marks {
    val parts = mutableListOf<Segment>()
    val whole = mutableSetOf<WholeVideo>()
    (answer as? JsonArray).orEmpty().forEach { entry ->
        val node = entry as? JsonObject ?: return@forEach
        val category = node["category"]?.jsonPrimitive?.content.orEmpty()
        if ((node["actionType"] as? JsonPrimitive)?.content == "full") {
            WholeVideo.of(category)?.let { whole += it }
            return@forEach
        }
        if (partsOf != null && category !in partsOf) return@forEach
        val range = runCatching { node["segment"]!!.jsonArray }.getOrNull() ?: return@forEach
        val start = range.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@forEach
        val end = range.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@forEach
        parts += Segment((start * 1000).toLong(), (end * 1000).toLong(), category)
    }
    return Marks(parts.sortedBy { it.startMs }, WholeVideo.entries.filter { it in whole })
}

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
