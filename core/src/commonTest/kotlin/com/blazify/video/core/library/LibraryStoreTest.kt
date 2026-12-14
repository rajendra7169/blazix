package com.blazify.video.core.library

import com.blazify.video.core.account.AccountLibrary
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
        store.progress(first.id, 120, 0)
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
        handle.saveNow()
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
    fun playlistsThePersonMakes() {
        val store = store()
        val id = store.createPlaylist("  Weekend  ", first)
        val empty = store.createPlaylist(" ", null)
        assertEquals(listOf("My playlist", "Weekend"), store.current.myPlaylists.map { it.name }, "newest first, a blank name gets one")

        store.toggleInPlaylist(id, second)
        assertEquals(listOf(first.id, second.id), store.current.myPlaylist(id)!!.videos.map { it.id }, "added at the end")
        store.toggleInPlaylist(id, first)
        assertFalse(store.current.myPlaylist(id)!!.has(first.id))

        store.renamePlaylist(id, "Sunday")
        assertEquals("Sunday", store.current.myPlaylist(id)!!.name)
        store.deletePlaylist(empty)
        assertEquals(listOf(id), store.current.myPlaylists.map { it.id })
    }

    @Test
    fun theAccountsLibraryJoinsWhatIsOnTheDevice() {
        val store = store()
        store.watched(first)
        store.progress(first.id, 120, 600)
        store.toggleSubscription(SavedChannel("UC_mine", "Mine"))
        val theirs = AccountLibrary(
            subscriptions = listOf(SavedChannel("UC_theirs", "Theirs").toItem(), SavedChannel("UC_mine", "Mine").toItem()),
            liked = listOfNotNull(second.toItem()),
            watchLater = emptyList(),
            history = listOfNotNull(first.toItem(), second.toItem()),
            playlists = listOf(SavedPlaylist("PL_theirs", "Their list").toItem()),
        )
        store.mergeAccount(theirs)
        val library = store.current
        assertEquals(listOf("UC_theirs", "UC_mine"), library.subscriptions.map { it.id })
        assertTrue(library.isLiked(second.id))
        assertEquals(listOf(first.id, second.id), library.history.map { it.id }, "the device's history first, then what the account adds")
        assertEquals(120, library.positionOf(first.id), "where it stopped is kept")
        assertTrue(library.isSaved("PL_theirs"))
    }

    @Test
    fun aVideoWatchedOnAnotherDeviceComesFirstWithWhereItWasLeft() {
        val store = store()
        store.watched(first)
        store.progress(first.id, 60, 600)
        // The account lists what the other device watched first, newest first, with how far it got.
        val elsewhere = SavedVideo("Ee5_fF-6gG7", "Watched elsewhere", lengthSeconds = 1000)
        store.mergeAccount(
            AccountLibrary(
                subscriptions = emptyList(),
                liked = emptyList(),
                watchLater = emptyList(),
                history = listOfNotNull(elsewhere.toItem(), first.toItem()),
                playlists = emptyList(),
                watchedPercent = mapOf(elsewhere.id to 40, first.id to 50),
            ),
        )
        val library = store.current
        assertEquals(listOf(elsewhere.id, first.id), library.history.map { it.id })
        assertEquals(400, library.positionOf(elsewhere.id), "it continues where the other device left it")
        assertEquals(300, library.positionOf(first.id), "the other device got further into this one")
        assertTrue(library.history.first().isUnfinished, "so it shows in Continue watching")
    }

    @Test
    fun aVideoKnownFromLongAgoComesBackUpWhenAnotherDeviceWatchesIt() {
        val store = store()
        // Joined from the account long ago with no time of its own, it sits at the bottom here.
        val old = SavedVideo("Gg7_hH-8iI9", "Watched long ago", lengthSeconds = 600)
        store.mergeAccount(AccountLibrary(emptyList(), emptyList(), emptyList(), listOfNotNull(old.toItem()), emptyList()))
        store.watched(first)
        store.watched(second)
        assertEquals(listOf(second.id, first.id, old.id), store.current.history.map { it.id })
        // Another device watches it again: the account now lists it first.
        store.mergeAccount(
            AccountLibrary(emptyList(), emptyList(), emptyList(), listOfNotNull(old.toItem(), second.toItem(), first.toItem()), emptyList(), watchedPercent = mapOf(old.id to 50)),
        )
        assertEquals(listOf(old.id, second.id, first.id), store.current.history.map { it.id })
        assertEquals(300, store.current.positionOf(old.id))
    }

    @Test
    fun aVideoAnotherDeviceJustWatchedComesAboveWhatThisDeviceWatchedEarlier() {
        val store = store()
        val elsewhere = SavedVideo("Ee5_fF-6gG7", "Watched elsewhere", lengthSeconds = 1000)
        val later = SavedVideo("Hh8_iI-9jJ0", "Watched elsewhere later", lengthSeconds = 500)
        fun account(vararg videos: SavedVideo) =
            AccountLibrary(emptyList(), emptyList(), emptyList(), videos.mapNotNull { it.toItem() }, emptyList())
        store.watched(first)
        store.mergeAccount(account(first))
        // This device watches something the account never lists; then another device watches a video
        // this one has never seen, and the account lists it above the one this device knows.
        store.watched(second)
        store.mergeAccount(account(elsewhere, first))
        assertEquals(listOf(elsewhere.id, second.id, first.id), store.current.history.map { it.id })
        // At the next look, only what is new above the last look's newest comes up; the rest stay put.
        store.mergeAccount(account(later, elsewhere, first))
        assertEquals(listOf(later.id, elsewhere.id, second.id, first.id), store.current.history.map { it.id })
        // A paused history answers with nothing, and the last look's newest stays to go by.
        store.mergeAccount(account())
        assertEquals(listOf(later.id, elsewhere.id, first.id), store.current.accountHistoryHead.take(3))
    }

    @Test
    fun hiddenVideosAndChannelsStayOutOfFeeds() {
        val store = store()
        store.notInterested(first.id)
        store.dontRecommend("UC_test_channel")
        store.notInterested(first.id)
        assertEquals(listOf(first.id), store.current.hiddenVideos, "once each")
        assertTrue(store.current.isHidden(first.id, null))
        assertTrue(store.current.isHidden(second.id, "UC_test_channel"))
        assertFalse(store.current.isHidden(second.id, "UC_other"))
        store.unhideAll()
        assertFalse(store.current.isHidden(first.id, null))
    }

    @Test
    fun anUnreadableValueStartsEmpty() {
        val settings = MapSettings("library" to "not json")
        assertEquals(LibraryState(), store(settings).current)
    }

    @Test
    fun aWholeQueueSavedIntoAPlaylistAddsOnlyWhatItLacksInOrder() {
        val store = store()
        val third = SavedVideo("Ee5_fF-6gG7", "Third", lengthSeconds = 200)
        val id = store.createPlaylist("Evening", second)
        assertEquals(2, store.addToPlaylist(id, listOf(first, second, third, first)))
        assertEquals(listOf(second.id, first.id, third.id), store.current.myPlaylist(id)!!.videos.map { it.id })
        // Saved again, nothing changes and nothing is taken out.
        assertEquals(0, store.addToPlaylist(id, listOf(third, first)))
        assertEquals(3, store.current.myPlaylist(id)!!.videos.size)
        assertEquals(0, store.addToPlaylist("my-none", listOf(first)))
    }
}
