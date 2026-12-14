package com.blazify.video.core.library

import com.blazify.video.core.account.AccountLibrary
import com.blazify.video.core.settings.appSettings
import com.blazify.video.core.settings.Kept
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.StateFlow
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
    /** The playlists the person made, newest first. */
    val myPlaylists: List<MyPlaylist> = emptyList(),
    /** Videos the person said they aren't interested in, by id. Feeds leave them out. */
    val hiddenVideos: List<String> = emptyList(),
    /** Channels the person asked not to be recommended, by id. Feeds leave their videos out. */
    val hiddenChannels: List<String> = emptyList(),
    /**
     * Seconds spent watching on each day, by the day's number counted from the
     * first of January 1970 in the person's own time. Only the last five weeks.
     */
    val watchedSeconds: Map<Long, Long> = emptyMap(),
    /** Seconds of videos the person marked, with their notes, newest first. */
    val moments: List<Moment> = emptyList(),
    /** Groups of the channels followed, such as News or Music, for the subscriptions feed. */
    val groups: List<ChannelGroup> = emptyList(),
    /** Sounds of short videos the person saved, newest first. */
    val sounds: List<SavedSound> = emptyList(),
    /**
     * Seconds spent watching in each hour of the last eight days, by the hour's
     * number: the day's number times 24, plus the hour of the day from 0 to 23.
     */
    val watchedHours: Map<Long, Long> = emptyMap(),
    /** Seconds of [watchedSeconds] that were short videos, by day, for their own daily limit. */
    val shortsSeconds: Map<Long, Long> = emptyMap(),
    /**
     * The newest videos of the signed-in account's history when it was last looked at, by id, newest
     * first, so the next look can tell what another device watched since.
     */
    val accountHistoryHead: List<String> = emptyList(),
) {
    fun isSoundSaved(key: String): Boolean = sounds.any { it.key == key }

    /** The moments marked in the video [id], in the order they come in it. */
    fun momentsOf(id: String): List<Moment> = moments.filter { it.videoId == id }.sortedBy { it.atMs }

    /** Seconds watched on [day]. */
    fun watchedOn(day: Long): Long = watchedSeconds[day] ?: 0

    /** Seconds watched in the seven days that end with [day]. */
    fun watchedInWeekTo(day: Long): Long = (day - 6..day).sumOf { watchedOn(it) }

    /** Seconds watched in each of the 24 hours of [day], from midnight. */
    fun watchedByHour(day: Long): List<Long> = (0 until 24).map { watchedHours[day * 24 + it] ?: 0 }

    /** Seconds watched on each of the [count] days that end with [day], the oldest first. */
    fun watchedDays(day: Long, count: Int = 7): List<Long> = (day - count + 1..day).map { watchedOn(it) }

    /** Seconds of short videos watched on [day]. */
    fun shortsOn(day: Long): Long = shortsSeconds[day] ?: 0

    /**
     * Seconds watched on an average day of the [days] days that end with [day].
     * Days before watching was first counted, such as before the app was put
     * on, don't pull the average down.
     */
    fun dailyAverage(day: Long, days: Int = 7): Long {
        val first = watchedSeconds.keys.minOrNull() ?: return 0
        val counted = (day - first + 1).coerceIn(1, days.toLong())
        return (day - counted + 1..day).sumOf { watchedOn(it) } / counted
    }

    /** Whether a feed should leave out the video [id] from the channel [channelId]. */
    fun isHidden(id: String, channelId: String?): Boolean = id in hiddenVideos || (channelId != null && channelId in hiddenChannels)

    fun myPlaylist(id: String): MyPlaylist? = myPlaylists.firstOrNull { it.id == id }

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
class LibraryStore(settings: Settings, private val now: () -> Long) {

    /** A store in the platform's own settings storage. */
    @OptIn(ExperimentalTime::class)
    constructor() : this(appSettings(), { Clock.System.now().toEpochMilliseconds() })

    // Saved away from the caller: where a video was left is noted every few seconds while it plays, and
    // writing a long history each time held the screen's thread up.
    private val kept = Kept(settings, KEY, LibraryState.serializer(), saveAway = true) { LibraryState() }

    /** The library as a flow, for platforms that collect flows. */
    val library: StateFlow<LibraryState> = kept.flow

    val current: LibraryState get() = kept.value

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

    fun clearSearches() = change { it.copy(searches = emptyList()) }

    /**
     * Fills in the title and channel of the video [id] wherever it was kept without them,
     * as a video opened from a link is, once its page has said what they are.
     */
    fun describe(id: String, title: String, channelName: String?, channelId: String?) =
        describeVideos(listOf(SavedVideo(id, title, channelName = channelName, channelId = channelId)))

    /**
     * Fills in the title and channel of each of [named], matched by id, wherever it was kept without
     * them: in history, likes, Watch later and the person's own playlists, as in one made from links.
     */
    fun describeVideos(named: List<SavedVideo>) = change { library ->
        val known = named.filter { it.title.isNotBlank() }.associateBy { it.id }
        if (known.isEmpty()) return@change library
        fun SavedVideo.filled(): SavedVideo {
            val found = known[id]
            return if (found != null && title.isBlank()) {
                copy(title = found.title, channelName = found.channelName ?: channelName, channelId = found.channelId ?: channelId)
            } else {
                this
            }
        }
        library.copy(
            history = library.history.map { it.filled() },
            liked = library.liked.map { it.filled() },
            watchLater = library.watchLater.map { it.filled() },
            myPlaylists = library.myPlaylists.map { playlist ->
                if (playlist.videos.none { it.id in known && it.title.isBlank() }) playlist else playlist.copy(videos = playlist.videos.map { it.filled() })
            },
        )
    }

    /** Counts [seconds] more of watching on [day], the local day's number from 1970, letting go of days over five weeks old. */
    fun addWatchTime(day: Long, seconds: Long) = countWatching(day, hour = -1, seconds = seconds, short = false)

    /**
     * Counts [seconds] more of watching on [day], in its [hour] from 0 to 23 (or
     * no hour, at -1), and among short videos too when [short]. Days over five
     * weeks old are let go of, and hours over eight days old.
     */
    fun countWatching(day: Long, hour: Int, seconds: Long, short: Boolean) = change { library ->
        fun Map<Long, Long>.plus(key: Long, oldest: Long) = filterKeys { it > oldest }.let { kept -> kept + (key to (kept[key] ?: 0) + seconds) }
        library.copy(
            watchedSeconds = library.watchedSeconds.plus(day, day - WATCH_DAYS_KEPT),
            watchedHours = if (hour in 0..23) library.watchedHours.plus(day * 24 + hour, (day - HOUR_DAYS_KEPT) * 24 + 23) else library.watchedHours,
            shortsSeconds = if (short) library.shortsSeconds.plus(day, day - WATCH_DAYS_KEPT) else library.shortsSeconds,
        )
    }

    /** Leaves the video [id] out of feeds from now on. */
    fun notInterested(id: String) = change { if (id in it.hiddenVideos) it else it.copy(hiddenVideos = (listOf(id) + it.hiddenVideos).take(HIDDEN_SIZE)) }

    /** Leaves the channel [channelId]'s videos out of feeds from now on. */
    fun dontRecommend(channelId: String) = change { if (channelId in it.hiddenChannels) it else it.copy(hiddenChannels = listOf(channelId) + it.hiddenChannels) }

    /** Lets everything hidden back into feeds. */
    fun unhideAll() = change { it.copy(hiddenVideos = emptyList(), hiddenChannels = emptyList()) }

    /** Lets the video [id], marked not interesting, show in feeds again. */
    fun unhideVideo(id: String) = change { it.copy(hiddenVideos = it.hiddenVideos - id) }

    /** Lets the channel [channelId], asked not to be recommended, show in feeds again. */
    fun unhideChannel(channelId: String) = change { it.copy(hiddenChannels = it.hiddenChannels - channelId) }

    /** Takes [id] out of the liked videos. */
    fun removeLike(id: String) = change { it.copy(liked = it.liked.filter { video -> video.id != id }) }

    /** Takes [id] out of Watch later. */
    fun removeFromWatchLater(id: String) = change { it.copy(watchLater = it.watchLater.filter { video -> video.id != id }) }

    fun forgetSearch(query: String) = change { it.copy(searches = it.searches.filter { saved -> saved != query }) }

    /** Makes a playlist called [name], with [first] in it when given, and gives back its id. */
    fun createPlaylist(name: String, first: SavedVideo?): String {
        val id = "my-${now()}-${kept.value.myPlaylists.size}"
        val playlist = MyPlaylist(id, name.trim().ifEmpty { "My playlist" }, listOfNotNull(first), now())
        change { it.copy(myPlaylists = listOf(playlist) + it.myPlaylists) }
        return id
    }

    /** Makes a playlist called [name] holding [videos], in their order and each once, and gives back its id. */
    fun makePlaylist(name: String, videos: List<SavedVideo>): String {
        val made = now()
        val id = "my-$made-${kept.value.myPlaylists.size}"
        // Each a moment after the one before, so "Oldest added first" keeps the order they came in.
        val kept = videos.distinctBy { it.id }.mapIndexed { index, video -> video.copy(positionSeconds = 0, at = made + index) }
        val playlist = MyPlaylist(id, name.trim().ifEmpty { "My playlist" }, kept, made)
        change { it.copy(myPlaylists = listOf(playlist) + it.myPlaylists) }
        return id
    }

    fun renamePlaylist(id: String, name: String) = editPlaylist(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun deletePlaylist(id: String) = change { it.copy(myPlaylists = it.myPlaylists.filter { playlist -> playlist.id != id }) }

    /** Adds [video] to the end of the playlist [id], or takes it out if it is already there. */
    fun toggleInPlaylist(id: String, video: SavedVideo) = editPlaylist(id) { playlist ->
        if (playlist.has(video.id)) {
            playlist.copy(videos = playlist.videos.filter { it.id != video.id })
        } else {
            playlist.copy(videos = playlist.videos + video.copy(positionSeconds = 0, at = now()))
        }
    }

    /**
     * Adds each of [videos] the playlist [id] doesn't hold yet to its end, in their order, as when a whole queue
     * is saved into it; the ones there already stay where they are. Gives back how many went in.
     */
    fun addToPlaylist(id: String, videos: List<SavedVideo>): Int {
        val playlist = kept.value.myPlaylist(id) ?: return 0
        val made = now()
        // Each a moment after the one before, so "Oldest added first" keeps the order they came in.
        val fresh = videos.distinctBy { it.id }.filter { !playlist.has(it.id) }.mapIndexed { index, video -> video.copy(positionSeconds = 0, at = made + index) }
        if (fresh.isNotEmpty()) editPlaylist(id) { it.copy(videos = it.videos + fresh.filter { video -> !it.has(video.id) }) }
        return fresh.size
    }

    /** Puts the person's playlist [id] in [order]; the order stays until changed. */
    fun sortPlaylist(id: String, order: PlaylistOrder) = editPlaylist(id) { playlist ->
        playlist.copy(
            videos = when (order) {
                PlaylistOrder.OldestAdded -> playlist.videos.sortedBy { it.at }
                PlaylistOrder.NewestAdded -> playlist.videos.sortedByDescending { it.at }
                PlaylistOrder.ByTitle -> playlist.videos.sortedBy { it.title.lowercase() }
                PlaylistOrder.Shortest -> playlist.videos.sortedBy { it.lengthSeconds ?: Long.MAX_VALUE }
                PlaylistOrder.Longest -> playlist.videos.sortedByDescending { it.lengthSeconds ?: -1 }
            },
        )
    }

    /** Moves [videoId] in the playlist [id] by [steps], earlier when negative, kept within the list. */
    fun moveInPlaylist(id: String, videoId: String, steps: Int) = editPlaylist(id) { playlist ->
        val from = playlist.videos.indexOfFirst { it.id == videoId }
        if (from < 0) return@editPlaylist playlist
        val to = (from + steps).coerceIn(0, playlist.videos.lastIndex)
        playlist.copy(videos = playlist.videos.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Takes every video in [videoIds] out of the playlist [id]. */
    fun removeVideosFromPlaylist(id: String, videoIds: Set<String>) =
        editPlaylist(id) { playlist -> playlist.copy(videos = playlist.videos.filter { it.id !in videoIds }) }

    fun removeFromPlaylist(id: String, videoId: String) =
        editPlaylist(id) { playlist -> playlist.copy(videos = playlist.videos.filter { it.id != videoId }) }

    private fun editPlaylist(id: String, edit: (MyPlaylist) -> MyPlaylist) = change { library ->
        library.copy(myPlaylists = library.myPlaylists.map { if (it.id == id) edit(it) else it })
    }

    /**
     * Brings in what the signed-in person keeps on the service. Nothing kept
     * only on this device is lost: the lists are joined, the service's
     * entries first, and where a video was stopped stays as it was.
     */
    fun mergeAccount(account: AccountLibrary) = change { library ->
        fun <T> joined(theirs: List<T>, mine: List<T>, key: (T) -> String): List<T> {
            val seen = theirs.map(key).toSet()
            return theirs + mine.filter { key(it) !in seen }
        }
        library.copy(
            subscriptions = joined(account.subscriptions.map(SavedChannel::from), library.subscriptions) { it.id },
            liked = joined(account.liked.map(SavedVideo::from), library.liked) { it.id },
            watchLater = joined(account.watchLater.map(SavedVideo::from), library.watchLater) { it.id },
            history = joinedHistory(library.history, account, library.accountHistoryHead),
            playlists = joined(account.playlists.map(SavedPlaylist::from), library.playlists) { it.id },
            // An empty answer, such as a paused history, leaves the last look's newest videos to go by.
            accountHistoryHead = account.history.map { it.id.value }.distinct().take(HEAD_KEPT).ifEmpty { library.accountHistoryHead },
        )
    }

    /**
     * The history here joined with the account's. The account lists what every device watched, newest
     * first but without saying when, so its order decides: each of its videos counts as at least as
     * recent as anything below it there, and a video another device watched since comes up to its
     * place even when this device knew it from long before. What only this device knows keeps its own
     * time. Where the account's video was left off is taken when it is further than here.
     *
     * What sits above the video that was newest at the last look, [head], was watched somewhere since,
     * so it counts as watched now: otherwise a video another device played a moment ago would be dated
     * just after the newest one this device knows below it, and sink under what this device watched in
     * between. With no last look to go by, what sits above the newest video this device knows.
     */
    private fun joinedHistory(mine: List<SavedVideo>, account: AccountLibrary, head: List<String>): List<SavedVideo> {
        val here = mine.associateBy { it.id }
        val theirs = account.history.distinctBy { it.id }
        val ids = theirs.map { it.id.value }
        val fresh = head.firstNotNullOfOrNull { id -> ids.indexOf(id).takeIf { it >= 0 } }
            ?: ids.indexOfFirst { it in here }.takeIf { it >= 0 }
            ?: ids.size
        val stamp = now()
        val times = LongArray(theirs.size)
        var floor = 0L
        for (index in theirs.indices.reversed()) {
            floor = maxOf(floor + 1, here[ids[index]]?.at ?: 0L, if (index < fresh) stamp - index else 0L)
            times[index] = floor
        }
        val joined = theirs.mapIndexed { index, video ->
            val id = video.id.value
            val known = here[id]
            val there = account.watchedPercent[id]?.let { percent -> (known?.lengthSeconds ?: video.lengthSeconds)?.let { it * percent / 100 } }
            val base = known ?: SavedVideo.from(video)
            base.copy(
                at = times[index],
                positionSeconds = maxOf(base.positionSeconds, there ?: 0),
                lengthSeconds = base.lengthSeconds ?: video.lengthSeconds,
            )
        }
        val accountIds = theirs.mapTo(HashSet()) { it.id.value }
        return (joined + mine.filter { it.id !in accountIds }).sortedByDescending { it.at }.take(HISTORY_SIZE)
    }

    /** Follows every channel in [channels] not followed yet, newest first. How many were new. */
    fun follow(channels: List<SavedChannel>): Int {
        var added = 0
        change { library ->
            val known = library.subscriptions.map { it.id }.toSet()
            val fresh = channels.distinctBy { it.id }.filter { it.id !in known }.map { it.copy(at = now()) }
            added = fresh.size
            library.copy(subscriptions = fresh + library.subscriptions)
        }
        return added
    }

    /** Gives followed channels the names and pictures in [channels], matched by id, such as after following them by link. */
    fun describeChannels(channels: List<SavedChannel>) = change { library ->
        val named = channels.associateBy { it.id }
        library.copy(subscriptions = library.subscriptions.map { mine -> named[mine.id]?.let { mine.copy(name = it.name, picture = it.picture ?: mine.picture) } ?: mine })
    }

    /**
     * Brings back [state] from a backup: in place of everything kept here, or, with
     * [merge], joined with it, so nothing here is lost and the newest of each wins.
     */
    fun restore(state: LibraryState, merge: Boolean) = change { library -> if (merge) joinedWith(library, state) else state }

    fun removeFromHistory(id: String) = change { it.copy(history = it.history.filter { video -> video.id != id }) }

    fun clearHistory() = change { it.copy(history = emptyList()) }

    /** Keeps [moment], first in the list; marking the same second again changes its note. */
    fun mark(moment: Moment) = change { library ->
        library.copy(moments = listOf(moment.copy(at = now())) + library.moments.filter { it.key != moment.key })
    }

    /** Makes an empty group of channels called [name], last in the list, and gives back its id. */
    fun createGroup(name: String): String {
        val id = "group-${now()}-${kept.value.groups.size}"
        change { it.copy(groups = it.groups + ChannelGroup(id, name.trim().ifEmpty { "My group" }, emptyList(), now())) }
        return id
    }

    fun renameGroup(id: String, name: String) = editGroup(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun deleteGroup(id: String) = change { library -> library.copy(groups = library.groups.filter { it.id != id }) }

    /** Puts [channelId] in the group [id], or takes it out when it is there. */
    fun toggleInGroup(id: String, channelId: String) = editGroup(id) { group ->
        group.copy(channelIds = if (channelId in group.channelIds) group.channelIds - channelId else group.channelIds + channelId)
    }

    private fun editGroup(id: String, edit: (ChannelGroup) -> ChannelGroup) = change { library ->
        library.copy(groups = library.groups.map { if (it.id == id) edit(it).copy(at = now()) else it })
    }

    /** Forgets the moment with [key]. */
    fun forgetMoment(key: String) = change { library -> library.copy(moments = library.moments.filter { it.key != key }) }

    fun toggleLike(video: SavedVideo) = change { it.copy(liked = toggled(it.liked, video.copy(at = now())) { saved -> saved.id }) }

    fun toggleWatchLater(video: SavedVideo) =
        change { it.copy(watchLater = toggled(it.watchLater, video.copy(at = now())) { saved -> saved.id }) }

    fun toggleSubscription(channel: SavedChannel) =
        change { it.copy(subscriptions = toggled(it.subscriptions, channel.copy(at = now())) { saved -> saved.id }) }

    fun toggleSound(sound: SavedSound) = change { it.copy(sounds = toggled(it.sounds, sound.copy(at = now())) { saved -> saved.key }) }

    /**
     * Keeps [playlist] among the saved ones: a new one first, one already there changed in its place,
     * such as a playlist made or renamed on the account.
     */
    fun keepPlaylist(playlist: SavedPlaylist) = change { library ->
        val at = library.playlists.indexOfFirst { it.id == playlist.id }
        if (at < 0) {
            library.copy(playlists = listOf(playlist.copy(at = now())) + library.playlists)
        } else {
            library.copy(playlists = library.playlists.toMutableList().also { it[at] = playlist.copy(at = it[at].at) })
        }
    }

    /** Takes the playlist [id] out of the saved ones, as when it was deleted from the account. */
    fun forgetPlaylist(id: String) = change { it.copy(playlists = it.playlists.filter { saved -> saved.id != id }) }

    fun togglePlaylist(playlist: SavedPlaylist) =
        change { it.copy(playlists = toggled(it.playlists, playlist.copy(at = now())) { saved -> saved.id }) }

    /**
     * Calls [onChange] with the library now and again after every change,
     * until the returned handle is closed. For platforms that don't collect
     * flows, such as the iPhone app.
     */
    fun watch(onChange: (LibraryState) -> Unit): AutoCloseable = kept.watch(onChange)

    /** Writes any change still waiting to be saved, as the app goes into the background or closes. */
    fun saveNow() = kept.saveNow()

    private fun change(edit: (LibraryState) -> LibraryState) = kept.change(edit)

    private companion object {
        const val KEY = "library"

        /** Enough to find last month's videos again without the stored value growing without end. */
        const val HISTORY_SIZE = 500

        /** How many of the account's newest videos are kept from one look to the next. */
        private const val HEAD_KEPT = 20
        const val SEARCHES_SIZE = 20
        const val WATCH_DAYS_KEPT = 35
        // Hours, for the chart of a day, are kept for the last eight days.
        const val HOUR_DAYS_KEPT = 8
        const val HIDDEN_SIZE = 1000
    }
}

/** [list] without [entry] if it was in it, else with [entry] first. */
private fun <T> toggled(list: List<T>, entry: T, key: (T) -> String): List<T> =
    if (list.any { key(it) == key(entry) }) list.filter { key(it) != key(entry) } else listOf(entry) + list

/** Two libraries as one: every list joined without repeats, the newest copy of each entry kept. */
internal fun joinedWith(mine: LibraryState, theirs: LibraryState): LibraryState {
    fun <T> joined(a: List<T>, b: List<T>, key: (T) -> String, at: (T) -> Long): List<T> =
        (a + b).groupBy(key).values.map { copies -> copies.maxBy(at) }.sortedByDescending(at)
    return mine.copy(
        history = joined(mine.history, theirs.history, { it.id }, { it.at }).take(RESTORED_HISTORY),
        liked = joined(mine.liked, theirs.liked, { it.id }, { it.at }),
        watchLater = joined(mine.watchLater, theirs.watchLater, { it.id }, { it.at }),
        subscriptions = joined(mine.subscriptions, theirs.subscriptions, { it.id }, { it.at }),
        playlists = joined(mine.playlists, theirs.playlists, { it.id }, { it.at }),
        searches = (mine.searches + theirs.searches).distinct(),
        myPlaylists = (mine.myPlaylists + theirs.myPlaylists).groupBy { it.id }.values.map { copies -> copies.maxBy { it.videos.size } },
        hiddenVideos = (mine.hiddenVideos + theirs.hiddenVideos).distinct(),
        hiddenChannels = (mine.hiddenChannels + theirs.hiddenChannels).distinct(),
        watchedSeconds = (mine.watchedSeconds.keys + theirs.watchedSeconds.keys).associateWith { day ->
            maxOf(mine.watchedSeconds[day] ?: 0, theirs.watchedSeconds[day] ?: 0)
        },
        watchedHours = (mine.watchedHours.keys + theirs.watchedHours.keys).associateWith { hour ->
            maxOf(mine.watchedHours[hour] ?: 0, theirs.watchedHours[hour] ?: 0)
        },
        shortsSeconds = (mine.shortsSeconds.keys + theirs.shortsSeconds.keys).associateWith { day ->
            maxOf(mine.shortsSeconds[day] ?: 0, theirs.shortsSeconds[day] ?: 0)
        },
        moments = joined(mine.moments, theirs.moments, { it.key }, { it.at }),
        groups = (mine.groups + theirs.groups).groupBy { it.id }.values.map { copies -> copies.maxBy { it.at } },
        sounds = joined(mine.sounds, theirs.sounds, { it.key }, { it.at }),
    )
}

/** As much history as the library keeps. */
private const val RESTORED_HISTORY = 500
