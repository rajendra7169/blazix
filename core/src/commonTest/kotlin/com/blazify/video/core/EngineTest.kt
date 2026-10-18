package com.blazify.video.core

import com.blazify.video.core.net.Http
import com.blazify.video.core.video.PlaybackWish
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNull

class EngineTest {

    @Test
    fun somethingThatIsNotAVideoAsksNothing() = runTest {
        val engine = Engine(Http(MockEngine { error("nothing should be asked") }), null)
        assertNull(engine.resolve("https://example.com/hello", PlaybackWish()))
        assertNull(engine.resolve("", PlaybackWish()))
    }
}
