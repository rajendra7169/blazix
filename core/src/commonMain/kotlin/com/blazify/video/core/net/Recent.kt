package com.blazify.video.core.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Answers kept for a while, so a page opened again, or looked up ahead of
 * time, shows at once instead of loading. Asking for something already on its
 * way waits for that answer rather than asking twice. Keeps at most [size]
 * answers, each for [keepMs].
 */
internal class Recent<K : Any, V : Any>(private val size: Int, private val keepMs: Long, private val now: () -> Long) {
    private val kept = LinkedHashMap<K, Pair<V, Long>>()
    private val asking = HashMap<K, CompletableDeferred<V?>>()
    private val lock = Mutex()

    suspend fun get(key: K, fetch: suspend () -> V?): V? {
        var mine: CompletableDeferred<V?>? = null
        val waiting = lock.withLock {
            kept[key]?.let { (value, at) -> if (now() - at < keepMs) return value }
            asking[key] ?: CompletableDeferred<V?>().also {
                asking[key] = it
                mine = it
            }
        }
        val asked = mine ?: return waiting.await()
        val value = try {
            fetch()
        } catch (e: Throwable) {
            // Those waiting are let go first and the slot cleared even when this one was cancelled, as the lock can
            // refuse a cancelled caller, which left them waiting for good.
            asked.complete(null)
            withContext(NonCancellable) { lock.withLock { asking.remove(key) } }
            throw e
        }
        lock.withLock {
            asking.remove(key)
            if (value != null) {
                kept.remove(key)
                kept[key] = value to now()
                while (kept.size > size) kept.remove(kept.keys.first())
            }
        }
        asked.complete(value)
        return value
    }

    /** Lets go of what is kept for [key], such as a page just changed, so the next ask reads it afresh. */
    suspend fun forget(key: K) {
        lock.withLock { kept.remove(key) }
    }
}
