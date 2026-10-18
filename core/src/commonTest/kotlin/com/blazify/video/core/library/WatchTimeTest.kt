package com.blazify.video.core.library

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchTimeTest {

    private val store = LibraryStore(MapSettings()) { 0 }

    @Test
    fun watchingIsCountedByDayAndByWeek() {
        store.addWatchTime(day = 20_000, seconds = 15)
        store.addWatchTime(day = 20_000, seconds = 15)
        store.addWatchTime(day = 19_995, seconds = 600)
        store.addWatchTime(day = 19_990, seconds = 900)
        assertEquals(30, store.current.watchedOn(20_000))
        assertEquals(630, store.current.watchedInWeekTo(20_000), "the week is the seven days ending today")
    }

    @Test
    fun onlyTheLastFiveWeeksAreKept() {
        store.addWatchTime(day = 20_000, seconds = 60)
        store.addWatchTime(day = 20_040, seconds = 60)
        assertEquals(setOf(20_040L), store.current.watchedSeconds.keys)
    }

    @Test
    fun aVideoOpenedFromALinkGetsItsTitleOnceKnown() {
        store.watched(SavedVideo(id = "Ab3_dE-6gH9", title = ""))
        store.describe("Ab3_dE-6gH9", "An open film", "Open Film Studio", "UCabcdefghijklmnopqrstuv")
        val kept = store.current.history.single()
        assertEquals("An open film", kept.title)
        assertEquals("Open Film Studio", kept.channelName)
        // A title already known is left alone.
        store.describe("Ab3_dE-6gH9", "Something else", null, null)
        assertEquals("An open film", store.current.history.single().title)
    }
}
