package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class StreamCheckTest {

    private var sent: HttpRequestData? = null

    private fun answering(status: HttpStatusCode) =
        StreamCheck(Http(MockEngine { request -> sent = request; respond("ab", status) }))

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @Test
    fun aLinkThatSendsBytesWorks() = test {
        assertEquals(StreamCheck.Outcome.Works, answering(HttpStatusCode.PartialContent).check("https://media.example/1", "agent"))
        assertEquals("bytes=0-1", sent!!.headers[HttpHeaders.Range])
        assertEquals("agent", sent!!.headers[HttpHeaders.UserAgent])
    }

    @Test
    fun canCheckFurtherIn() = test {
        answering(HttpStatusCode.PartialContent).check("https://media.example/1", "agent", fromByte = 5_000_000)
        assertEquals("bytes=5000000-5000001", sent!!.headers[HttpHeaders.Range])
    }

    @Test
    fun aRefusedLinkSaysHow() = test {
        assertEquals(
            StreamCheck.Outcome.Refused(403),
            answering(HttpStatusCode.Forbidden).check("https://media.example/1", "agent"),
        )
    }

    @Test
    fun aDeadServerIsUnreachable() = test {
        val check = StreamCheck(Http(MockEngine { error("connection reset") }))
        assertIs<StreamCheck.Outcome.Unreachable>(check.check("https://media.example/1", "agent"))
    }
}
