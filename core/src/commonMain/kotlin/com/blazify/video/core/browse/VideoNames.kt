package com.blazify.video.core.browse

import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.str
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * The titles and channels of videos known only by their ids, as in a playlist made from links, from the
 * small public description the service gives of a link to each. It is light, a few hundred bytes a video,
 * and asks nothing of the player, so naming many videos never gets in the way of playing one.
 */
internal class VideoNames(private val http: Http) {

    /** The video [id] with its title and channel's name, or null when the service doesn't describe it. */
    suspend fun of(id: String): SavedVideo? = try {
        val response = http.client.get("https://www.youtube.com/oembed") {
            parameter("url", "https://www.youtube.com/watch?v=$id")
            parameter("format", "json")
        }
        if (response.status.isSuccess()) readVideoName(id, Json.parseToJsonElement(response.bodyAsText())) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** The video [id] as the service's description of a link to it names it: its title, and the channel's name. */
internal fun readVideoName(id: String, answer: JsonElement): SavedVideo? {
    val title = answer.str("title")?.takeIf { it.isNotBlank() } ?: return null
    return SavedVideo(id, title, channelName = answer.str("author_name")?.takeIf { it.isNotBlank() })
}
