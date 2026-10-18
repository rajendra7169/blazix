package com.blazify.video.core.library

import kotlin.test.Test
import kotlin.test.assertEquals

class BackupsTest {

    @Test
    fun findsChannelsInAnotherAppsExport() {
        val json = """{"app_version":"0.27","subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa","name":"First"},{"service_id":0,"url":"https://www.youtube.com/channel/UCbbbbbbbbbbbbbbbbbbbbbb","name":"Second"}]}"""
        assertEquals(listOf("First", "Second"), Backups.channelsIn(json).map { it.name })
    }

    @Test
    fun findsChannelsInTheServicesOwnTable() {
        val csv = "Channel Id,Channel Url,Channel Title\nUCaaaaaaaaaaaaaaaaaaaaaa,http://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa,First Channel\n"
        val found = Backups.channelsIn(csv)
        assertEquals(1, found.size)
        assertEquals("First Channel", found.single().name)
    }

    @Test
    fun findsChannelsInAFeedReadersList() {
        val opml = """<opml><body><outline text="Subs"><outline text="First" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=UCaaaaaaaaaaaaaaaaaaaaaa"/></outline></body></opml>"""
        assertEquals(listOf("UCaaaaaaaaaaaaaaaaaaaaaa" to "First"), Backups.channelsIn(opml).map { it.id to it.name })
    }

    @Test
    fun findsChannelsInPastedLinks() {
        val pasted = "https://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa\nhttps://www.youtube.com/channel/UCbbbbbbbbbbbbbbbbbbbbbb"
        assertEquals(2, Backups.channelsIn(pasted).size)
    }

    @Test
    fun joiningKeepsTheNewestOfEach() {
        val mine = LibraryState(subscriptions = listOf(SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "Old name", at = 1)))
        val theirs = LibraryState(subscriptions = listOf(SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "New name", at = 2), SavedChannel("UCbbbbbbbbbbbbbbbbbbbbbb", "Other", at = 3)))
        val joined = joinedWith(mine, theirs)
        assertEquals(listOf("Other", "New name"), joined.subscriptions.map { it.name })
    }
}
