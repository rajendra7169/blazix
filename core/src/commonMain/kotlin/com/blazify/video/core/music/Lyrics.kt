package com.blazify.video.core.music

import com.blazify.video.core.net.Http
import com.blazify.video.core.net.Trouble
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs

/**
 * Words that light up in time, from LRCLIB, a free open library of song lyrics
 * that asks no account or key. A song it doesn't know comes back null, and the
 * service's own plain words are used instead.
 */
internal class SyncedLyrics(private val http: Http) {

    suspend fun find(title: String, artist: String, album: String?, seconds: Long?): Lyrics? {
        val name = cleanTitle(title)
        exact(name, artist, album, seconds)?.let { return it }
        return search(name, artist, seconds)
    }

    private suspend fun exact(title: String, artist: String, album: String?, seconds: Long?): Lyrics? {
        val answer = ask("get") {
            parameter("track_name", title)
            parameter("artist_name", artist)
            album?.let { parameter("album_name", it) }
            seconds?.let { parameter("duration", it) }
        } as? JsonObject ?: return null
        return answer.toLyrics()
    }

    private suspend fun search(title: String, artist: String, seconds: Long?): Lyrics? {
        val found = ask("search") {
            parameter("track_name", title)
            parameter("artist_name", artist)
        } as? JsonArray ?: return null
        // The closest in length of those that have timed lines, so a live or long version isn't chosen.
        val best = found.mapNotNull { it as? JsonObject }
            .filter { (it["syncedLyrics"] as? JsonPrimitive)?.isString == true }
            .minByOrNull { entry -> seconds?.let { abs(((entry["duration"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) - it) } ?: 0.0 }
        return best?.toLyrics()
    }

    private suspend fun ask(path: String, query: io.ktor.client.request.HttpRequestBuilder.() -> Unit): JsonElement? = try {
        val response = http.client.get("$ORIGIN/api/$path") {
            header(HttpHeaders.UserAgent, AGENT)
            query()
        }
        if (response.status.isSuccess()) Json.parseToJsonElement(response.bodyAsText()) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Trouble.note("lyrics: ${e::class.simpleName}: ${e.message?.take(120)}")
        null
    }

    private fun JsonObject.toLyrics(): Lyrics? {
        val timed = (this["syncedLyrics"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val plain = (this["plainLyrics"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val lines = timed?.let(::parseLrc).orEmpty()
        if (lines.isEmpty() && plain.isNullOrBlank()) return null
        return Lyrics(lines, plain, "LRCLIB")
    }

    private companion object {
        const val ORIGIN = "https://lrclib.net"
        const val AGENT = "Blazix (a video and music player)"
    }
}

private val TIME = Regex("""\[(\d{1,2}):(\d{1,2}(?:\.\d{1,3})?)]""")

/** Lines of the LRC format, `[01:23.45] words`, in time order; a line may carry several times. */
internal fun parseLrc(text: String): List<LyricLine> = text.lineSequence().flatMap { line ->
    val times = TIME.findAll(line).toList()
    val words = line.replace(TIME, "").trim()
    times.mapNotNull { time ->
        val minutes = time.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        val seconds = time.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
        LyricLine(minutes * 60_000 + (seconds * 1000).toLong(), words)
    }.asSequence()
}.sortedBy { it.atMs }.toList()

private val NOISE = Regex("""\s*[(\[][^)\]]*(official|video|lyric|audio|visuali[sz]er|hd|4k|remaster|mv|music video)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

/** A title without "(Official Video)" and the like, which no lyrics library names its songs with. */
internal fun cleanTitle(title: String): String = title.replace(NOISE, "").trim().ifEmpty { title }
