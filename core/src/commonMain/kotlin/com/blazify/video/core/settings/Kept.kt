package com.blazify.video.core.settings

import com.blazify.video.core.net.EngineJson
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer

/**
 * One value kept across restarts as JSON in the platform's own settings
 * storage, which tells everyone watching when it changes. Every store in the
 * engine keeps its value this way, so a newer app can add fields and an older
 * value still reads, and a value that can't be read falls back instead of
 * failing the app.
 */
internal class Kept<T>(
    private val settings: Settings,
    private val key: String,
    private val serializer: KSerializer<T>,
    private val fallback: () -> T,
) {
    private val state = MutableStateFlow(load())
    private val watchers = mutableListOf<(T) -> Unit>()

    val flow: StateFlow<T> = state.asStateFlow()

    val value: T get() = state.value

    /** Saves [next] and tells the watchers, unless nothing changed. */
    fun set(next: T) {
        if (next == state.value) return
        if (next == null) settings.remove(key) else settings.putString(key, EngineJson.encodeToString(serializer, next))
        state.value = next
        watchers.toList().forEach { it(next) }
    }

    fun change(edit: (T) -> T) = set(edit(state.value))

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (T) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(state.value)
        return AutoCloseable { watchers -= onChange }
    }

    private fun load(): T =
        settings.getStringOrNull(key)?.let { runCatching { EngineJson.decodeFromString(serializer, it) }.getOrNull() } ?: fallback()
}
