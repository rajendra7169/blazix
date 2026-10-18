package com.blazify.video.core.library

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryStoreTest {

    private var clock = 1_000L
    private fun store(settings: MapSettings = MapSettings()) = LibraryStore(settings) { clock++ }

    private val first = SavedVideo("Ab3_dE-6gH9", "First", lengthSeconds = 600)
    private val second = SavedVideo("Cc3_dD-4eE5", "Second", lengthSeconds = 300)

    @Test
    fun startsEmpty() {
        assertEquals(LibraryState(), store().current)
    }

    @Test
    fun watchingPutsAVideoOnTopOnceAndKeepsWhereItStopped() {
        val store = store()
        store.watched(first)
        store.progress(first.id, 120, null)
        store.watched(second)
        store.watched(first)
        assertEquals(listOf(first.id, second.id), store.current.history.map { it.id })
        assertEquals(120, store.current.positionOf(first.id))
        assertEquals(listOf(first.id), store.current.unfinished.map { it.id }, "the second was never started")
    }

    @Test
    fun aVideoWatchedToTheEndIsNotUnfinished() {
        val store = store()
        store.watched(first, positionSeconds = 590)
        assertTrue(store.current.unfinished.isEmpty())
    }

    @Test
    fun togglesAddAndRemove() {
        val store = store()
        store.toggleLike(first)
        store.toggleWatchLater(second)
        store.toggleSubscription(SavedChannel("UC_test_channel", "Test Channel"))
        store.togglePlaylist(SavedPlaylist("PL_test_list", "A test playlist"))
        assertTrue(store.current.isLiked(first.id))
        assertTrue(store.current.isInWatchLater(second.id))
        assertTrue(store.current.isSubscribed("UC_test_channel"))
        assertTrue(store.current.isSaved("PL_test_list"))
        store.toggleLike(first)
        store.toggleSubscription(SavedChannel("UC_test_channel", "Test Channel"))
        assertFalse(store.current.isLiked(first.id))
        assertFalse(store.current.isSubscribed("UC_test_channel"))
    }

    @Test
    fun theLibraryIsKeptForTheNextStartAndWatchersHearChanges() {
        val settings = MapSettings()
        val heard = mutableListOf<Int>()
        val handle = store(settings).also { it.watch { library -> heard += library.history.size } }
        handle.watched(first)
        handle.clearHistory()
        assertEquals(listOf(0, 1, 0), heard)
        handle.watched(second)
        assertEquals(listOf(second.id), store(settings).current.history.map { it.id })
    }

    @Test
    fun searchesAreKeptNewestFirstOnceEach() {
        val store = store()
        store.searched("open films")
        store.searched("  animation ")
        store.searched("Open Films")
        store.searched(" ")
        assertEquals(listOf("Open Films", "animation"), store.current.searches)
        store.forgetSearch("animation")
        assertEquals(listOf("Open Films"), store.current.searches)
    }

    @Test
    fun anUnreadableValueStartsEmpty() {
        val settings = MapSettings("library" to "not json")
        assertEquals(LibraryState(), store(settings).current)
    }
}
