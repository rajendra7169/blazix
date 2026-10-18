package com.blazify.video.core.net

import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals

class HttpTest {

    @Serializable
    private data class Answer(val title: String, val seconds: Int)

    // The client's timeouts must run on real time: the test scheduler would
    // otherwise skip straight past them and time every request out.
    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private fun answering(status: HttpStatusCode, body: String) = Http(
        MockEngine {
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )

    @Test
    fun readsJsonAndSkipsFieldsItDoesNotKnow() = test {
        val http = answering(HttpStatusCode.OK, """{"title":"A test","seconds":42,"somethingNew":[1,2]}""")
        assertEquals(Answer("A test", 42), http.client.get("https://example.com").body<Answer>())
    }

    @Test
    fun aRefusalIsReturnedNotThrown() = test {
        val http = answering(HttpStatusCode.Forbidden, "{}")
        assertEquals(HttpStatusCode.Forbidden, http.client.get("https://example.com").status)
    }
}
