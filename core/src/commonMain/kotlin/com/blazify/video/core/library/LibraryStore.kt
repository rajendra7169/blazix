package com.blazify.video.core.library

import com.blazify.video.core.net.EngineJson
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Everything the person keeps: what they watched, liked and saved, and who they follow. Newest first. */
@Serializable
data class LibraryState(
    val history: List<SavedVideo> = emptyList(),
    val liked: List<SavedVideo> = emptyList(),
    val watchLater: List<SavedVideo> = emptyList(),
    val subscriptions: List<SavedChannel> = emptyList(),
    val playlists: List<SavedPlaylist> = emptyList(),
    /** What the person searched for, newest first. */
    val searches: List<String> = emptyList(),
) {
    fun isLiked(id: String): Boolean = liked.any { it.id == id }

    fun isInWatchLater(id: String): Boolean = watchLater.any { it.id == id }

    fun isSubscribed(channelId: String): Boolean = subscriptions.any { it.id == channelId }

    fun isSaved(playlistId: String): Boolean = playlists.any { it.id == playlistId }

    /** Where the person stopped in [id], in seconds, or 0. */
    fun positionOf(id: String): Long = history.firstOrNull { it.id == id }?.positionSeconds ?: 0

    /** Videos started and not finished, most recent first, for "Continue watching". */
    val unfinished: List<SavedVideo> get() = history.filter { it.isUnfinished && !it.isShort }
}

/**
 * Keeps the library on the device, with no account: the history, likes, watch
 * later, subscriptions and saved playlists. Like the look-and-feel choices it
 * is one JSON value in the platform's own settings storage, so it reads the
 * same on every platform, and a value that can't be read starts empty.
 */
class LibraryStore(private val settings: Settings, private val now: () -> Long) {

    /** A store in the platform's own settings storage. */
    @OptIn(ExperimentalTime::class)
    constructor() : this(Settings(), { Clock.System.now().toEpochMilliseconds() })

    private val state = MutableStateFlow(load())
    private val watchers = mutableListOf<(LibraryState) -> Unit>()

    /** The library as a flow, for platforms that collect flows. */
    val library: StateFlow<LibraryState> = state.asStateFlow()

    val current: LibraryState get() = state.value

    /** Puts [video] at the top of the history, keeping where it was stopped unless [positionSeconds] says otherwise. */
    fun watched(video: SavedVideo, positionSeconds: Long? = null) = change { library ->
        val before = library.history.firstOrNull { it.id == video.id }
        val entry = video.copy(
            positionSeconds = positionSeconds ?: before?.positionSeconds ?: video.positionSeconds,
            lengthSeconds = video.lengthSeconds ?: before?.lengthSeconds,
            at = now(),
        )
        library.copy(history = (listOf(entry) + library.history.filter { it.id != video.id }).take(HISTORY_SIZE))
    }

    /** Notes where [id] was stopped, if it is in the history. A [lengthSeconds] of 0 means it isn't known. */
    fun progress(id: String, positionSeconds: Long, lengthSeconds: Long) = change { library ->
        library.copy(
            history = library.history.map {
                if (it.id == id) it.copy(positionSeconds = positionSeconds, lengthSeconds = lengthSeconds.takeIf { s -> s > 0 } ?: it.lengthSeconds) else it
            },
        )
    }

    /** Remembers [query] as the newest search. */
    fun searched(query: String) = change { library ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@change library
        library.copy(searches = (listOf(trimmed) + library.searches.filter { !it.equals(trimmed, ignoreCase = true) }).take(SEARCHES_SIZE))
    }

    fun forgetSearch(query: String) = change { it.copy(searches = it.searches.filter { saved -> saved != query }) }

    fun removeFromHistory(id: String) = change { it.copy(history = it.history.filter { video -> video.id != id }) }

    fun clearHistory() = change { it.copy(history = emptyList()) }

    fun toggleLike(video: SavedVideo) = change { it.copy(liked = toggled(it.liked, video.copy(at = now())) { saved -> saved.id }) }

    fun toggleWatchLater(video: SavedVideo) =
        change { it.copy(watchLater = toggled(it.watchLater, video.copy(at = now())) { saved -> saved.id }) }

    fun toggleSubscription(channel: SavedChannel) =
        change { it.copy(subscriptions = toggled(it.subscriptions, channel.copy(at = now())) { saved -> saved.id }) }

    fun togglePlaylist(playlist: SavedPlaylist) =
        change { it.copy(playlists = toggled(it.playlists, playlist.copy(at = now())) { saved -> saved.id }) }

    /**
     * Calls [onChange] with the library now and again after every change,
     * until the returned handle is closed. For platforms that don't collect
     * flows, such as the iPhone app.
     */
    fun watch(onChange: (LibraryState) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(state.value)
        return AutoCloseable { watchers -= onChange }
    }

    private fun change(edit: (LibraryState) -> LibraryState) {
        val next = edit(state.value)
        if (next == state.value) return
        settings.putString(KEY, EngineJson.encodeToString(LibraryState.serializer(), next))
        state.value = next
        watchers.toList().forEach { it(next) }
    }

    private fun load(): LibraryState =
        settings.getStringOrNull(KEY)
            ?.let { runCatching { EngineJson.decodeFromString(LibraryState.serializer(), it) }.getOrNull() }
            ?: LibraryState()

    private companion object {
        const val KEY = "library"

        /** Enough to find last month's videos again without the stored value growing without end. */
        const val HISTORY_SIZE = 500
        const val SEARCHES_SIZE = 20
    }
}

/** [list] without [entry] if it was in it, else with [entry] first. */
private fun <T> toggled(list: List<T>, entry: T, key: (T) -> String): List<T> =
    if (list.any { key(it) == key(entry) }) list.filter { key(it) != key(entry) } else listOf(entry) + list
