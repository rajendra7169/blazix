package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Confirms a stream link really answers before the player is given it, by
 * asking for its first two bytes. A link can come back from the service and
 * still be refused by the media server, and a player stuck on a dead link only
 * shows a spinner.
 */
class StreamCheck(private val http: Http) {

    sealed interface Outcome {
        data object Works : Outcome

        data class Refused(val httpStatus: Int) : Outcome

        data class Unreachable(val problem: String) : Outcome
    }

    suspend fun check(url: String, userAgent: String): Outcome = try {
        val response = http.client.get(url) {
            header(HttpHeaders.Range, "bytes=0-1")
            header(HttpHeaders.UserAgent, userAgent)
        }
        if (response.status.isSuccess()) Outcome.Works else Outcome.Refused(response.status.value)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Unreachable(e.message ?: e::class.simpleName ?: "unknown")
    }
}
