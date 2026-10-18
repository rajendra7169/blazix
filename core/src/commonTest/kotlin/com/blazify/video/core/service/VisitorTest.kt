package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VisitorTest {

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun fetchesTheIdOnceAndReusesIt() = test {
        var asked = 0
        val visitor = Visitor(Http(MockEngine { request ->
            asked++
            assertEquals("/youtubei/v1/visitor_id", request.url.encodedPath)
            respond("""{"responseContext":{"visitorData":"visitor-$asked"}}""", HttpStatusCode.OK, json)
        }))
        assertEquals("visitor-1", visitor.id())
        assertEquals("visitor-1", visitor.id())
        assertEquals(1, asked)
    }

    @Test
    fun aForgottenIdIsFetchedAgain() = test {
        var asked = 0
        val visitor = Visitor(Http(MockEngine {
            asked++
            respond("""{"responseContext":{"visitorData":"visitor-$asked"}}""", HttpStatusCode.OK, json)
        }))
        visitor.id()
        visitor.forget()
        assertEquals("visitor-2", visitor.id())
    }

    @Test
    fun noIdWhenTheServiceGivesNone() = test {
        assertNull(Visitor(Http(MockEngine { respondError(HttpStatusCode.Forbidden) })).id())
        assertNull(Visitor(Http(MockEngine { respond("{}", HttpStatusCode.OK, json) })).id())
    }
}
