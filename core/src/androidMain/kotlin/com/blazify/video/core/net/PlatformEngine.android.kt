package com.blazify.video.core.net

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Dispatcher

// Home asks a dozen questions of the same host at once, and the default of five at
// a time made a video asked for in the same moment wait behind them. The host
// answers them all over one connection, so more at once costs nothing.
internal actual fun platformEngine(): HttpClientEngine = OkHttp.create {
    config {
        dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        })
    }
}

internal actual val platformUnpacksAnswers: Boolean = false
