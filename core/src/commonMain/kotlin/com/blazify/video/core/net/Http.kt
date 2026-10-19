package com.blazify.video.core.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.plugin
import io.ktor.http.encodedPath
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** The platform's own HTTP engine: OkHttp on Android and desktop, URLSession on iPhone. */
internal expect fun platformEngine(): HttpClientEngine

/**
 * True where the platform unpacks compressed answers by itself, as URLSession on the iPhone does:
 * unpacking them again there turns every answer into nothing.
 */
internal expect val platformUnpacksAnswers: Boolean

/** How the engine reads and writes JSON: unknown fields are skipped, so new ones never break it. */
internal val EngineJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/**
 * The one HTTP client the engine uses, the same on every platform.
 *
 * A refused request is returned like any other answer instead of thrown, since
 * a refusal is often the useful part (why a video can't play), and every caller
 * looks at the status anyway.
 */
class Http internal constructor(engine: HttpClientEngine) {

    constructor() : this(platformEngine())

    internal val client = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(EngineJson) }
        if (!platformUnpacksAnswers) {
            install(ContentEncoding) {
                gzip()
                deflate()
            }
        }
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            socketTimeoutMillis = READ_TIMEOUT_MS
            requestTimeoutMillis = READ_TIMEOUT_MS
        }
    }

    init {
        // Every request is counted for the problem report, and one that fails or is slow is noted, by
        // its host and path only: never its query, which can hold keys.
        client.plugin(HttpSend).intercept { request ->
            val started = TimeSource.Monotonic.markNow()
            val where = request.url.host + request.url.encodedPath.take(PATH_NOTED)
            // The TV link waits on purpose for minutes at a time; only its failures count.
            val waits = request.url.encodedPath.endsWith("/bc/bind")
            try {
                val call = execute(request)
                val ms = started.elapsedNow().inWholeMilliseconds
                Diagnostics.request(where, call.response.status.value, if (waits) 0 else ms)
                call
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Diagnostics.request(where, null, started.elapsedNow().inWholeMilliseconds, "${e::class.simpleName}: ${e.message?.take(160)}")
                throw e
            }
        }
    }

    fun close() = client.close()

    internal companion object {
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val READ_TIMEOUT_MS = 20_000L
        const val PATH_NOTED = 60
    }
}
