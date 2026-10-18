package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.PlayerResult
import com.blazify.video.core.service.PlayerScripts
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.video.CaptionTrack
import com.blazify.video.core.video.VideoInfo
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** One caption line and when it shows. */
data class CaptionLine(val startMs: Long, val durationMs: Long, val text: String)

/**
 * Captions for a video. The door that plays a video may leave its caption
 * list out, so the list is asked for through the web door, which always
 * includes it.
 */
class CaptionService(
    private val http: Http,
    private val players: PlayerService,
    private val scripts: PlayerScripts,
    private val visitor: Visitor,
) {

    /** Everything needed to offer captions: the tracks and the languages they translate into. */
    suspend fun forVideo(id: VideoId): VideoInfo? {
        val timestamp = scripts.current()?.signatureTimestamp
        val result = players.fetch(id, ClientProfiles.web, signatureTimestamp = timestamp, visitorData = visitor.id())
        return (result as? PlayerResult.Answered)?.info
    }

    /** The lines of [track], translated into [translateTo] (a language code) when given. Null when it can't be read. */
    suspend fun lines(track: CaptionTrack, translateTo: String? = null): List<CaptionLine>? {
        val url = buildString {
            append(track.url)
            append("&fmt=json3")
            translateTo?.let { append("&tlang=").append(it) }
        }
        val text = try {
            val response = http.client.get(url) { header(HttpHeaders.UserAgent, ClientProfiles.web.userAgent) }
            if (!response.status.isSuccess()) return null
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return readCaptionLines(text)
    }
}

@Serializable
private data class TimedText(val events: List<TimedEvent> = emptyList())

@Serializable
private data class TimedEvent(
    val tStartMs: Long = 0,
    val dDurationMs: Long = 0,
    val segs: List<TimedSegment>? = null,
)

@Serializable
private data class TimedSegment(val utf8: String = "")

/** A track in the service's JSON timed-text form as lines, leaving out empty ones. */
internal fun readCaptionLines(text: String): List<CaptionLine>? {
    val timed = runCatching { EngineJson.decodeFromString<TimedText>(text) }.getOrNull() ?: return null
    return timed.events.mapNotNull { event ->
        val words = event.segs?.joinToString("") { it.utf8 }?.trim().orEmpty()
        if (words.isEmpty()) null else CaptionLine(event.tStartMs, event.dDurationMs, words)
    }
}
