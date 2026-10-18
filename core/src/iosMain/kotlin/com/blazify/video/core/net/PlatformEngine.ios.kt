package com.blazify.video.core.net

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSHTTPCookieAcceptPolicy

// URLSession keeps and sends cookies on its own; the engine sends only the sign-in it is given, as it
// does on the other platforms, so a cookie the service set once can't stand in for it or go along unasked.
internal actual fun platformEngine(): HttpClientEngine = Darwin.create {
    configureSession {
        HTTPShouldSetCookies = false
        HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
        HTTPCookieStorage = null
    }
}

internal actual val platformUnpacksAnswers: Boolean = true
