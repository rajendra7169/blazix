package com.blazify.video.core.music

import com.blazify.video.core.account.authorization
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.Trouble
import com.blazify.video.core.service.Visitor
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Asks the music side of the service the way its own web page does, as the
 * shared [visitor], and as the signed-in person when [cookies] gives them.
 * Playing goes through the same doors as every video; this is only for
 * finding music.
 */
internal class MusicApi(
    private val http: Http,
    private val visitor: Visitor,
    private val language: String = "en",
    private val country: String = "US",
    private val cookies: () -> String? = { null },
) {

    /** The answer of [endpoint], such as `browse`, or null when there was no usable answer. */
    suspend fun call(endpoint: String, fields: JsonObjectBuilder.() -> Unit): JsonObject? {
        val visitorId = visitor.id()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT)
                    put("clientVersion", VERSION)
                    put("hl", language)
                    put("gl", country)
                    visitorId?.let { put("visitorData", it) }
                }
            }
            fields()
        }
        return try {
            val response = http.client.post("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.UserAgent, AGENT)
                header(HttpHeaders.Origin, ORIGIN)
                header(HttpHeaders.Referrer, "$ORIGIN/")
                header("X-YouTube-Client-Name", CLIENT_ID)
                header("X-YouTube-Client-Version", VERSION)
                visitorId?.let { header("X-Goog-Visitor-Id", it) }
                cookies()?.let { signedIn ->
                    header(HttpHeaders.Cookie, signedIn)
                    authorization(signedIn, ORIGIN, nowSeconds())?.let { header(HttpHeaders.Authorization, it) }
                    header("X-Origin", ORIGIN)
                    header("X-Goog-AuthUser", "0")
                }
                setBody(body)
            }
            if (!response.status.isSuccess()) {
                Trouble.note("music $endpoint: the service answered ${response.status.value}")
                return null
            }
            val text = response.bodyAsText()
            withContext(Dispatchers.Default) { Json.parseToJsonElement(text) as? JsonObject }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Trouble.note("music $endpoint: ${e::class.simpleName}: ${e.message?.take(200)}")
            null
        }
    }

    companion object {
        const val ORIGIN = "https://music.youtube.com"
        private const val CLIENT = "WEB_REMIX"
        private const val CLIENT_ID = "67"
        private const val VERSION = "1.20251015.01.00"
        private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

@OptIn(ExperimentalTime::class)
private fun nowSeconds(): Long = Clock.System.now().epochSeconds
