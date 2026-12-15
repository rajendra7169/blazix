package com.blazify.video.core.update

import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.Http
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException

/**
 * Finds the newest version, asking each place in [UpdateFeeds.sources] in turn until one answers. [fetch] gives
 * the text at an address, or null for anything but a plain answer, such as a refusal or no connection.
 */
class UpdateFinder(private val fetch: suspend (url: String) -> String?) {

    /** Asks through the engine's own HTTP client. */
    constructor() : this(fetchWith(Http()))

    /**
     * The newest version for [platform], or null when no place answered. [website] stands in for the website's
     * note where given, for a test, and then plain http addresses are allowed too when [allowHttp].
     */
    suspend fun latest(platform: UpdatePlatform, language: String, website: String?, allowHttp: Boolean): AppRelease? =
        latestFrom(UpdateFeeds.sources(platform, website), language, allowHttp) { true }

    /**
     * The first answer from [sources], in order, that [usable] takes, such as one with a file this device
     * installs; with none it takes, the first answer of all, so at least its page can be offered.
     */
    suspend fun latestFrom(sources: List<UpdateSource>, language: String, allowHttp: Boolean, usable: (AppRelease) -> Boolean): AppRelease? {
        var first: AppRelease? = null
        for (source in sources) {
            val text = try {
                fetch(source.url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            val release = text?.let { UpdateFeeds.parse(it, source, language, allowHttp) }
            if (release == null) {
                Diagnostics.info("updates", "${source.name} gave no version")
                continue
            }
            if (usable(release)) {
                Diagnostics.info("updates", "${source.name} says the newest is ${release.versionName}")
                return release
            }
            if (first == null) first = release
        }
        return first
    }

    companion object {
        /** Fetching with [http]: only a 2xx answer counts. GitHub's API asks every caller to name itself. */
        fun fetchWith(http: Http): suspend (String) -> String? = { url ->
            val response = http.client.get(url) {
                header("Accept", "application/json")
                header("User-Agent", "Blazix-updates")
            }
            if (response.status.value in 200..299) response.bodyAsText() else null
        }
    }
}
