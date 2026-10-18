package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Http
import com.blazify.video.core.video.VideoInfo
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** What asking through one door came to. */
sealed interface PlayerResult {
    val door: ClientProfile

    data class Answered(override val door: ClientProfile, val info: VideoInfo) : PlayerResult

    /** No usable answer: [problem] says why, [httpStatus] is set when the service answered at all. */
    data class Failed(override val door: ClientProfile, val problem: String, val httpStatus: Int? = null) : PlayerResult
}

/** Asks the service about one video. */
class PlayerService(
    private val http: Http,
    /** The language and country the service answers for, as in `en` and `US`. */
    private val language: String = "en",
    private val country: String = "US",
) {

    suspend fun fetch(
        id: VideoId,
        door: ClientProfile,
        /** From the player script, required by doors whose links are scrambled. */
        signatureTimestamp: Int? = null,
        poToken: String? = null,
        visitorData: String? = null,
    ): PlayerResult {
        val body = PlayerRequestBody(
            context = RequestContext(
                client = RequestClient(
                    clientName = door.clientName,
                    clientVersion = door.clientVersion,
                    hl = language,
                    gl = country,
                    osName = door.osName,
                    osVersion = door.osVersion,
                    deviceMake = door.deviceMake,
                    deviceModel = door.deviceModel,
                    androidSdkVersion = door.androidSdkVersion,
                    visitorData = visitorData,
                ),
                thirdParty = door.embedUrl?.let(::ThirdParty),
            ),
            videoId = id.value,
            playbackContext = PlaybackContext(ContentPlaybackContext(signatureTimestamp = signatureTimestamp)),
            serviceIntegrityDimensions = poToken?.let(::IntegrityDimensions),
        )
        val response = try {
            http.client.post(PLAYER_URL) {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.UserAgent, door.userAgent)
                header(HttpHeaders.Origin, ORIGIN)
                header("X-YouTube-Client-Name", door.clientNameId.toString())
                header("X-YouTube-Client-Version", door.clientVersion)
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
                setBody(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PlayerResult.Failed(door, "no answer: ${e.message ?: e::class.simpleName}")
        }
        if (!response.status.isSuccess()) {
            return PlayerResult.Failed(door, "refused with ${response.status.value}", response.status.value)
        }
        val info = try {
            response.body<PlayerAnswer>().toVideoInfo(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return info?.let { PlayerResult.Answered(door, it) }
            ?: PlayerResult.Failed(door, "unreadable answer", response.status.value)
    }

    internal companion object {
        const val ORIGIN = "https://www.youtube.com"
        const val PLAYER_URL = "$ORIGIN/youtubei/v1/player?prettyPrint=false"
    }
}

@Serializable
internal data class PlayerRequestBody(
    val context: RequestContext,
    val videoId: String,
    val contentCheckOk: Boolean = true,
    val racyCheckOk: Boolean = true,
    val playbackContext: PlaybackContext? = null,
    val serviceIntegrityDimensions: IntegrityDimensions? = null,
)

@Serializable
internal data class RequestContext(val client: RequestClient, val thirdParty: ThirdParty? = null)

@Serializable
internal data class RequestClient(
    val clientName: String,
    val clientVersion: String,
    val hl: String,
    val gl: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: Int? = null,
    val visitorData: String? = null,
    val timeZone: String = "UTC",
    val utcOffsetMinutes: Int = 0,
)

@Serializable
internal data class ThirdParty(val embedUrl: String)

@Serializable
internal data class PlaybackContext(val contentPlaybackContext: ContentPlaybackContext)

@Serializable
internal data class ContentPlaybackContext(
    val html5Preference: String = "HTML5_PREF_WANTS",
    val signatureTimestamp: Int? = null,
)

@Serializable
internal data class IntegrityDimensions(val poToken: String)
