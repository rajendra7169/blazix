package com.blazify.video.core.script

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A script that threw, wouldn't compile, or ran past its time limit. */
class ScriptFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Runs JavaScript, the same on every platform: one small embedded engine, with
 * no web view and nothing to install. It is used to run the service's own
 * player functions, so a script that was loaded once keeps its globals for
 * every later call.
 *
 * The engine handles one call at a time, so calls queue up. A runaway script is
 * stopped after [timeoutMillis].
 */
class ScriptRunner(private val timeoutMillis: Long = 10_000) : AutoCloseable {

    private val lock = Mutex()
    private var engine: QuickJs? = null

    /** Runs [source] for its side effects, such as defining functions for later calls. */
    suspend fun load(source: String) {
        run<Any?>(source)
    }

    /** Evaluates [expression] and returns its result as text, or null when it is null or undefined. */
    suspend fun text(expression: String): String? = run<Any?>(expression)?.toString()

    private suspend inline fun <reified T> run(code: String): T = lock.withLock {
        val js = engine ?: QuickJs.create(Dispatchers.Default).also {
            it.evaluationTimeoutMillis = timeoutMillis
            engine = it
        }
        try {
            js.evaluate<T>(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: QuickJsException) {
            throw ScriptFailure(e.message ?: "script failed", e)
        }
    }

    override fun close() {
        engine?.close()
        engine = null
    }
}
