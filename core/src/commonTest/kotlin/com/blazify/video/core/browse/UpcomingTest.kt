package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpcomingTest {

    // Trimmed from the web player's real answer about a live broadcast still to come, the names made up.
    private val scheduledLive = """
    {"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","reason":"This live event will begin in 2 hours.",
      "liveStreamability":{"liveStreamabilityRenderer":{"videoId":"Ab3_dE-6gH9","offlineSlate":{"liveStreamOfflineSlateRenderer":{
        "scheduledStartTime":"1792503000","mainText":{"runs":[{"text":"Live in "},{"text":"2 hours"}]},
        "subtitleText":{"simpleText":"October 20 at 6:30 AM PDT"}}},"pollDelayMs":"15000"}}},
     "videoDetails":{"videoId":"Ab3_dE-6gH9","title":"A test broadcast","lengthSeconds":"0","channelId":"UC_test_channel",
       "isUpcoming":true,"author":"Test Channel","isLiveContent":true},
     "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":false,"startTimestamp":"2026-10-20T13:30:00+00:00"}}}}
    """

    private val premiere = """
    {"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","reason":"Premieres in 3 days",
      "liveStreamability":{"liveStreamabilityRenderer":{"offlineSlate":{"liveStreamOfflineSlateRenderer":{
        "scheduledStartTime":"1792760400","mainText":{"runs":[{"text":"Premieres in "},{"text":"3 days"}]}}}}}},
     "videoDetails":{"title":"A test premiere","author":"Test Channel","isUpcoming":true}}
    """

    @Test
    fun readsWhenALiveBroadcastStarts() {
        val upcoming = assertNotNull(readUpcoming("Ab3_dE-6gH9", Json.parseToJsonElement(scheduledLive)))
        assertEquals(1792503000, upcoming.startsAtSeconds)
        assertFalse(upcoming.premiere)
        assertEquals("A test broadcast", upcoming.title)
        assertEquals("Test Channel", upcoming.channelName)
        assertEquals("UC_test_channel", upcoming.channelId)
    }

    @Test
    fun tellsAPremiereFromALiveBroadcast() {
        val upcoming = assertNotNull(readUpcoming("Ab3_dE-6gH9", Json.parseToJsonElement(premiere)))
        assertTrue(upcoming.premiere)
        assertEquals(1792760400, upcoming.startsAtSeconds)
    }

    @Test
    fun withoutTheSlateTheBroadcastDetailsSayWhen() {
        val answer = """{"videoDetails":{"isUpcoming":true,"title":"t"},
          "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"startTimestamp":"2026-10-20T13:30:00+00:00"}}}}"""
        assertEquals(1792503000, readUpcoming("Ab3_dE-6gH9", Json.parseToJsonElement(answer))?.startsAtSeconds)
    }

    @Test
    fun aVideoThatIsNotStillToComeIsNothing() {
        assertNull(readUpcoming("Ab3_dE-6gH9", Json.parseToJsonElement("""{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"t"}}""")))
    }

    @Test
    fun readsTimestampsInAnyZone() {
        assertEquals(1792503000, parseTimestamp("2026-10-20T13:30:00+00:00"))
        assertEquals(1792503000, parseTimestamp("2026-10-20T13:30:00Z"))
        assertEquals(1792503000, parseTimestamp("2026-10-20T19:15:00+05:45"))
        assertEquals(1792503000, parseTimestamp("2026-10-20T06:30:00.000-07:00"))
        assertEquals(0, parseTimestamp("1970-01-01T00:00:00Z"))
        assertEquals(951_782_400, parseTimestamp("2000-02-29T00:00:00Z"))
        assertNull(parseTimestamp("next Tuesday"))
    }

    // 2026-10-20T13:30:00Z is a Tuesday.
    private val start = 1792503000L

    @Test
    fun saysTheStartInThePersonsOwnTime() {
        assertEquals("today, 13:30", startText(start, start - 3600, 0, twelveHour = false))
        assertEquals("today, 1:30 PM", startText(start, start - 3600, 0, twelveHour = true))
        // In Nepal, 5 hours 45 minutes ahead, it is 19:15 the same day.
        assertEquals("today, 19:15", startText(start, start - 3600, 345, twelveHour = false))
        // Seen the day before, it is tomorrow; days later, the day and date.
        assertEquals("tomorrow, 13:30", startText(start, start - 86_400, 0, twelveHour = false))
        assertEquals("Tue 20 Oct, 13:30", startText(start, start - 3 * 86_400, 0, twelveHour = false))
        // Far enough ahead to be next year, the year says so.
        assertEquals("Tue 20 Oct 2026, 12:30 AM", startText(start - 13 * 3600, start - 300 * 86_400, 0, twelveHour = true))
        // West of UTC, the small hours of the morning in UTC are still the evening before.
        assertEquals("Tue 20 Oct, 23:00", startText(1792555200, 1792555200 - 5 * 86_400, -300, twelveHour = false))
    }

    @Test
    fun countsDownToTheStart() {
        assertEquals("in 3 days", countdownText(3 * 86_400 + 5))
        assertEquals("in 1 day", countdownText(86_400 + 3600))
        assertEquals("in 5:04:09", countdownText(5 * 3600 + 4 * 60 + 9))
        assertEquals("in 4:09", countdownText(4 * 60 + 9))
        assertEquals("in 0:05", countdownText(5))
        assertEquals("now", countdownText(0))
        assertEquals("now", countdownText(-30))
    }

    @Test
    fun wordsTheStartLine() {
        val live = Upcoming("Ab3_dE-6gH9", "t", "c", null, start, premiere = false, picture = null)
        assertEquals("Live today, 13:30", live.startLine(start - 60, 0, twelveHour = false))
        assertEquals("Premieres tomorrow, 13:30", live.copy(premiere = true).startLine(start - 86_400, 0, twelveHour = false))
    }

    @Test
    fun readsTheStartOfAFeedCardStillToCome() {
        val entry = Json.parseToJsonElement(
            """{"videoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"runs":[{"text":"Soon"}]},
              "upcomingEventData":{"startTime":"1792503000","isReminderSet":false},
              "thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{"style":"UPCOMING"}}]}}""",
        )
        val video = readItems(entry).single() as Item.Video
        assertEquals(1792503000, video.upcomingSeconds)
        assertFalse(video.isLive)
    }
}
