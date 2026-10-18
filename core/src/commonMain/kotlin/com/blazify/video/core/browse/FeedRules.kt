package com.blazify.video.core.browse

import com.blazify.video.core.settings.Preferences

/**
 * What feeds and results leave out, besides what the person hid one by one:
 * videos only a channel's paying members can watch, and anything whose title or
 * channel holds a word or name the person blocked.
 */
data class FeedRules(val blockedWords: List<String> = emptyList(), val hideMembersOnly: Boolean = true) {

    private val words = blockedWords.map { it.trim() }.filter { it.isNotEmpty() }

    /** Whether [item] may show. */
    fun allows(item: Item): Boolean = when (item) {
        is Item.Video -> {
            !(hideMembersOnly && item.badges.any { it.contains("members", ignoreCase = true) }) &&
                !blocks(item.title) && !blocks(item.channelName)
        }
        is Item.Channel -> !blocks(item.name)
        is Item.Playlist -> !blocks(item.title)
    }

    private fun blocks(text: String?): Boolean = text != null && words.any { text.contains(it, ignoreCase = true) }
}

/** The feed rules these settings ask for. */
fun Preferences.feedRules(): FeedRules = FeedRules(blockedWords, hideMembersOnly)
