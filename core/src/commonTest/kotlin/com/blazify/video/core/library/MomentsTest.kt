package com.blazify.video.core.library

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class MomentsTest {

    private var clock = 1000L
    private val store = LibraryStore(MapSettings()) { clock++ }

    @Test
    fun markingTheSameSecondAgainChangesItsNote() {
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 83_400, note = "first"))
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 83_900, note = "better"))
        assertEquals(listOf("better"), store.current.moments.map { it.note })
    }

    @Test
    fun aVideosMomentsComeInTheOrderOfTheVideo() {
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 90_000))
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 10_000))
        store.mark(Moment("aqz-KE-bpKQ", "A film", atMs = 5_000))
        assertEquals(listOf(10_000L, 90_000L), store.current.momentsOf("dQw4w9WgXcQ").map { it.atMs })
    }

    @Test
    fun forgettingTakesOnlyThatOne() {
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 10_000))
        store.mark(Moment("dQw4w9WgXcQ", "A talk", atMs = 20_000))
        store.forgetMoment("dQw4w9WgXcQ@10")
        assertEquals(listOf(20_000L), store.current.moments.map { it.atMs })
    }

    @Test
    fun aRestoredBackupKeepsBothSidesMoments() {
        val mine = LibraryState(moments = listOf(Moment("dQw4w9WgXcQ", "A talk", atMs = 10_000, at = 5)))
        val theirs = LibraryState(moments = listOf(Moment("aqz-KE-bpKQ", "A film", atMs = 5_000, at = 6)))
        assertEquals(setOf("dQw4w9WgXcQ@10", "aqz-KE-bpKQ@5"), joinedWith(mine, theirs).moments.map { it.key }.toSet())
    }

    @Test
    fun itsLinkOpensTheVideoAtThatSecond() {
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=83", Moment("dQw4w9WgXcQ", "A talk", atMs = 83_900).link)
    }
}
