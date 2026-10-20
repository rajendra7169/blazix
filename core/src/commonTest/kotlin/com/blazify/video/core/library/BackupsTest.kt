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

    private val followed = listOf(
        SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "Plain Name"),
        SavedChannel("UCbbbbbbbbbbbbbbbbbbbbbb", "Tools, Tips & \"Tricks\""),
        SavedChannel("UCcccccccccccccccccccccc", "Café Ñandú 日本"),
    )

    @Test
    fun subscriptionsGoOutAsTheListOtherAppsRead() {
        assertEquals(
            """{"app_version":"0.0.1","app_version_int":1,"subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa","name":"Plain Name"}]}""",
            Backups.subscriptionsJson(followed.take(1)),
        )
    }

    @Test
    fun subscriptionsGoOutAsTheServicesOwnTable() {
        assertEquals(
            "Channel Id,Channel Url,Channel Title\n" +
                "UCaaaaaaaaaaaaaaaaaaaaaa,http://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa,Plain Name\n" +
                "UCbbbbbbbbbbbbbbbbbbbbbb,http://www.youtube.com/channel/UCbbbbbbbbbbbbbbbbbbbbbb,\"Tools, Tips & \"\"Tricks\"\"\"\n",
            Backups.subscriptionsCsv(followed.take(2)),
        )
    }

    @Test
    fun bothExportsComeBackWhole() {
        val names = followed.map { it.id to it.name }
        assertEquals(names, Backups.channelsIn(Backups.subscriptionsJson(followed)).map { it.id to it.name })
        assertEquals(names, Backups.channelsIn(Backups.subscriptionsCsv(followed)).map { it.id to it.name })
    }

    @Test
    fun aNameWithAnAtInAFileIsNotAnotherChannel() {
        val file = Backups.subscriptionsCsv(listOf(SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "Talks @home")))
        assertEquals(emptyList(), Backups.handlesIn(file))
        assertEquals(listOf("@someone"), Backups.handlesIn("https://www.youtube.com/@someone\nhttps://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa"))
    }

    @Test
    fun joiningKeepsTheNewestOfEach() {
        val mine = LibraryState(subscriptions = listOf(SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "Old name", at = 1)))
        val theirs = LibraryState(subscriptions = listOf(SavedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "New name", at = 2), SavedChannel("UCbbbbbbbbbbbbbbbbbbbbbb", "Other", at = 3)))
        val joined = joinedWith(mine, theirs)
        assertEquals(listOf("Other", "New name"), joined.subscriptions.map { it.name })
    }
}
