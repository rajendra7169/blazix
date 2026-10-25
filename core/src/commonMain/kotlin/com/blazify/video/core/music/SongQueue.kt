package com.blazify.video.core.music

import kotlin.random.Random

/** How the songs lined up go on after the last one: they stop, the whole queue plays again, or the one playing plays over and over. */
enum class RepeatMode {
    Off,
    All,
    One,
    ;

    /** The next way round, as the repeat key goes: off, the whole queue, this song, and off again. */
    val following: RepeatMode get() = when (this) {
        Off -> All
        All -> One
        One -> Off
    }
}

/**
 * The songs lined up in the music player, by their video ids, as a music app keeps them: every song of
 * the queue in the order it plays, the ones played staying above the one playing and the ones to come
 * under it. Shuffled, it remembers the order it had, to go back to; it says how it repeats; and it keeps
 * the songs moved to play next, so a second one picked goes behind the first. Each song is in it once,
 * and the one playing is never taken out. Every change gives back a new queue.
 */
data class SongQueue(
    /** Every song, in the order they play. */
    val ids: List<String> = emptyList(),
    /** Where the one playing is in [ids]; -1 when none is. */
    val at: Int = -1,
    /** The order before shuffling, to go back to; null when not shuffled. */
    val unshuffled: List<String>? = null,
    val repeatMode: RepeatMode = RepeatMode.Off,
    /** The songs moved to play next since the one playing started, in the order they were picked. */
    val picks: List<String> = emptyList(),
) {
    /** The song playing, or null when none is. */
    val playing: String? get() = ids.getOrNull(at)

    val shuffled: Boolean get() = unshuffled != null

    /** The songs after the one playing, in the order they come. */
    val coming: List<String> get() = ids.drop(at + 1)

    /** Where the song after this one is: the next one down, or, repeating the whole queue, the first again; null after the last. */
    val nextAt: Int? get() = when {
        at + 1 < ids.size -> at + 1
        repeatMode == RepeatMode.All && ids.isNotEmpty() -> 0
        else -> null
    }

    /** Where the song before this one is: the one above, or, repeating the whole queue, the last; null at the top. */
    val previousAt: Int? get() = when {
        at > 0 -> at - 1
        repeatMode == RepeatMode.All && ids.size > 1 -> ids.lastIndex
        else -> null
    }

    /** Plays the song at [index] now. Songs picked to play next were picked for the one before, so they are forgotten. */
    fun playingAt(index: Int): SongQueue = if (index !in ids.indices) this else copy(at = index, picks = emptyList())

    /** Plays [id] now: where it stands, when the queue holds it, else straight after the one playing. */
    fun playingNow(id: String): SongQueue {
        val found = ids.indexOf(id)
        if (found >= 0) return playingAt(found)
        val now = ids.take(at + 1) + id + ids.drop(at + 1)
        return copy(ids = now, at = at + 1, unshuffled = baseWith(listOf(id)), picks = emptyList())
    }

    /** Goes back to [id], played before this queue began: put just above the one playing, unless the queue holds it already. */
    fun goingBackTo(id: String): SongQueue {
        val found = ids.indexOf(id)
        if (found >= 0) return playingAt(found)
        val place = at.coerceAtLeast(0)
        val now = ids.take(place) + id + ids.drop(place)
        return copy(ids = now, at = place, unshuffled = unshuffled?.let { listOf(id) + it }, picks = emptyList())
    }

    /** Moves the song at [from] to [to], as dragged; the one playing stays the one playing wherever it ends up. */
    fun moved(from: Int, to: Int): SongQueue {
        if (from !in ids.indices || to !in ids.indices || from == to) return this
        val now = ids.toMutableList().apply { add(to, removeAt(from)) }
        return copy(ids = now, at = placeOfPlaying(now))
    }

    /** Takes the songs [gone] out of the queue, all but the one playing. */
    fun without(gone: List<String>): SongQueue {
        val out = gone.toSet() - setOfNotNull(playing)
        if (out.none { it in ids }) return this
        val now = ids.filter { it !in out }
        return copy(ids = now, at = placeOfPlaying(now), unshuffled = unshuffled?.filter { it !in out }, picks = picks.filter { it !in out })
    }

    /**
     * Puts [added] to play after the one playing, in their order, behind any picked to play next before them,
     * so songs picked one after another play in the order they were picked. Songs the queue holds already move
     * there; new ones join it. With nothing playing, they go to the top.
     */
    fun withNext(added: List<String>): SongQueue {
        val playingId = playing
        val moving = added.distinct().filter { it != playingId }
        if (moving.isEmpty()) return this
        val fresh = moving.filter { it !in ids }
        val rest = ids.filter { it !in moving }
        if (playingId == null) return copy(ids = moving + rest, unshuffled = unshuffled?.let { fresh + it })
        val here = rest.indexOf(playingId)
        // Behind the earlier picks that still stand straight after the one playing.
        val earlier = picks.filter { it !in moving }
        var target = here + 1
        var standing = 0
        while (target < rest.size && standing < earlier.size && rest[target] == earlier[standing]) {
            target++
            standing++
        }
        val now = rest.take(target) + moving + rest.drop(target)
        return copy(ids = now, at = here, unshuffled = baseWith(fresh), picks = earlier.take(standing) + moving)
    }

    /** Moves the song at [index] to play after the one playing, as a swipe does; the one playing stays where it is. */
    fun playingNextFrom(index: Int): SongQueue = if (index !in ids.indices || index == at) this else withNext(listOf(ids[index]))

    /** Puts [added] at the end, in their order. Songs the queue holds already move there, all but the one playing. */
    fun withAdded(added: List<String>): SongQueue {
        val moving = added.distinct().filter { it != playing }
        if (moving.isEmpty()) return this
        val fresh = moving.filter { it !in ids }
        val now = ids.filter { it !in moving } + moving
        return copy(ids = now, at = placeOfPlaying(now), unshuffled = unshuffled?.let { it + fresh }, picks = picks.filter { it !in moving })
    }

    /**
     * Shuffle on: the one playing comes first, every other song after it in a random order. Shuffle off: the
     * songs go back to the order they had, the one playing in its place there, songs added meanwhile kept.
     */
    fun withShuffle(on: Boolean): SongQueue = withShuffle(on, Random)

    internal fun withShuffle(on: Boolean, random: Random): SongQueue {
        if (on == shuffled) return this
        val playingId = playing
        if (on) {
            val others = ids.filter { it != playingId }.shuffled(random)
            return copy(ids = listOfNotNull(playingId) + others, at = if (playingId == null) -1 else 0, unshuffled = ids, picks = emptyList())
        }
        val base = unshuffled.orEmpty()
        val held = ids.toSet()
        val now = base.filter { it in held } + ids.filter { it !in base }
        return copy(ids = now, at = placeOfPlaying(now), unshuffled = null, picks = emptyList())
    }

    /** Repeats as [mode] says. */
    fun repeating(mode: RepeatMode): SongQueue = copy(repeatMode = mode)

    /** Takes out every song but the one playing. */
    fun cleared(): SongQueue = SongQueue(listOfNotNull(playing), if (playing == null) -1 else 0, null, repeatMode, emptyList())

    private fun placeOfPlaying(now: List<String>): Int = playing?.let(now::indexOf) ?: -1

    /** Shuffled, the order to go back to with [fresh] songs after the one playing there too, as they are in the queue. */
    private fun baseWith(fresh: List<String>): List<String>? = unshuffled?.let { order ->
        val place = (playing?.let(order::indexOf) ?: -1) + 1
        order.take(place) + fresh + order.drop(place)
    }

    companion object {
        /** [ids] as a queue, each song once, playing the one at [at]; nothing plays when [at] is outside it. */
        fun of(ids: List<String>, at: Int): SongQueue {
            val start = ids.getOrNull(at)
            val once = ids.distinct()
            return SongQueue(once, start?.let(once::indexOf) ?: -1)
        }

        /** [ids] as a queue, shuffled, starting from any of them, and going back, when shuffle is turned off, to their own order. */
        fun shuffledOf(ids: List<String>): SongQueue = shuffledOf(ids, Random)

        internal fun shuffledOf(ids: List<String>, random: Random): SongQueue {
            val once = ids.distinct()
            if (once.isEmpty()) return SongQueue()
            return SongQueue(once, random.nextInt(once.size)).withShuffle(true, random)
        }
    }
}
