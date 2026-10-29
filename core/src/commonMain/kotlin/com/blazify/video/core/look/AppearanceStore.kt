package com.blazify.video.core.look

import com.blazify.video.core.settings.Kept
import com.blazify.video.core.settings.appSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.StateFlow

/**
 * Keeps the look-and-feel choices across restarts, in the platform's own
 * settings storage, and tells everyone watching when they change.
 */
class AppearanceStore(settings: Settings) {

    /** A store in the platform's own settings storage. */
    constructor() : this(appSettings())

    private val kept = Kept(settings, "appearance", Appearance.serializer()) { Appearance() }

    /** The choices as a flow, for platforms that collect flows. */
    val appearance: StateFlow<Appearance> = kept.flow

    val current: Appearance get() = kept.value

    fun update(change: (Appearance) -> Appearance) = kept.change(change)

    /**
     * Calls [onChange] with the current choices now and again after every
     * change, until the returned handle is closed. For platforms that don't
     * collect flows, such as the iPhone app.
     */
    fun watch(onChange: (Appearance) -> Unit): AutoCloseable = kept.watch(onChange)
}
