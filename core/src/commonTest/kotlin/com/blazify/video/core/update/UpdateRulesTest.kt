package com.blazify.video.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateRulesTest {

    private fun release(name: String, code: Int = 0) = AppRelease(name, code, "", null, emptyList(), "website")

    private fun file(name: String) = ReleaseFile(name, listOf("https://example.com/$name"), null, 0)

    @Test
    fun versionsCompareNumberByNumber() {
        assertEquals(1, UpdateRules.compare("1.0.16", "1.0.9"))
        assertEquals(-1, UpdateRules.compare("1.0.9", "1.0.16"))
        assertEquals(0, UpdateRules.compare("v1.0.0", "1.0"))
        assertEquals(1, UpdateRules.compare("2.0.0", "1.99.99"))
        assertEquals(1, UpdateRules.compare("1.0.0", "0.0.1"))
    }

    @Test
    fun aTestVersionComesBeforeItsRelease() {
        assertEquals(-1, UpdateRules.compare("1.1.0-beta.2", "1.1.0"))
        assertEquals(1, UpdateRules.compare("1.1.0-beta.2", "1.0.9"))
        assertEquals(1, UpdateRules.compare("1.1.0-beta.10", "1.1.0-beta.2"))
    }

    @Test
    fun theCodeDecidesWhenBothSidesHaveOne() {
        // The website says 10001; the name alone would call it the same.
        assertTrue(UpdateRules.isNewer(release("1.0.0", 10001), "1.0.0", 10000))
        assertFalse(UpdateRules.isNewer(release("1.0.1", 10000), "1.0.0", 10000))
        // A GitHub release has no code: the name decides.
        assertTrue(UpdateRules.isNewer(release("1.0.1"), "1.0.0", 10000))
        assertFalse(UpdateRules.isNewer(release("1.0.0"), "1.0.0", 10000))
        assertFalse(UpdateRules.isNewer(release("0.9.0"), "1.0.0", 10000))
    }

    @Test
    fun looksOnceADay() {
        val day = UpdateRules.CHECK_EVERY_MS
        assertTrue(UpdateRules.due(0, 5_000))
        assertFalse(UpdateRules.due(1_000, 1_000 + day - 1))
        assertTrue(UpdateRules.due(1_000, 1_000 + day))
        // The clock set back: look rather than wait a day from a time in the future.
        assertTrue(UpdateRules.due(10 * day, day))
    }

    @Test
    fun laterHidesOnlyThatVersion() {
        assertTrue(UpdateRules.offer(release("1.0.1"), null))
        assertFalse(UpdateRules.offer(release("1.0.1"), "1.0.1"))
        assertTrue(UpdateRules.offer(release("1.0.2"), "1.0.1"))
    }

    @Test
    fun picksTheFileForThisPhone() {
        val abis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val files = listOf(file("blazix-1.0.1-armeabi-v7a.apk"), file("blazix-1.0.1.apk"), file("blazix-1.0.1-arm64-v8a.apk"), file("notes.txt"))
        assertEquals("blazix-1.0.1-arm64-v8a.apk", UpdateRules.pickFile(files, ".apk", listOf("arm64-v8a", "armeabi-v7a"), abis)?.name)
        assertEquals("blazix-1.0.1.apk", UpdateRules.pickFile(files, ".apk", listOf("x86_64"), abis)?.name)
        assertEquals("blazix-1.0.1-armeabi-v7a.apk", UpdateRules.pickFile(files.take(1), ".apk", listOf("x86_64"), abis)?.name)
        assertNull(UpdateRules.pickFile(listOf(file("notes.txt")), ".apk"))
        // A file with nowhere to fetch it from is no file.
        assertNull(UpdateRules.pickFile(listOf(ReleaseFile("a.apk", emptyList(), null, 0)), ".apk"))
    }

    @Test
    fun checksumIsCheckedOnlyWhenGiven() {
        val hex = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"
        assertTrue(UpdateRules.checksumMatches(null, hex))
        assertTrue(UpdateRules.checksumMatches("", hex))
        assertTrue(UpdateRules.checksumMatches(hex.uppercase(), hex))
        assertTrue(UpdateRules.checksumMatches("sha256:$hex", hex))
        assertFalse(UpdateRules.checksumMatches(hex.replace('9', '8'), hex))
    }

    @Test
    fun onlyTheSameKeyMayUpdate() {
        val ours = setOf("AA11")
        assertTrue(UpdateRules.sameSigner(ours, setOf("aa11")))
        // A key rotated from ours: the new file names ours among the keys it came from.
        assertTrue(UpdateRules.sameSigner(ours, setOf("bb22", "aa11")))
        assertFalse(UpdateRules.sameSigner(ours, setOf("bb22")))
        // Nothing read on either side is never a match.
        assertFalse(UpdateRules.sameSigner(emptySet(), setOf("aa11")))
        assertFalse(UpdateRules.sameSigner(ours, emptySet()))
    }
}
