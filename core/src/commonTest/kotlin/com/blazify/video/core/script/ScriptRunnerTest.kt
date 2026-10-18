package com.blazify.video.core.script

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ScriptRunnerTest {

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @Test
    fun evaluatesToText() = test {
        ScriptRunner().use { js ->
            assertEquals("3", js.text("1 + 2"))
            assertEquals("cba", js.text("'abc'.split('').reverse().join('')"))
            assertNull(js.text("undefined"))
        }
    }

    @Test
    fun keepsWhatALoadedScriptDefines() = test {
        ScriptRunner().use { js ->
            js.load("var shift = function (s) { return s.slice(2) + s.slice(0, 2); };")
            assertEquals("cdeab", js.text("shift('abcde')"))
        }
    }

    @Test
    fun aThrowingScriptIsAFailure() = test {
        ScriptRunner().use { js ->
            assertFailsWith<ScriptFailure> { js.text("undefinedFunction()") }
            assertFailsWith<ScriptFailure> { js.load("this is not javascript") }
            assertEquals("2", js.text("1 + 1"), "the engine still works after a failure")
        }
    }

    @Test
    fun aRunawayScriptIsStopped() = test {
        ScriptRunner(timeoutMillis = 200).use { js ->
            assertFailsWith<ScriptFailure> { js.text("while (true) {}") }
        }
    }
}
