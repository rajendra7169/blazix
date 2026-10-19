package com.blazify.video.core.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The last few things that went wrong talking to the service, newest first, so a
 * screen that couldn't load can say why when asked. Kept in memory only.
 */
object Trouble {
    private const val KEEP = 20
    private val notes = MutableStateFlow<List<String>>(emptyList())

    /** What went wrong lately, newest first. */
    val recent: List<String> get() = notes.value

    /** The latest problem, or null when nothing has gone wrong. */
    val last: String? get() = notes.value.firstOrNull()

    internal fun note(what: String) {
        notes.update { (listOf(what) + it).take(KEEP) }
        Diagnostics.warn("service", what)
    }
}
