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
    fun watchingIsCountedByHourAndShortsApart() {
        store.countWatching(day = 20_000, hour = 21, seconds = 30, short = false)
        store.countWatching(day = 20_000, hour = 21, seconds = 30, short = true)
        store.countWatching(day = 20_000, hour = 7, seconds = 60, short = false)
        val hours = store.current.watchedByHour(20_000)
        assertEquals(24, hours.size)
        assertEquals(60, hours[21])
        assertEquals(60, hours[7])
        assertEquals(120, store.current.watchedOn(20_000), "every hour counts towards the day")
        assertEquals(30, store.current.shortsOn(20_000))
    }

    @Test
    fun hoursAreKeptForEightDays() {
        store.countWatching(day = 20_000, hour = 23, seconds = 60, short = false)
        store.countWatching(day = 20_007, hour = 0, seconds = 60, short = false)
        assertEquals(60, store.current.watchedByHour(20_000)[23], "a week back is still kept")
        store.countWatching(day = 20_008, hour = 0, seconds = 60, short = false)
        assertEquals(0, store.current.watchedByHour(20_000)[23])
        assertEquals(60, store.current.watchedOn(20_000), "the day's total outlives its hours")
    }

    @Test
    fun theDailyAverageOnlyCountsDaysSinceCountingBegan() {
        store.addWatchTime(day = 20_000, seconds = 600)
        store.addWatchTime(day = 20_001, seconds = 1200)
        assertEquals(900, store.current.dailyAverage(20_001), "two days counted, not seven")
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 600L, 1200L), store.current.watchedDays(20_001))
        store.addWatchTime(day = 19_990, seconds = 0)
        assertEquals(1800 / 7, store.current.dailyAverage(20_001), "an old first day caps the span at a week")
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
