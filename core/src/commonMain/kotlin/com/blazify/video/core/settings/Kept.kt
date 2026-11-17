package com.blazify.video.core.settings

import com.blazify.video.core.net.EngineJson
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

/**
 * One value kept across restarts as JSON in the platform's own settings
 * storage, which tells everyone watching when it changes. Every store in the
 * engine keeps its value this way, so a newer app can add fields and an older
 * value still reads, and a value that can't be read falls back instead of
 * failing the app.
 *
 * Changes may come from several threads at once, as a download moving along while the person pauses or
 * deletes it: each change is made to the value as it is at that moment, so none is lost, and the value is
 * saved and told in order, the newest last.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class Kept<T>(
    private val settings: Settings,
    private val key: String,
    private val serializer: KSerializer<T>,
    private val fallback: () -> T,
) {
    private val state = MutableStateFlow(load())
    private val watchers = MutableStateFlow<List<(T) -> Unit>>(emptyList())

    /** Changes waiting to be saved and told; whoever finds none waiting does the telling, for every change. */
    private val waiting = AtomicInt(0)

    /** The value last saved and told, touched only by whoever is telling. */
    private var told: T = state.value

    val flow: StateFlow<T> = state.asStateFlow()

    val value: T get() = state.value

    /** Saves [next] and tells the watchers, unless nothing changed. */
    fun set(next: T) = change { next }

    /**
     * Makes [edit] to the value as it is now, again if another change got in first, then saves it and tells
     * the watchers. [edit] may run more than once, so it only works out the new value.
     */
    fun change(edit: (T) -> T) {
        while (true) {
            val before = state.value
            val next = edit(before)
            if (next == before) return
            if (state.compareAndSet(before, next)) break
        }
        tell()
    }

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (T) -> Unit): AutoCloseable {
        watchers.update { it + onChange }
        onChange(state.value)
        return AutoCloseable { watchers.update { list -> list - onChange } }
    }

    /**
     * Saves and tells the value as it is now. One caller at a time does it, going round again while more
     * changes came in meanwhile, so the last value saved and told is always the newest; a watcher that
     * changes the value from inside its call is told of that once it returns.
     */
    private fun tell() {
        if (waiting.fetchAndIncrement() > 0) return
        try {
            while (true) {
                val asked = waiting.load()
                val now = state.value
                if (now != told) {
                    if (now == null) settings.remove(key) else settings.putString(key, EngineJson.encodeToString(serializer, now))
                    told = now
                    watchers.value.forEach { it(now) }
                }
                if (waiting.compareAndSet(asked, 0)) return
            }
        } catch (e: Throwable) {
            // A watcher that failed mustn't stop every later change from being told.
            waiting.store(0)
            throw e
        }
    }

    private fun load(): T =
        settings.getStringOrNull(key)?.let { runCatching { EngineJson.decodeFromString(serializer, it) }.getOrNull() } ?: fallback()
}
