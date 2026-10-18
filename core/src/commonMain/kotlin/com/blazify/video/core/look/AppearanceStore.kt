package com.blazify.video.core.look

import com.blazify.video.core.net.EngineJson
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the look-and-feel choices across restarts, in the platform's own
 * settings storage, and tells everyone watching when they change.
 *
 * The choices are stored as one JSON value, so a newer app can add choices and
 * an older value still reads. A value that can't be read falls back to the
 * defaults rather than failing the app.
 */
class AppearanceStore(private val settings: Settings) {

    /** A store in the platform's own settings storage. */
    constructor() : this(Settings())

    private val state = MutableStateFlow(load())
    private val watchers = mutableListOf<(Appearance) -> Unit>()

    /** The choices as a flow, for platforms that collect flows. */
    val appearance: StateFlow<Appearance> = state.asStateFlow()

    val current: Appearance get() = state.value

    fun update(change: (Appearance) -> Appearance) {
        val next = change(state.value)
        if (next == state.value) return
        settings.putString(KEY, EngineJson.encodeToString(Appearance.serializer(), next))
        state.value = next
        watchers.toList().forEach { it(next) }
    }

    /**
     * Calls [onChange] with the current choices now and again after every
     * change, until the returned handle is closed. For platforms that don't
     * collect flows, such as the iPhone app.
     */
    fun watch(onChange: (Appearance) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(state.value)
        return AutoCloseable { watchers -= onChange }
    }

    private fun load(): Appearance =
        settings.getStringOrNull(KEY)
            ?.let { runCatching { EngineJson.decodeFromString(Appearance.serializer(), it) }.getOrNull() }
            ?: Appearance()

    private companion object {
        const val KEY = "appearance"
    }
}
