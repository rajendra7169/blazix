package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Http
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class PlayerServiceTest {

    private val id = VideoId.of("Ab3_dE-6gH9")!!
    private val okAnswer = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"A test video"}}"""

    private var sent: HttpRequestData? = null

    private fun service(answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        PlayerService(Http(MockEngine { request -> sent = request; answer(request) }))

    private fun json(status: HttpStatusCode = HttpStatusCode.OK, body: String = okAnswer):
        suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }

    // Requests go out on real time so the client's timeouts are not skipped past.
    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private fun sentBody(): JsonObject =
        Json.parseToJsonElement((sent!!.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject

    @Test
    fun presentsTheDoorItIsAskedThrough() = test {
        val door = ClientProfiles.vr
        service(json()).fetch(id, door)

        val request = sent!!
        assertEquals("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", request.url.toString())
        assertEquals(door.userAgent, request.headers[HttpHeaders.UserAgent])
        assertEquals("28", request.headers["X-YouTube-Client-Name"])
        assertEquals(door.clientVersion, request.headers["X-YouTube-Client-Version"])

        val body = sentBody()
        assertEquals(id.value, body["videoId"]!!.jsonPrimitive.content)
        val client = body["context"]!!.jsonObject["client"]!!.jsonObject
        assertEquals("ANDROID_VR", client["clientName"]!!.jsonPrimitive.content)
        assertEquals("Quest 3", client["deviceModel"]!!.jsonPrimitive.content)
        assertEquals("32", client["androidSdkVersion"]!!.jsonPrimitive.content)
        assertEquals("en", client["hl"]!!.jsonPrimitive.content)
    }

    @Test
    fun leavesOutWhatTheDoorDoesNotHave() = test {
        service(json()).fetch(id, ClientProfiles.web)

        val body = sentBody()
        val client = body["context"]!!.jsonObject["client"]!!.jsonObject
        assertFalse("deviceModel" in client)
        assertFalse("thirdParty" in body["context"]!!.jsonObject)
        assertFalse("serviceIntegrityDimensions" in body)
        assertFalse("signatureTimestamp" in body["playbackContext"]!!.jsonObject["contentPlaybackContext"]!!.jsonObject)
        assertNull(sent!!.headers["X-Goog-Visitor-Id"])
    }

    @Test
    fun addsTheExtrasWhenGiven() = test {
        val embedded = ClientProfiles.tv.copy(embedUrl = "https://www.youtube.com/")
        service(json()).fetch(id, embedded, signatureTimestamp = 20727, poToken = "token", visitorData = "visitor")

        val body = sentBody()
        assertEquals(
            "https://www.youtube.com/",
            body["context"]!!.jsonObject["thirdParty"]!!.jsonObject["embedUrl"]!!.jsonPrimitive.content,
        )
        assertEquals(
            "20727",
            body["playbackContext"]!!.jsonObject["contentPlaybackContext"]!!.jsonObject["signatureTimestamp"]!!.jsonPrimitive.content,
        )
        assertEquals("token", body["serviceIntegrityDimensions"]!!.jsonObject["poToken"]!!.jsonPrimitive.content)
        assertEquals("visitor", sent!!.headers["X-Goog-Visitor-Id"])
    }

    @Test
    fun anAnswerBecomesVideoInfo() = test {
        val result = assertIs<PlayerResult.Answered>(service(json()).fetch(id, ClientProfiles.vr))
        assertEquals("A test video", result.info.title)
        assertEquals(ClientProfiles.vr, result.door)
    }

    @Test
    fun aRefusalOrNonsenseBecomesAFailure() = test {
        val refused = assertIs<PlayerResult.Failed>(service(json(HttpStatusCode.Forbidden)).fetch(id, ClientProfiles.vr))
        assertEquals(403, refused.httpStatus)

        val nonsense = assertIs<PlayerResult.Failed>(service(json(body = "<html>")).fetch(id, ClientProfiles.vr))
        assertEquals("unreadable answer", nonsense.problem)
    }

    @Test
    fun aDeadConnectionBecomesAFailure() = test {
        val failed = assertIs<PlayerResult.Failed>(service { error("connection reset") }.fetch(id, ClientProfiles.vr))
        assertNull(failed.httpStatus)
    }
}
