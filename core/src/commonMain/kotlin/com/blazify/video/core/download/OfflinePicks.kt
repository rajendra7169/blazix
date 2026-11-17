package com.blazify.video.core.download

import com.blazify.video.core.browse.FeedRules
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.LibraryState

/**
 * Offline picks: videos picked for the person and not yet watched, downloaded ahead so there is
 * always something to watch with no connection, as on a bus or a train or when the network drops,
 * for people who forget to download by hand. Picks are let go once watched, or once old, and new
 * ones take their place; the person's own downloads are never touched.
 */
object OfflinePicks {

    /**
     * The videos from [candidates], in their order, worth downloading as picks: not watched, not
     * hidden or blocked, not live, short or too long, not downloaded already, at most [room].
     */
    fun choose(candidates: List<Item.Video>, library: LibraryState, rules: FeedRules, kept: Set<String>, room: Int): List<Item.Video> {
        if (room <= 0) return emptyList()
        val seen = library.history.mapTo(HashSet()) { it.id }
        return candidates
            .asSequence()
            .distinctBy { it.id }
            .filter { video ->
                val id = video.id.value
                id !in kept && id !in seen && !video.isLive && !video.isShort &&
                    (video.lengthSeconds ?: 0) in MIN_SECONDS..MAX_SECONDS &&
                    !library.isHidden(id, video.channelId) && rules.allows(video)
            }
            .take(room)
            .toList()
    }

    /**
     * The Shorts from [candidates], in their order, worth downloading as picks: not watched, not hidden or blocked,
     * not live, no longer than Shorts run, not downloaded already, at most [room].
     */
    fun chooseShorts(candidates: List<Item.Video>, library: LibraryState, rules: FeedRules, kept: Set<String>, room: Int): List<Item.Video> {
        if (room <= 0) return emptyList()
        val seen = library.history.mapTo(HashSet()) { it.id }
        return candidates
            .asSequence()
            .distinctBy { it.id }
            .filter { video ->
                val id = video.id.value
                id !in kept && id !in seen && !video.isLive && video.isShort && (video.lengthSeconds ?: 0) <= MAX_SHORT_SECONDS &&
                    !library.isHidden(id, video.channelId) && rules.allows(video)
            }
            .take(room)
            .toList()
    }

    /**
     * The picks to let go: ones watched to the end, or nearly; and ones nobody started that have
     * waited longer than [maxAgeMs], so the set stays fresh.
     */
    fun stale(picks: List<DownloadItem>, library: LibraryState, now: Long, maxAgeMs: Long = MAX_AGE_MS): List<DownloadItem> =
        picks.filter { pick ->
            val watched = library.history.firstOrNull { it.id == pick.id }
            val length = pick.lengthSeconds.takeIf { it > 0 } ?: watched?.lengthSeconds ?: 0
            val finished = watched != null && length > 0 && watched.positionSeconds >= length * FINISHED_SHARE
            val old = watched == null && now - pick.at > maxAgeMs
            finished || old
        }

    /**
     * Candidates from several places, taken in turn so no one place fills the picks: the first
     * of each list, then the second of each, and so on, without repeats.
     */
    fun inTurn(vararg lists: List<Item.Video>): List<Item.Video> {
        val out = LinkedHashMap<String, Item.Video>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (index in 0 until longest) lists.forEach { list -> list.getOrNull(index)?.let { out.getOrPut(it.id.value) { it } } }
        return out.values.toList()
    }

    /** Videos shorter than a minute aren't worth a download, and ones longer than 45 minutes take too much room. */
    private const val MIN_SECONDS = 60L
    private const val MAX_SECONDS = 45 * 60L

    /** Shorts run up to three minutes. */
    private const val MAX_SHORT_SECONDS = 3 * 60L

    /** A pick watched this far is done. */
    private const val FINISHED_SHARE = 0.9

    /** A pick nobody started is let go after a week. */
    private const val MAX_AGE_MS = 7 * 24 * 60 * 60_000L
}
