package com.blazify.video.core.service

import com.blazify.video.core.account.authorization
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.Trouble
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
 * Asks the service's browsing endpoints (search, browse, next) the way its own
 * web page does, as the shared [visitor]. Playback goes through the doors;
 * everything people look at goes through here. When the person has signed in,
 * [cookies] gives their sign-in and the requests are signed the way the
 * service's page signs them; playback never uses it.
 */
class WebApi(
    private val http: Http,
    private val visitor: Visitor,
    private val language: String = "en",
    private val country: String = "US",
    private val cookies: () -> String? = { null },
) {

    /** Whether the person's sign-in goes with the requests. */
    internal val signedIn: Boolean get() = cookies() != null

    /**
     * The answer of [endpoint], such as `search`, or null when there was no usable answer. [anonymous]
     * leaves the person's sign-in out, for public pages whose signed-in answer has nothing to read.
     */
    internal suspend fun call(endpoint: String, anonymous: Boolean = false, fields: JsonObjectBuilder.() -> Unit): JsonObject? {
        val visitorId = visitor.id()
        val door = ClientProfiles.web
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", door.clientName)
                    put("clientVersion", door.clientVersion)
                    put("hl", language)
                    put("gl", country)
                    visitorId?.let { put("visitorData", it) }
                }
            }
            fields()
        }
        return try {
            val response = http.client.post("${PlayerService.ORIGIN}/youtubei/v1/$endpoint?prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.UserAgent, door.userAgent)
                header(HttpHeaders.Origin, PlayerService.ORIGIN)
                header("X-YouTube-Client-Name", door.clientNameId.toString())
                header("X-YouTube-Client-Version", door.clientVersion)
                visitorId?.let { header("X-Goog-Visitor-Id", it) }
                cookies()?.takeIf { !anonymous }?.let { signedIn ->
                    header(HttpHeaders.Cookie, signedIn)
                    authorization(signedIn, PlayerService.ORIGIN, nowSeconds())?.let { header(HttpHeaders.Authorization, it) }
                    header("X-Origin", PlayerService.ORIGIN)
                    header("X-Goog-AuthUser", "0")
                }
                setBody(body)
            }
            if (!response.status.isSuccess()) {
                Trouble.note("$endpoint: the service answered ${response.status.value}")
                return null
            }
            val text = response.bodyAsText()
            // An answer can be a megabyte of text: it is read away from whichever thread asked,
            // which on a phone may be the one drawing the screen.
            withContext(Dispatchers.Default) { Json.parseToJsonElement(text) as? JsonObject }
                ?: null.also { Trouble.note("$endpoint: the answer was not readable (${text.length} characters)") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Trouble.note("$endpoint: ${e::class.simpleName}: ${e.message?.take(200)}")
            null
        }
    }
}

@OptIn(ExperimentalTime::class)
private fun nowSeconds(): Long = Clock.System.now().epochSeconds
