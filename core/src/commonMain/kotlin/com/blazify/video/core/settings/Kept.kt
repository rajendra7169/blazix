package com.blazify.video.core.settings

import com.blazify.video.core.net.EngineJson
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
 *
 * A large value changed often, as the library is while a video plays, can be kept with [saveAway]: the
 * value and its watchers change at once, but working it into JSON and writing it is done away from the
 * caller, so the screen's own thread never waits for it. Several changes close together are written once,
 * the newest, and [saveNow] writes whatever is still waiting, as the app goes into the background.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class Kept<T>(
    private val settings: Settings,
    private val key: String,
    private val serializer: KSerializer<T>,
    private val saveAway: Boolean = false,
    private val fallback: () -> T,
) {
    private val state = MutableStateFlow(load())
    private val watchers = MutableStateFlow<List<(T) -> Unit>>(emptyList())

    /** Changes waiting to be saved and told; whoever finds none waiting does the telling, for every change. */
    private val waiting = AtomicInt(0)

    /** The value last told, touched only by whoever is telling. */
    private var told: T = state.value

    /** Saves waiting; whoever finds none waiting does the saving, for every one, as with [waiting]. */
    private val saves = AtomicInt(0)

    /** Whether a save away from the caller is on its way and will see any change made before it starts. */
    private val queued = AtomicInt(0)

    /** The value last saved, touched only by whoever is saving. */
    private var saved: T = state.value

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
     * Writes the value as it is now, if it isn't written yet. Safe from any thread: one caller at a time
     * writes, going round again while more changes came in meanwhile, so the last value written is always
     * the newest. A caller that finds another writing waits for it, as it goes round once more for this ask.
     */
    fun saveNow() {
        if (saves.fetchAndIncrement() > 0) {
            // A write takes moments; the one going on reads the value again before it lets go.
            while (saves.load() != 0) Unit
            return
        }
        try {
            while (true) {
                val asked = saves.load()
                val now = state.value
                if (now != saved) {
                    if (now == null) settings.remove(key) else settings.putString(key, EngineJson.encodeToString(serializer, now))
                    saved = now
                }
                if (saves.compareAndSet(asked, 0)) return
            }
        } catch (e: Throwable) {
            saves.store(0)
            throw e
        }
    }

    /** Has the value written soon, away from the caller, once for any number of changes made before it starts. */
    private fun saveSoon() {
        if (!queued.compareAndSet(0, 1)) return
        writer.launch {
            queued.store(0)
            runCatching { saveNow() }
        }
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
                    if (saveAway) saveSoon() else saveNow()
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

    private companion object {
        /** Where values kept with saveAway are written: one at a time, off every screen's thread. */
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    }
}
