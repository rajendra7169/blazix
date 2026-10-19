package com.blazify.video.core.cast

import com.blazify.video.core.net.Http
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class CastingTest {

    // The first answer of a link, as a TV app gave it: a length line, then a chunk spread over lines.
    private val bindAnswer = """
        |240
        |[[0,["c","3F5475266BCB2B29","",8]]
        |,[1,["S","UYIiOp6fxLufyIBJa3G5JGTC2KzsbZsAPNI7tMgCy4k"]]
        |,[2,["loungeStatus",{"queueId":"RQ0","devices":"[{\"name\":\"YouTube on TV\",\"type\":\"LOUNGE_SCREEN\"},{\"name\":\"Phone\",\"type\":\"REMOTE_CONTROL\"}]"}]]
        |,[3,["onHasPreviousNextChanged",{"hasPrevious":"false","hasNext":"false"}]]
        |]
        |
    """.trimMargin()

    @Test
    fun readsTheLinksFirstAnswer() {
        val events = readAllEvents(bindAnswer)
        assertEquals(listOf("c", "S", "loungeStatus", "onHasPreviousNextChanged"), events.map { it.type })
        assertEquals(listOf(0, 1, 2, 3), events.map { it.id })
        assertEquals("3F5475266BCB2B29", (events[0].args[0] as JsonPrimitive).content)
    }

    @Test
    fun gathersChunksAcrossLinesAndKeepsBracketsInsideText() {
        val reader = ChunkReader()
        val lines = listOf("119", "[[8,[\"nowPlaying\",{\"listId\":\"R]Q[\"}]]", ",[9,[\"noop\"]]", "]", "61", "[[10,[\"onAutoplayModeChanged\",{\"autoplayMode\":\"ENABLED\"}]]]")
        val chunks = lines.flatMap { reader.feed(it) }
        assertEquals(2, chunks.size)
        assertEquals(listOf("nowPlaying", "noop"), readEvents(chunks[0]).map { it.type })
        assertEquals("R]Q[", (readEvents(chunks[0])[0].args[0] as JsonObject)["listId"].let { (it as JsonPrimitive).content })
        assertEquals("onAutoplayModeChanged", readEvents(chunks[1]).single().type)
    }

    @Test
    fun followsWhatTheTvSays() {
        fun said(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (key, value) -> key to JsonPrimitive(value) })
        val starting = CastState().told(said("currentTime" to "30", "duration" to "634.567", "loadedTime" to "34.9", "state" to "-1"), at = 1_000)
        assertTrue(starting.playing && starting.loading)
        assertEquals(30_000, starting.positionMs)
        assertEquals(634_567, starting.durationMs)
        val playing = starting.told(said("currentTime" to "30.021", "state" to "1"), at = 2_000)
        assertTrue(playing.playing && !playing.loading)
        // While it plays, the position counts on from what the TV last said.
        assertEquals(30_021 + 5_000, playing.positionAt(7_000))
        val paused = playing.told(said("currentTime" to "42.137", "state" to "2"), at = 9_000)
        assertEquals(42_137, paused.positionAt(60_000))
        assertTrue(paused.told(said("state" to "0"), at = 10_000).ended)
    }

    @Test
    fun writesAndReadsCastMessagesInAnyPieces() {
        val message = CastMessage("sender-0", "receiver-0", "urn:x-cast:com.google.cast.receiver", """{"type":"GET_STATUS","requestId":1,"name":"Wohnzimmer – TV"}""")
        val bytes = CastWire.encode(message) + CastWire.encode(message.copy(payload = """{"type":"PING"}"""))
        val framer = CastFramer()
        val read = bytes.toList().chunked(7).flatMap { framer.feed(it.toByteArray()) }
        assertEquals(listOf(message, message.copy(payload = """{"type":"PING"}""")), read)
    }

    @Test
    fun readsTheProtocolBufferFieldsAsADeviceWritesThem() {
        // protocol_version=0, source "a", destination "b", namespace "n", payload_type=0, payload "{}"
        val body = byteArrayOf(0x08, 0x00, 0x12, 0x01, 'a'.code.toByte(), 0x1a, 0x01, 'b'.code.toByte(), 0x22, 0x01, 'n'.code.toByte(), 0x28, 0x00, 0x32, 0x02, '{'.code.toByte(), '}'.code.toByte())
        assertEquals(CastMessage("a", "b", "n", "{}"), CastWire.decode(body))
    }

    @Test
    fun findsDialTvsInSearchAnswers() {
        val answer = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: http://192.168.1.20:8008/ssdp/device-desc.xml\r\n" +
            "ST: urn:dial-multiscreen-org:service:dial:1\r\nUSN: uuid:1234::urn:dial-multiscreen-org:service:dial:1\r\n\r\n"
        assertEquals("http://192.168.1.20:8008/ssdp/device-desc.xml", DialApps.locationIn(answer))
        assertNull(DialApps.locationIn(answer.replace("dial-multiscreen-org:service:dial:1", "schemas-upnp-org:device:MediaRenderer:1")))
        val description = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>Living Room &amp; Kitchen</friendlyName>""" +
            """<manufacturer>Samsung</manufacturer><modelName>UE55</modelName><UDN>uuid:AB12-CD34</UDN></device></root>"""
        assertEquals("Living Room & Kitchen", xmlTag(description, "friendlyName"))
        assertEquals("ab12cd34", xmlTag(description, "UDN")?.let(::plainId))
        assertEquals("abc", xmlTag("""<service xmlns="urn:dial-multiscreen-org:schemas:dial"><state>running</state><additionalData><screenId>abc</screenId></additionalData></service>""", "screenId"))
    }

    @Test
    fun linksATvByItsCode() = runTest { withContext(Dispatchers.Default) {
        var asked: String? = null
        val engine = MockEngine { request ->
            asked = (request.body as? FormDataContent)?.formData?.get("pairing_code") ?: error("body is ${request.body::class}")
            if (asked == "959195567696") {
                respond(
                    """{"screen":{"screenId":"3f64","loungeToken":"AGd","name":"YouTube on TV","expiration":"1793511558542"}}""",
                    HttpStatusCode.OK, headersOf("Content-Type", "application/json"),
                )
            } else {
                respondError(HttpStatusCode.NotFound)
            }
        }
        val links = TvLinks(Http(engine), now = { 0 })
        val linked = assertIs<CodeAnswer.Linked>(links.withCode("959 195 567 696"))
        assertEquals("959195567696", asked)
        assertEquals(LinkedTv("3f64", "YouTube on TV", "AGd", 1793511558542), linked.tv)
        assertEquals(CodeAnswer.WrongCode, links.withCode("000 000 000 000"))
        assertEquals(CodeAnswer.WrongCode, links.withCode("123"))
    } }
}
