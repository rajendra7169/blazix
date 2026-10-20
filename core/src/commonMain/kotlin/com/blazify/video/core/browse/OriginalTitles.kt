package com.blazify.video.core.browse

import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.settings.PreferencesStore
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * The titles videos were given by their makers. The service translates some titles into the viewer's
 * language, in its lists and on a video's page alike, but its player always answers with the title as it
 * was written. Once both are known for a video, as when it is opened and plays, a title that differs is
 * kept here, by the video's id, so its page, the library's lists and any feed it comes up in again can
 * show it as made without asking for anything more. Those of videos opened while nothing watched is kept,
 * as in incognito, stay only until the app closes. The newest [MOST] are kept.
 */
class OriginalTitles internal constructor(private val settings: Settings) {
    private val lock = Mutex()

    // What each side said lately, waiting for the other: the player's title, and the page's.
    private val fromPlayer = LinkedHashMap<String, String>()
    private val fromPage = LinkedHashMap<String, String>()

    private var kept: Map<String, String> = load()
    private var session: Map<String, String> = emptyMap()
    private val state = MutableStateFlow(kept)
    private val watchers = mutableListOf<(Map<String, String>) -> Unit>()
    private var preferences: PreferencesStore? = null

    /** Each video's title as its maker wrote it, by id, where that differs from the one the service shows. */
    val titles: StateFlow<Map<String, String>> = state.asStateFlow()

    /** The video [id]'s title as its maker wrote it, when it is known to differ from the one shown. */
    fun of(id: String): String? = state.value[id]

    /** Calls [onChange] now and whenever a title is learnt, until the returned handle is closed. For the iPhone app. */
    fun watch(onChange: (Map<String, String>) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(state.value)
        return AutoCloseable { watchers -= onChange }
    }

    /** Keeps the titles across restarts only while [preferences] keep what is watched. */
    fun follow(preferences: PreferencesStore) {
        this.preferences = preferences
    }

    /** Forgets every title learnt, as when history is cleared. */
    fun clear() {
        kept = emptyMap()
        session = emptyMap()
        settings.remove(KEY)
        publish()
    }

    internal suspend fun heardFromPlayer(id: String, title: String) = heard(id, player = title)

    internal suspend fun heardFromPage(id: String, title: String) = heard(id, page = title)

    private suspend fun heard(id: String, player: String? = null, page: String? = null) {
        val changed = lock.withLock {
            player?.let { fromPlayer.keep(id, it) }
            page?.let { fromPage.keep(id, it) }
            val made = fromPlayer[id] ?: return
            val shown = fromPage[id] ?: return
            if (preferences?.current?.keepsHistory != false) {
                val next = withOriginal(kept, id, made, shown, MOST)
                session = session - id
                if (next == kept) false else true.also { kept = next }
            } else {
                val next = withOriginal(session, id, made, shown, MOST)
                if (next == session) false else true.also { session = next }
            }
        }
        if (!changed) return
        if (preferences?.current?.keepsHistory != false) settings.putString(KEY, EngineJson.encodeToString(SERIALIZER, kept))
        publish()
    }

    private fun publish() {
        val all = kept + session
        state.value = all
        watchers.toList().forEach { it(all) }
    }

    private fun LinkedHashMap<String, String>.keep(id: String, title: String) {
        remove(id)
        put(id, title)
        while (size > PAIRED) remove(keys.first())
    }

    private fun load(): Map<String, String> =
        settings.getStringOrNull(KEY)?.let { runCatching { EngineJson.decodeFromString(SERIALIZER, it) }.getOrNull() }.orEmpty()

    companion object {
        /** How many titles are kept, the newest first to stay. */
        const val MOST = 1000

        private const val KEY = "original-titles"
        private const val PAIRED = 64
        private val SERIALIZER = MapSerializer(String.serializer(), String.serializer())
    }
}

/**
 * [known] with what is learnt of the video [id]: the title it was [made] with kept, newest last, when it
 * differs from the one [shown], and let go when the two are the same after all; at most [most] kept.
 */
internal fun withOriginal(known: Map<String, String>, id: String, made: String, shown: String, most: Int): Map<String, String> {
    val title = made.trim()
    if (title.isEmpty() || shown.isBlank()) return known
    if (title == shown.trim()) return if (id in known) known - id else known
    if (known[id] == title) return known
    val next = LinkedHashMap(known)
    next.remove(id)
    next[id] = title
    while (next.size > most) next.remove(next.keys.first())
    return next
}
