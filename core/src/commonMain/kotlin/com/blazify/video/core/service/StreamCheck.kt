package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Confirms a stream link really answers before the player is given it, by
 * asking for two bytes of it. A link can come back from the service and still
 * be refused by the media server, and a player stuck on a dead link only shows
 * a spinner. Some links answer at the start and are refused further in, so a
 * check can start at any [fromByte].
 */
class StreamCheck(private val http: Http) {

    private companion object {
        const val CHECK_MS = 6_000L
    }

    sealed interface Outcome {
        data object Works : Outcome

        data class Refused(val httpStatus: Int) : Outcome

        data class Unreachable(val problem: String) : Outcome
    }

    suspend fun check(url: String, userAgent: String, fromByte: Long = 0): Outcome = try {
        val response = http.client.get(url) {
            header(HttpHeaders.Range, "bytes=$fromByte-${fromByte + 1}")
            header(HttpHeaders.UserAgent, userAgent)
            // Two bytes come back at once or not at all: a check doesn't hold up the video for long.
            timeout { requestTimeoutMillis = CHECK_MS }
        }
        if (response.status.isSuccess()) Outcome.Works else Outcome.Refused(response.status.value)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Unreachable(e.message ?: e::class.simpleName ?: "unknown")
    }
}
