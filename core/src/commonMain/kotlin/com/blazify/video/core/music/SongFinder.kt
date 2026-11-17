package com.blazify.video.core.music

import com.blazify.video.core.browse.Item
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A song heard through the microphone and named: its title, who sings it, and its cover when there is one. */
data class HeardSong(val title: String, val artist: String, val picture: String?) {
    /** The words to search for to find it: its title and who sings it. */
    val searchWords: String get() = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
}

/** How a try at naming a song ended. */
enum class SongOutcome {
    /** The song was named. */
    Found,

    /** Nothing was recognised in what was heard. */
    Unknown,

    /** The song finder couldn't be reached, or answered with an error. */
    Unreachable,

    /** The microphone couldn't be used: not allowed, or busy. */
    Unheard,
}

/** What a try at naming a song came to, with the song when it was found. */
data class SongAnswer(val outcome: SongOutcome, val song: HeardSong? = null)

/**
 * Names a song from the fingerprint of a few seconds of it, by asking the public song-finding service phones use,
 * as the same maker's Blazify music app does. Only the fingerprint is sent, with a made-up place and the phone's
 * time zone, never the sound.
 */
class SongFinder internal constructor(private val http: Http) {

    /** The song in [signature], a fingerprint from [SongSignature] or the iPhone's own, of [sampleMs] of sound. */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun find(signature: String, sampleMs: Long, timeZone: String): SongAnswer {
        val now = Clock.System.now().toEpochMilliseconds()
        val body = buildJsonObject {
            // A plausible place is wanted; a random one keeps this from saying where the person is.
            putJsonObject("geolocation") {
                put("altitude", Random.nextDouble(100.0, 500.0))
                put("latitude", Random.nextDouble(-90.0, 90.0))
                put("longitude", Random.nextDouble(-180.0, 180.0))
            }
            putJsonObject("signature") {
                put("samplems", sampleMs)
                put("timestamp", now)
                put("uri", signature)
            }
            put("timestamp", now)
            put("timezone", timeZone)
        }
        return try {
            val response = http.client.post("$TAG_URL/${Uuid.random().toString().uppercase()}/${Uuid.random()}") {
                parameter("sync", "true")
                parameter("webv3", "true")
                parameter("sampling", "true")
                parameter("connected", "")
                parameter("shazamapiversion", "v3")
                parameter("sharehub", "true")
                parameter("video", "v3")
                // It answers a phone app's own requests; a plain client gets much worse matches.
                header("User-Agent", AGENTS.random())
                header("Content-Language", "en_US")
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            when (response.status.value) {
                200 -> readSong(Json.parseToJsonElement(response.bodyAsText()))
                    ?.let { SongAnswer(SongOutcome.Found, it) }
                    ?: SongAnswer(SongOutcome.Unknown)
                404 -> SongAnswer(SongOutcome.Unknown)
                else -> {
                    Diagnostics.warn("songs", "the song finder answered ${response.status.value}")
                    SongAnswer(SongOutcome.Unreachable)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.warn("songs", "the song finder couldn't be reached: ${e::class.simpleName}")
            SongAnswer(SongOutcome.Unreachable)
        }
    }

    private companion object {
        const val TAG_URL = "https://amp.shazam.com/discovery/v5/en/US/android/-/tag"
        val AGENTS = listOf(
            "Dalvik/2.1.0 (Linux; U; Android 5.0.2; VS980 4G Build/LRX22G)",
            "Dalvik/2.1.0 (Linux; U; Android 5.1.1; SM-P905V Build/LMY47X)",
            "Dalvik/2.1.0 (Linux; U; Android 6.0.1; SM-G920F Build/MMB29K)",
            "Dalvik/2.1.0 (Linux; U; Android 5.0; SM-G900F Build/LRX21T)",
        )
    }
}

/** The song in the finder's answer, `{"track": {"title", "subtitle", "images": {"coverart", "coverarthq"}}}`; null when none was found. */
internal fun readSong(answer: JsonElement): HeardSong? {
    val track = answer.obj("track") ?: return null
    val title = track.str("title")?.takeIf { it.isNotBlank() } ?: return null
    return HeardSong(
        title = title,
        artist = track.str("subtitle").orEmpty(),
        picture = track.str("images", "coverarthq") ?: track.str("images", "coverart"),
    )
}

/** The video to play for a song found by searching for it: the first ordinary one, not a short or a live stream. */
fun songVideo(results: List<Item>): Item.Video? =
    results.filterIsInstance<Item.Video>().firstOrNull { !it.isShort && !it.isLive }
