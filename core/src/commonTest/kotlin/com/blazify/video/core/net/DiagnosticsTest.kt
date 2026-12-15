package com.blazify.video.core.net

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiagnosticsTest {

    @BeforeTest
    fun start() = Diagnostics.clear()

    @AfterTest
    fun end() = Diagnostics.clear()

    @Test
    fun theReportCountsWhatWentWrongByAreaAndListsEverythingNewestFirst() {
        Diagnostics.info("playback", "first picture after 900 ms")
        Diagnostics.warn("playback", "stalled for 2400 ms")
        Diagnostics.problem("downloads", "the file couldn't be written")
        val report = Diagnostics.report(mapOf("App" to "Blazix test"))
        assertTrue("App: Blazix test" in report)
        assertTrue("What went wrong, by area (2 of 3 notes)" in report)
        assertTrue("  downloads: 1 (1 serious)" in report)
        assertTrue("  playback: 1\n" in report)
        val lines = report.substringAfter("Recent log, newest first (3 of 3 notes):\n").lines().filter { it.isNotBlank() }
        assertEquals(listOf("✗ downloads", "! playback", "· playback"), lines.map { it.substringAfter("UTC ").substringBefore(':') })
    }

    @Test
    fun onlyFailedOrSlowRequestsAreNotedButAllAreCounted() {
        Diagnostics.request("www.youtube.com/youtubei/v1/next", 200, 300)
        Diagnostics.request("www.youtube.com/youtubei/v1/player", 200, 5000)
        Diagnostics.request("www.youtube.com/youtubei/v1/browse", 429, 200)
        Diagnostics.request("rr1.googlevideo.com/videoplayback", 403, 100)
        Diagnostics.request("www.youtube.com/youtubei/v1/search", null, 6000, "timed out")
        val noted = Diagnostics.entries.value.map { it.level to it.text }
        assertEquals(
            listOf(
                Diagnostics.Level.Warning to "www.youtube.com/youtubei/v1/player took 5000 ms",
                Diagnostics.Level.Warning to "www.youtube.com/youtubei/v1/browse answered 429 in 200 ms",
                // A refused stream link is expected now and then, and the resolver tries another.
                Diagnostics.Level.Info to "rr1.googlevideo.com/videoplayback answered 403 in 100 ms",
                Diagnostics.Level.Problem to "www.youtube.com/youtubei/v1/search failed after 6000 ms: timed out",
            ),
            noted,
        )
        assertTrue("5 requests to the service, 3 failed, 2 slow" in Diagnostics.report(emptyMap()))
    }

    @Test
    fun aLookupWithNothingForAVideoIsNoFailure() {
        Diagnostics.request("sponsor.ajay.app/api/skipSegments", 404, 200)
        assertEquals(emptyList(), Diagnostics.entries.value)
        assertTrue("1 requests to the service, 0 failed, 0 slow" in Diagnostics.report(emptyMap()))
    }

    @Test
    fun aNoteStaysOnOneLineAndShort() {
        Diagnostics.warn("comments", "first line\nsecond line " + "x".repeat(2000))
        val text = Diagnostics.entries.value.single().text
        assertTrue('\n' !in text)
        assertEquals(600, text.length)
    }

    @Test
    fun theBugReportNamesTheProblemAndWhatHappenedAndPutsTheImportantNotesFirst() {
        Diagnostics.info("playback", "first picture after 900 ms")
        Diagnostics.problem("playback", "the player failed: codec")
        val report = Diagnostics.report(mapOf("App" to "Blazix 1.0.0 (build 10000)"), "No sound", "It stops at 0:30\n")
        assertTrue(report.startsWith("Blazix bug report, "))
        assertTrue("\nProblem: No sound\nWhat happened: It stops at 0:30\n\nApp: Blazix 1.0.0 (build 10000)\n" in report)
        assertTrue("Important, newest first (1 of 1 problems and warnings):\n" in report)
        val important = report.substringAfter("Important, newest first").substringBefore("Recent log")
        assertTrue(important.contains("✗ playback: the player failed: codec"))
        assertTrue(!important.contains("first picture"))
        assertTrue("Recent log, newest first (2 of 2 notes):" in report)
    }
}
