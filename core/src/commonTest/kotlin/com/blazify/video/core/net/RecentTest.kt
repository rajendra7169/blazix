package com.blazify.video.core.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RecentTest {

    private var clock = 0L
    private val recent = Recent<String, String>(size = 2, keepMs = 1000, now = { clock })

    @Test
    fun anAnswerIsKeptForAWhileThenAskedAgain() = runTest {
        var asked = 0
        suspend fun page() = recent.get("a") { asked++; "page $asked" }
        assertEquals("page 1", page())
        clock = 999
        assertEquals("page 1", page())
        clock = 1000
        assertEquals("page 2", page())
    }

    @Test
    fun askingForWhatIsOnItsWayWaitsForThatAnswer() = runTest {
        val gate = CompletableDeferred<Unit>()
        var asked = 0
        val first = async { recent.get("a") { asked++; gate.await(); "page" } }
        val second = async { recent.get("a") { asked++; "other" } }
        gate.complete(Unit)
        assertEquals("page", first.await())
        assertEquals("page", second.await())
        assertEquals(1, asked)
    }

    @Test
    fun onlyTheNewestAreKeptAndNoAnswerIsNotKept() = runTest {
        recent.get("a") { "A" }
        recent.get("b") { "B" }
        recent.get("c") { "C" }
        assertEquals("A again", recent.get("a") { "A again" })
        recent.get("d") { null }
        assertEquals("D", recent.get("d") { "D" })
    }
}
