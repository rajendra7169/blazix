package com.blazify.video.core.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoBackupsTest {

    // The 20th of October 2026, as a day's number from 1970.
    private val today = 20_746L

    @Test
    fun aBackupIsDueOncePerDayOrWeek() {
        assertTrue(AutoBackups.isDue(-1, today, 1))
        assertFalse(AutoBackups.isDue(today, today, 1))
        assertTrue(AutoBackups.isDue(today - 1, today, 1))
        assertFalse(AutoBackups.isDue(today - 6, today, 7))
        assertTrue(AutoBackups.isDue(today - 7, today, 7))
        assertFalse(AutoBackups.isDue(-1, today, 0))
        // A clock set back since: due again rather than waiting for the old date.
        assertTrue(AutoBackups.isDue(today + 3, today, 7))
    }

    @Test
    fun eachBackupIsNamedByItsDate() {
        assertEquals("blazix-backup-2026-10-20.json", AutoBackups.fileName(today))
        assertEquals("blazix-backup-2026-01-05.json", AutoBackups.fileName(20_458))
    }

    @Test
    fun onlyTheNewestFiveAreKeptAndOtherFilesAreLeftAlone() {
        val names = (0L until 8L).map { AutoBackups.fileName(today - it) } + listOf("blazix-backup.json", "notes.txt", "blazix-subscriptions.csv")
        assertEquals((5L until 8L).map { AutoBackups.fileName(today - it) }, AutoBackups.toLetGo(names.shuffled()))
        assertEquals(emptyList(), AutoBackups.toLetGo(names.take(5)))
    }

    @Test
    fun theRowSaysWhenAndHowOften() {
        assertEquals("Every week", AutoBackups.periodText(7))
        assertEquals("Off", AutoBackups.periodText(0))
        assertEquals("Last backed up today", AutoBackups.lastText(today, today))
        assertEquals("Last backed up yesterday", AutoBackups.lastText(today - 1, today))
        assertEquals("Last backed up 13 Oct", AutoBackups.lastText(today - 7, today))
        assertEquals("Not backed up yet", AutoBackups.lastText(-1, today))
    }
}
