package com.blazify.video.core.service

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Http
import com.blazify.video.core.script.Challenges
import com.blazify.video.core.script.ScriptRunner
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.StreamLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StreamResolverTest {

    private val id = VideoId.of("Ab3_dE-6gH9")!!

    private fun door(key: String, script: Boolean = false, token: Boolean = false) = ClientProfiles.vr.copy(
        key = key, clientName = key.uppercase(), userAgent = "agent-$key",
        needsPlayerScript = script, needsPoToken = token,
    )

    private val playable = """
        {"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"A test video"},
         "streamingData":{"adaptiveFormats":[
           {"itag":248,"url":"https://media.example/video","mimeType":"video/webm; codecs=\"vp9\"",
            "height":1080,"contentLength":"8000000"},
           {"itag":251,"url":"https://media.example/audio","mimeType":"audio/webm; codecs=\"opus\"",
            "contentLength":"2000000"}
         ]}}
    """

    private fun live(manifest: Boolean) = """
        {"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"A live test","isLive":true},
         "streamingData":{${if (manifest) "\"hlsManifestUrl\":\"https://media.example/live.m3u8\"" else ""}}}
    """

    private fun refused(reason: String) = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"$reason"}}"""

    /** Which answer each door gets, by client name, and whether media links answer past the start. */
    private class Service(
        val answers: Map<String, String>,
        val wholeFiles: Boolean = true,
        /** Answers for requests made as the second visitor, when the first one is distrusted. */
        val secondVisitorAnswers: Map<String, String>? = null,
        /** Checks past the start get no answer at all, as on a connection that drops them. */
        val halfwayUnreachable: Boolean = false,
    ) {
        val timestampsSent = mutableMapOf<String, Boolean>()
        val visitorsSent = mutableMapOf<String, String?>()
        val mediaRequests = mutableListOf<String>()
        var visitorFetches = 0
    }

    private fun resolver(service: Service, doors: List<ClientProfile>): StreamResolver {
        // One request at a time: the resolver checks links all at once, and the fake service's lists of what
        // it was asked are plain ones, which two requests changing together could break, failing a check.
        val answering = Mutex()
        val http = Http(MockEngine { request -> answering.withLock { respondTo(service, request) } })
        return StreamResolver(
            PlayerService(http), PlayerScripts(http), StreamCheck(http), Visitor(http), Challenges(ScriptRunner()),
        ) { doors }
    }

    private fun MockRequestHandleScope.respondTo(service: Service, request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        return when {
            request.method == HttpMethod.Post && path == "/youtubei/v1/player" -> {
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val client = Regex("\"clientName\":\"([A-Z-]+)\"").find(body)!!.groupValues[1]
                service.timestampsSent[client] = "signatureTimestamp" in body
                service.visitorsSent[client] = request.headers["X-Goog-Visitor-Id"]
                val asSecond = request.headers["X-Goog-Visitor-Id"] == "visitor-2"
                val answers = service.secondVisitorAnswers.takeIf { asSecond } ?: service.answers
                val answer = answers[client] ?: return respondError(HttpStatusCode.InternalServerError)
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
            path == "/youtubei/v1/visitor_id" -> {
                service.visitorFetches++
                respond("""{"responseContext":{"visitorData":"visitor-${service.visitorFetches}"}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
            path == "/iframe_api" -> respond("""'https:\/\/www.youtube.com\/s\/player\/1a2b3c4d\/x'""")
            path.endsWith("/base.js") -> respond(PLAYER)
            request.url.host == "media.example" -> {
                service.mediaRequests += request.url.toString()
                val fromStart = request.headers[HttpHeaders.Range]!!.startsWith("bytes=0-")
                if (!fromStart && service.halfwayUnreachable) throw kotlinx.io.IOException("no answer")
                if (fromStart || service.wholeFiles) respond("ab", HttpStatusCode.PartialContent) else respondError(HttpStatusCode.Forbidden)
            }
            else -> respondError(HttpStatusCode.NotFound)
        }
    }

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @Test
    fun movesPastARefusingDoorToOneThatPlays() = test {
        val service = Service(mapOf("FIRST" to refused("Sign in to confirm"), "SECOND" to playable))
        val result = assertIs<Resolution.Playable>(
            resolver(service, listOf(door("first"), door("second"))).resolve(id, PlaybackWish()),
        )
        assertEquals("second", result.door.key)
        assertEquals("agent-second", result.userAgent)
        assertTrue(result.wholeFile)
        assertIs<FormatChoice.Separate>(result.choice)
        assertEquals(listOf("first"), result.attempts.map { it.door })
    }

    @Test
    fun linksThatStopPartwayAreTheLastResort() = test {
        val service = Service(mapOf("FIRST" to playable), wholeFiles = false)
        val result = assertIs<Resolution.Playable>(resolver(service, listOf(door("first"))).resolve(id, PlaybackWish()))
        assertFalse(result.wholeFile)
        assertEquals("links stop partway", result.attempts.single().outcome)
    }

    @Test
    fun everyDoorRefusingIsARefusalWithTheServicesWords() = test {
        val service = Service(mapOf("FIRST" to refused("Private video"), "SECOND" to refused("Private video")))
        val result = assertIs<Resolution.Refused>(
            resolver(service, listOf(door("first"), door("second"))).resolve(id, PlaybackWish()),
        )
        assertEquals("Private video", result.reason)
    }

    @Test
    fun aDoorThatNeedsTheScriptGetsItsTimestamp() = test {
        val service = Service(mapOf("PLAIN" to refused("no"), "SCRIPTED" to playable))
        resolver(service, listOf(door("plain"), door("scripted", script = true))).resolve(id, PlaybackWish())
        assertEquals(false, service.timestampsSent["PLAIN"])
        assertEquals(true, service.timestampsSent["SCRIPTED"])
    }

    @Test
    fun aDoorThatNeedsATokenIsSkippedForNow() = test {
        val service = Service(mapOf("TOKEN" to playable))
        val result = assertIs<Resolution.NothingWorked>(
            resolver(service, listOf(door("token", token = true))).resolve(id, PlaybackWish()),
        )
        assertTrue(result.attempts.single().outcome.startsWith("skipped"))
        assertTrue(service.timestampsSent.isEmpty(), "nothing was asked")
    }

    @Test
    fun everyDoorIsAskedAsTheSameVisitor() = test {
        val service = Service(mapOf("FIRST" to refused("no"), "SECOND" to refused("no")))
        resolver(service, listOf(door("first"), door("second"))).resolve(id, PlaybackWish())
        assertEquals(mapOf<String, String?>("FIRST" to "visitor-1", "SECOND" to "visitor-1"), service.visitorsSent)
        assertEquals(1, service.visitorFetches)
    }

    @Test
    fun aDistrustedVisitorIsReplacedOnce() = test {
        val bot = refused("Sign in to confirm you’re not a bot")
        val service = Service(mapOf("FIRST" to bot), secondVisitorAnswers = mapOf("FIRST" to playable))
        val result = assertIs<Resolution.Playable>(resolver(service, listOf(door("first"))).resolve(id, PlaybackWish()))
        assertEquals("first", result.door.key)
        assertEquals(2, service.visitorFetches)
    }

    @Test
    fun aRefusalThatIsNotTheBotCheckIsNotRetried() = test {
        val service = Service(mapOf("FIRST" to refused("Private video")))
        assertIs<Resolution.Refused>(resolver(service, listOf(door("first"))).resolve(id, PlaybackWish()))
        assertEquals(1, service.visitorFetches)
    }

    @Test
    fun aScriptDoorsLinksAreSolvedBeforeTheyAreChecked() = test {
        val scrambled = """
            {"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"A test video"},
             "streamingData":{"adaptiveFormats":[
               {"itag":248,"url":"https://media.example/video?n=abc","mimeType":"video/webm; codecs=\"vp9\"","height":1080},
               {"itag":251,"signatureCipher":"s=xyz&sp=sig&url=https%3A%2F%2Fmedia.example%2Faudio%3Fn%3Dabc",
                "mimeType":"audio/webm; codecs=\"opus\""}
             ]}}
        """
        val service = Service(mapOf("SCRIPTED" to scrambled))
        val result = assertIs<Resolution.Playable>(
            resolver(service, listOf(door("scripted", script = true))).resolve(id, PlaybackWish()),
        )
        val choice = assertIs<FormatChoice.Separate>(result.choice)
        assertEquals("https://media.example/video?n=cba", (choice.video.link as StreamLink.Plain).url)
        assertEquals("https://media.example/audio?n=cba&sig=zyx", (choice.audio.link as StreamLink.Plain).url)
        assertTrue(service.mediaRequests.all { "n=cba" in it }, "only solved links reach the media server")
    }

    @Test
    fun aPlayerOfTheStreamStartsWithoutCheckingFiles() = test {
        val withStream = playable.replace("\"streamingData\":{", "\"streamingData\":{\"hlsManifestUrl\":\"https://media.example/all.m3u8\",")
        val service = Service(mapOf("FIRST" to withStream), wholeFiles = false)
        val result = assertIs<Resolution.Playable>(resolver(service, listOf(door("first"))).resolve(id, PlaybackWish(), streamFirst = true))
        assertEquals("https://media.example/all.m3u8", result.info.hlsManifestUrl)
        assertTrue(service.mediaRequests.isEmpty(), "no link was checked")
    }

    @Test
    fun aHalfwayCheckThatCantGetThroughIsNoRefusal() = test {
        val service = Service(mapOf("FIRST" to playable), wholeFiles = false, halfwayUnreachable = true)
        val result = assertIs<Resolution.Playable>(resolver(service, listOf(door("first"), door("second"))).resolve(id, PlaybackWish()))
        assertTrue(result.wholeFile)
        assertEquals("first", result.door.key)
    }

    @Test
    fun deadConnectionsEverywhereIsNothingWorked() = test {
        val result = resolver(Service(emptyMap()), listOf(door("first"), door("second"))).resolve(id, PlaybackWish())
        assertEquals(2, assertIs<Resolution.NothingWorked>(result).attempts.size)
    }

    private companion object {
        /** A stand-in player script with the real one's outline: it reverses `n` and signatures. */
        const val PLAYER = """var _yt_player={};(function(g){var window=this;var p={signatureTimestamp:20727};
var Link=function(u){this.p={};var q=u.split("?")[1]||"";var self=this;q.split("&").forEach(function(kv){var a=kv.split("=");self.p[a[0]]=a[1]})};
Link.prototype.set=function(k,v){this.p[k]=v};Link.prototype.get=function(k){return this.p[k]};
var flip=function(s){return s.split("").reverse().join("")};
var Qz;Qz=function(N,L,v){L=L===void 0?"":L;v=v===void 0?"":v;N=new Link(N,!0);N.set("alr","yes");N.p.n&&N.set("n",flip(N.p.n));v&&N.set(L,flip(v));return N};
})(_yt_player);"""
    }

    @Test
    fun aLiveBroadcastPlaysFromItsLiveAddress() = test {
        val service = Service(mapOf("FIRST" to live(manifest = false), "SECOND" to live(manifest = true)))
        val result = assertIs<Resolution.Live>(resolver(service, listOf(door("first"), door("second"))).resolve(id, PlaybackWish()))
        assertEquals("https://media.example/live.m3u8", result.manifest)
        assertEquals("second", result.door.key)
        assertEquals("agent-second", result.userAgent)
        assertEquals("live, but no live address", result.attempts.single().outcome)
    }

    @Test
    fun aLiveBroadcastCantBeKept() = test {
        val service = Service(mapOf("FIRST" to live(manifest = true)))
        val result = resolver(service, listOf(door("first"))).resolve(id, PlaybackWish(), audioOnly = true)
        assertIs<Resolution.NothingWorked>(result)
        assertEquals("live: can't be kept", result.attempts.single().outcome)
    }
}
