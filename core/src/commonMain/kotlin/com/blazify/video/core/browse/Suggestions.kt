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
import kotlinx.serialization.json.JsonPrimitive

/** What people search for that starts with what has been typed so far. */
class Suggestions(private val http: Http, private val language: String = "en", private val country: String = "US") {

    /** Up to ten searches starting with [typed]; empty when there are none or the service didn't answer. */
    suspend fun of(typed: String): List<String> {
        if (typed.isBlank()) return emptyList()
        return try {
            val response = http.client.get("https://suggestqueries-clients6.youtube.com/complete/search") {
                parameter("client", "youtube")
                parameter("ds", "yt")
                parameter("xhr", "t")
                parameter("hl", language)
                parameter("gl", country)
                parameter("q", typed)
            }
            if (!response.status.isSuccess()) return emptyList()
            readSuggestions(Json.parseToJsonElement(response.bodyAsText()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/** The answer is `[typed, [[suggestion, …], …], …]`. */
internal fun readSuggestions(answer: JsonElement): List<String> =
    ((answer as? JsonArray)?.getOrNull(1) as? JsonArray).orEmpty()
        .mapNotNull { ((it as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.content }
        .filter { it.isNotBlank() }
        .take(10)
