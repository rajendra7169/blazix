package com.blazify.video.core.download

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.FeedRules
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.SavedVideo
import kotlin.test.Test
import kotlin.test.assertEquals

class OfflinePicksTest {

    private fun video(id: String, minutes: Long? = 10, short: Boolean = false, live: Boolean = false, title: String = "A video") =
        Item.Video(VideoId.of(id)!!, title, "A channel", "UCaaaaaaaaaaaaaaaaaaaaaa", minutes?.let { it * 60 }, null, null, emptyList(), isLive = live, isShort = short, badges = emptyList())

    @Test
    fun leavesOutWatchedShortLiveLongAndKeptVideos() {
        val library = LibraryState(history = listOf(SavedVideo("aaaaaaaaaa1", "Seen")))
        val candidates = listOf(
            video("aaaaaaaaaa1"),
            video("aaaaaaaaaa2", short = true),
            video("aaaaaaaaaa3", live = true),
            video("aaaaaaaaaa4", minutes = 90),
            video("aaaaaaaaaa5"),
            video("aaaaaaaaaa6"),
            video("aaaaaaaaaa7"),
        )
        val picked = OfflinePicks.choose(candidates, library, FeedRules(), kept = setOf("aaaaaaaaaa5"), room = 5)
        assertEquals(listOf("aaaaaaaaaa6", "aaaaaaaaaa7"), picked.map { it.id.value })
    }

    @Test
    fun shortPicksAreShortsOnlyNotWatchedNotLiveAndNotKept() {
        val library = LibraryState(history = listOf(SavedVideo("eeeeeeeeee1", "Seen", isShort = true)))
        val candidates = listOf(
            video("eeeeeeeeee1", minutes = 1, short = true),
            video("eeeeeeeeee2", minutes = 10),
            video("eeeeeeeeee3", minutes = 1, short = true, live = true),
            video("eeeeeeeeee4", minutes = 1, short = true),
            video("eeeeeeeeee5", minutes = null, short = true),
            video("eeeeeeeeee6", minutes = 5, short = true),
            video("eeeeeeeeee7", minutes = 1, short = true),
        )
        val picked = OfflinePicks.chooseShorts(candidates, library, FeedRules(), kept = setOf("eeeeeeeeee7"), room = 5)
        assertEquals(listOf("eeeeeeeeee4", "eeeeeeeeee5"), picked.map { it.id.value }, "a length not known yet, as from the endless feed, is let in")
        assertEquals(1, OfflinePicks.chooseShorts(candidates, LibraryState(), FeedRules(), emptySet(), room = 1).size)
    }

    @Test
    fun takesNoMoreThanThereIsRoomFor() {
        val candidates = (1..9).map { video("bbbbbbbbbb$it") }
        assertEquals(3, OfflinePicks.choose(candidates, LibraryState(), FeedRules(), emptySet(), room = 3).size)
    }

    @Test
    fun blockedWordsKeepAVideoOut() {
        val candidates = listOf(video("cccccccccc1", title = "Spoilers inside"), video("cccccccccc2"))
        val picked = OfflinePicks.choose(candidates, LibraryState(), FeedRules(blockedWords = listOf("spoiler")), emptySet(), room = 5)
        assertEquals(listOf("cccccccccc2"), picked.map { it.id.value })
    }

    @Test
    fun letsGoOfWatchedAndOldPicks() {
        val now = 100L * 24 * 3_600_000
        val day = 24 * 3_600_000L
        val picks = listOf(
            DownloadItem("dddddddddd1", "Watched", lengthSeconds = 600, at = now - day, picked = true),
            DownloadItem("dddddddddd2", "Half watched", lengthSeconds = 600, at = now - day, picked = true),
            DownloadItem("dddddddddd3", "Old, never started", lengthSeconds = 600, at = now - 8 * day, picked = true),
            DownloadItem("dddddddddd4", "New", lengthSeconds = 600, at = now - day, picked = true),
        )
        val library = LibraryState(
            history = listOf(
                SavedVideo("dddddddddd1", "Watched", lengthSeconds = 600, positionSeconds = 590),
                SavedVideo("dddddddddd2", "Half watched", lengthSeconds = 600, positionSeconds = 300),
            ),
        )
        assertEquals(listOf("dddddddddd1", "dddddddddd3"), OfflinePicks.stale(picks, library, now).map { it.id })
    }

    @Test
    fun takesFromEachPlaceInTurn() {
        val first = listOf(video("eeeeeeeeee1"), video("eeeeeeeeee2"), video("eeeeeeeeee3"))
        val second = listOf(video("ffffffffff1"), video("eeeeeeeeee2"))
        assertEquals(
            listOf("eeeeeeeeee1", "ffffffffff1", "eeeeeeeeee2", "eeeeeeeeee3"),
            OfflinePicks.inTurn(first, second).map { it.id.value },
        )
    }
}
