package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The service's web player script, which holds the functions that unscramble stream links. */
class PlayerScript(
    /** The short version id the service publishes each player under, such as `0229cd64`. */
    val id: String,
    val source: String,
    /** The number doors with scrambled links must send, so the links match this script. */
    val signatureTimestamp: Int?,
)

/**
 * Finds the player script the service is using right now and keeps it, one per
 * version id, so it is downloaded once rather than for every video.
 */
class PlayerScripts(private val http: Http) {

    private val lock = Mutex()
    private val cache = mutableMapOf<String, PlayerScript>()

    /** The version id of the player in use now, or null when the service doesn't say. */
    suspend fun currentId(): String? = text(ID_SOURCE_URL)?.let(::findPlayerId)

    /** The script with [id], from memory when it was fetched before. */
    suspend fun get(id: String): PlayerScript? = lock.withLock {
        cache[id] ?: text(scriptUrl(id))?.let { source ->
            PlayerScript(id, source, findSignatureTimestamp(source)).also { cache[id] = it }
        }
    }

    suspend fun current(): PlayerScript? = currentId()?.let { get(it) }

    private suspend fun text(url: String): String? = try {
        val response = http.client.get(url) { header(HttpHeaders.UserAgent, WEB_AGENT) }
        if (response.status.isSuccess()) response.bodyAsText() else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    internal companion object {
        const val ID_SOURCE_URL = "https://www.youtube.com/iframe_api"
        const val WEB_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/141.0.0.0 Safari/537.36"

        fun scriptUrl(id: String) = "https://www.youtube.com/s/player/$id/player_ias.vflset/en_US/base.js"
    }
}

/** The player version id named in [text], whose slashes may be escaped as `\/`. */
internal fun findPlayerId(text: String): String? =
    Regex("""\\?/s\\?/player\\?/([0-9a-zA-Z_-]{6,})\\?/""").find(text)?.groupValues?.get(1)

/** The signature timestamp a player [source] declares. */
internal fun findSignatureTimestamp(source: String): Int? =
    Regex("""(?:signatureTimestamp|sts)\s*:\s*(\d{5,})""").find(source)?.groupValues?.get(1)?.toIntOrNull()
