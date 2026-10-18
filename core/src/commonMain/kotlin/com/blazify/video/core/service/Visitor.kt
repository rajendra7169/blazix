package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * The visitor id the service hands a new visitor. Requests that carry one are
 * treated as an ordinary viewer's; requests without one are much more often
 * met with "confirm you're not a bot". One id is fetched and reused, and it is
 * dropped with [forget] when the service starts refusing it.
 */
class Visitor(private val http: Http) {

    private val lock = Mutex()
    private var current: String? = null

    /** The visitor id, fetched the first time it is needed. Null when the service gives none. */
    suspend fun id(): String? = lock.withLock { current ?: fetch()?.also { current = it } }

    suspend fun forget() = lock.withLock { current = null }

    private suspend fun fetch(): String? = try {
        val response = http.client.post(VISITOR_URL) {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.UserAgent, PlayerScripts.WEB_AGENT)
            header(HttpHeaders.Origin, PlayerService.ORIGIN)
            header("X-YouTube-Client-Name", ClientProfiles.web.clientNameId.toString())
            header("X-YouTube-Client-Version", ClientProfiles.web.clientVersion)
            setBody(
                VisitorRequest(
                    VisitorContext(VisitorClient(ClientProfiles.web.clientName, ClientProfiles.web.clientVersion)),
                ),
            )
        }
        if (response.status.isSuccess()) response.body<VisitorAnswer>().responseContext?.visitorData else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    internal companion object {
        const val VISITOR_URL = "${PlayerService.ORIGIN}/youtubei/v1/visitor_id?prettyPrint=false"
    }
}

@Serializable
private data class VisitorRequest(val context: VisitorContext)

@Serializable
private data class VisitorContext(val client: VisitorClient)

@Serializable
private data class VisitorClient(
    val clientName: String,
    val clientVersion: String,
    val hl: String = "en",
    val gl: String = "US",
)

@Serializable
private data class VisitorAnswer(val responseContext: ResponseContext? = null)

@Serializable
private data class ResponseContext(val visitorData: String? = null)
