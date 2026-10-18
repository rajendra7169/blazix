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
}
