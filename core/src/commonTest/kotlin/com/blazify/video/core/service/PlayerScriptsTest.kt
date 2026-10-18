package com.blazify.video.core.service

import com.blazify.video.core.net.Http
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class PlayerScriptsTest {

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @Test
    fun findsThePlayerIdWithOrWithoutEscapedSlashes() {
        assertEquals("1a2b3c4d", findPlayerId("""var scriptUrl = 'https:\/\/www.youtube.com\/s\/player\/1a2b3c4d\/www-widgetapi.vflset\/www-widgetapi.js';"""))
        assertEquals("1a2b3c4d", findPlayerId(""""jsUrl":"/s/player/1a2b3c4d/player_ias.vflset/en_US/base.js""""))
        assertNull(findPlayerId("nothing here"))
    }

    @Test
    fun findsTheSignatureTimestamp() {
        assertEquals(20727, findSignatureTimestamp("""a=1;var b={signatureTimestamp:20727,c:2}"""))
        assertEquals(20727, findSignatureTimestamp("""x.sts : 20727 ,"""))
        assertNull(findSignatureTimestamp("""sts:12"""))
    }

    @Test
    fun fetchesTheCurrentScriptOnce() = test {
        var scriptFetches = 0
        val scripts = PlayerScripts(Http(MockEngine { request ->
            when (request.url.encodedPath) {
                "/iframe_api" -> respond("""scriptUrl='https:\/\/www.youtube.com\/s\/player\/1a2b3c4d\/www-widgetapi.vflset'""")
                "/s/player/1a2b3c4d/player_ias.vflset/en_US/base.js" -> {
                    scriptFetches++
                    respond("""var player={signatureTimestamp:20727};""")
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }))

        val first = assertNotNull(scripts.current())
        assertEquals("1a2b3c4d", first.id)
        assertEquals(20727, first.signatureTimestamp)
        assertSame(first, scripts.current())
        assertEquals(1, scriptFetches)
    }

    @Test
    fun aMissingScriptIsNull() = test {
        val scripts = PlayerScripts(Http(MockEngine { respondError(HttpStatusCode.NotFound) }))
        assertNull(scripts.current())
    }
}
