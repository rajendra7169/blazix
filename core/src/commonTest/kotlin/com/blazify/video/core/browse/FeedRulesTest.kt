package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedRulesTest {

    private fun video(title: String, channel: String = "Open Film Studio", badges: List<String> = emptyList()) = Item.Video(
        VideoId.of("Ab3_dE-6gH9")!!, title, channel, "UCabcdefghijklmnopqrstuv", 60, null, null, emptyList(),
        isLive = false, isShort = false, badges = badges,
    )

    @Test
    fun membersOnlyVideosAreLeftOutUnlessAskedFor() {
        val members = video("A behind the scenes cut", badges = listOf("Members only"))
        assertFalse(FeedRules().allows(members))
        assertTrue(FeedRules(hideMembersOnly = false).allows(members))
        assertTrue(FeedRules().allows(video("An open film")))
    }

    @Test
    fun aBlockedWordHidesTitlesAndChannelsWhateverTheCase() {
        val rules = FeedRules(blockedWords = listOf("  spoiler ", "Loud Channel", ""))
        assertFalse(rules.allows(video("Season finale SPOILERS inside")))
        assertFalse(rules.allows(video("A quiet walk", channel = "The loud channel")))
        assertTrue(rules.allows(video("A quiet walk")))
        assertFalse(rules.allows(Item.Channel("UCabcdefghijklmnopqrstuv", "Loud Channel", null, null, null, emptyList())))
    }
}
