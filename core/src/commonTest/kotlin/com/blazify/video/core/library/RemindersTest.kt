package com.blazify.video.core.library

import com.blazify.video.core.browse.Upcoming
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemindersTest {

    private var nowMs = 1_000_000_000_000L
    private fun store(settings: MapSettings = MapSettings()) = ReminderStore(settings) { nowMs }

    private fun reminder(id: String, startsInSeconds: Long, premiere: Boolean = false) =
        Reminder(id, "Title $id", "Test Channel", "UC_test", nowMs / 1000 + startsInSeconds, premiere)

    @Test
    fun keepsRemindersSoonestFirstAndOnePerVideo() {
        val reminders = store()
        reminders.set(reminder("later", 7200))
        reminders.set(reminder("sooner", 600))
        reminders.set(reminder("later", 3600))
        assertEquals(listOf("sooner", "later"), reminders.current.map { it.videoId })
        assertEquals(nowMs / 1000 + 3600, reminders.current[1].startsAtSeconds)
        assertTrue(reminders.isSet("later"))
    }

    @Test
    fun aReminderCanBeTakenAwayOrMoved() {
        val reminders = store()
        reminders.set(reminder("a", 600))
        reminders.set(reminder("b", 1200))
        reminders.moveTo("a", nowMs / 1000 + 3600)
        assertEquals(listOf("b", "a"), reminders.current.map { it.videoId })
        reminders.remove("b")
        assertFalse(reminders.isSet("b"))
        assertEquals(listOf("a"), reminders.current.map { it.videoId })
    }

    @Test
    fun theListShowsWhatIsStillToComeAndRemindersStartedLongAgoGo() {
        val reminders = store()
        reminders.set(reminder("past", -2 * 86_400))
        reminders.set(reminder("started", -600))
        reminders.set(reminder("coming", 3 * 3600))
        // The one two days gone is let go as the next is kept; the one just started still shows.
        assertEquals(listOf("started", "coming"), reminders.current.map { it.videoId })
        nowMs += 2 * 3600 * 1000
        assertEquals(listOf("coming"), reminders.upcoming().map { it.videoId })
    }

    @Test
    fun remindersAreKeptAcrossRestarts() {
        val settings = MapSettings()
        store(settings).set(reminder("a", 600, premiere = true))
        assertEquals(listOf("a"), store(settings).current.map { it.videoId })
        assertTrue(store(settings).current.single().premiere)
    }

    @Test
    fun theAlertSaysWhoIsLiveOrWhatPremieres() {
        assertEquals("Test Channel is live now: Title a", reminder("a", 0).alertText)
        assertEquals("Premiering now", reminder("a", 0, premiere = true).alertTitle)
        val upcoming = Upcoming("Ab3_dE-6gH9", "Soon", null, null, 1792503000, premiere = false, picture = "https://img.example/p")
        assertEquals("A channel is live now", upcoming.reminder().alertTitle)
        assertEquals("https://img.example/p", upcoming.reminder().picture)
    }
}
