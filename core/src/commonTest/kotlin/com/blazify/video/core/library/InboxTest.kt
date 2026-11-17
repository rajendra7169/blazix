package com.blazify.video.core.library

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InboxTest {

    private var nowMs = 1_000_000_000_000L
    private fun inbox(settings: MapSettings = MapSettings()) = Inbox(settings) { nowMs }

    private fun alert(id: String, hoursAgo: Long = 1) =
        InboxAlert(id, "Title $id", "Test Channel", "UC_test", null, nowMs - hoursAgo * 3_600_000, read = false)

    @Test
    fun newestAlertsComeFirstAndAVideoIsListedOnce() {
        val inbox = inbox()
        inbox.keep(alert("a"))
        inbox.keepAll(listOf(alert("b"), alert("c")))
        assertEquals(listOf("b", "c", "a"), inbox.current.map { it.videoId })
        inbox.markRead("a")
        inbox.keep(alert("a"))
        // Told again, it moves to the top and stays read.
        assertEquals(listOf("a", "b", "c"), inbox.current.map { it.videoId })
        assertTrue(inbox.current.first().read)
        assertEquals(2, inbox.unread)
    }

    @Test
    fun alertsAreMarkedReadOneByOneOrAllAndCanBeRemoved() {
        val inbox = inbox()
        inbox.keepAll(listOf(alert("a"), alert("b"), alert("c")))
        inbox.markRead("b")
        assertEquals(2, inbox.unread)
        inbox.markUnread("b")
        assertEquals(3, inbox.unread)
        inbox.markAllRead()
        assertEquals(0, inbox.unread)
        inbox.remove("b")
        assertEquals(listOf("a", "c"), inbox.current.map { it.videoId })
    }

    @Test
    fun onlyTheNewestTwoHundredStay() {
        val inbox = inbox()
        (1..250).forEach { inbox.keep(alert("v$it")) }
        assertEquals(200, inbox.current.size)
        assertEquals("v250", inbox.current.first().videoId)
        assertEquals("v51", inbox.current.last().videoId)
    }

    @Test
    fun alertsAreKeptAcrossRestarts() {
        val settings = MapSettings()
        inbox(settings).keep(alert("a"))
        inbox(settings).markRead("a")
        assertEquals(listOf("a"), inbox(settings).current.map { it.videoId })
        assertTrue(inbox(settings).current.single().read)
    }

    @Test
    fun anAlertSaysHowLongAgoItsVideoCameOut() {
        assertEquals("3 hours ago", alert("a", hoursAgo = 3).agoText(nowMs))
    }

    @Test
    fun anAlertOpensItsVideo() {
        val video = InboxAlert("AAAAAAAAAAA", "A title", "Test Channel", "UC_test", "https://i.ytimg.com/vi/AAAAAAAAAAA/mqdefault.jpg", nowMs, read = false).toItem()
        assertEquals("AAAAAAAAAAA", video?.id?.value)
        assertEquals("Test Channel", video?.channelName)
        assertEquals(1, video?.thumbnails?.size)
        assertEquals(null, InboxAlert("not an id", "A title", null, null, null, nowMs, read = false).toItem())
    }

    @Test
    fun theServiceIsAskedAtMostEveryQuarterOfAnHour() {
        val inbox = inbox()
        assertTrue(inbox.claimServiceCheck())
        assertFalse(inbox.claimServiceCheck())
        nowMs += 14 * 60_000
        assertFalse(inbox.claimServiceCheck())
        nowMs += 2 * 60_000
        assertTrue(inbox.claimServiceCheck())
    }

    @Test
    fun theBellCountsOnlyWhatIsNewSinceThePersonLooked() {
        val inbox = inbox()
        inbox.heardUnseen(5)
        assertEquals(5, inbox.serviceUnseenNow)
        inbox.sawService()
        assertEquals(0, inbox.serviceUnseenNow)
        // The service still counts the five it counted before, and two more.
        inbox.heardUnseen(5)
        assertEquals(0, inbox.serviceUnseenNow)
        inbox.heardUnseen(7)
        assertEquals(2, inbox.serviceUnseenNow)
        // The service started counting afresh: all it counts now are new.
        inbox.sawService()
        inbox.heardUnseen(1)
        assertEquals(1, inbox.serviceUnseenNow)
    }

    @Test
    fun notificationsOpenedHereAreRememberedAndForgottenOnSigningOut() {
        val settings = MapSettings()
        val inbox = inbox(settings)
        inbox.heardUnseen(3)
        inbox.markServiceOpened("n1")
        assertTrue(inbox(settings).openedOnService("n1"))
        assertEquals(3, inbox(settings).serviceUnseenNow)
        val counts = mutableListOf<Int>()
        val watching = inbox.watchServiceUnseen { counts += it }
        inbox.forgetService()
        watching.close()
        assertFalse(inbox.openedOnService("n1"))
        assertEquals(listOf(3, 0), counts)
    }

    @Test
    fun anotherAccountInUseStartsItsOwnCount() {
        val inbox = inbox()
        inbox.serviceFor("first")
        assertTrue(inbox.claimServiceCheck())
        inbox.heardUnseen(4)
        inbox.markServiceOpened("n1")
        // The same account again keeps what it had.
        inbox.serviceFor("first")
        assertEquals(4, inbox.serviceUnseenNow)
        // Another account: nothing of the first one's shows, and the service may be asked at once.
        inbox.serviceFor("second")
        assertEquals(0, inbox.serviceUnseenNow)
        assertFalse(inbox.openedOnService("n1"))
        assertTrue(inbox.claimServiceCheck())
    }
}
