package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveChatTest {

    // Trimmed from a real live chat answer, every name, picture and id made up: the key to the next
    // answer and how long to wait, the two ways to read it, a message with an emoji anyone can type and
    // one of the channel's own, the owner's, a moderator's and a member's messages, a Super Chat, a paid
    // sticker, a new member, gifted memberships, the service's welcome, a stand-in to skip, and one
    // message and one person's messages taken down.
    private val live = """
    {"continuationContents":{"liveChatContinuation":{
      "continuations":[{"invalidationContinuationData":{"timeoutMs":10000,"continuation":"next-key"}}],
      "header":{"liveChatHeaderRenderer":{"viewSelector":{"sortFilterSubMenuRenderer":{"subMenuItems":[
        {"title":"Top chat","selected":true,"continuation":{"reloadContinuationData":{"continuation":"top-key"}}},
        {"title":"Live chat","selected":false,"continuation":{"reloadContinuationData":{"continuation":"all-key"}}}]}}}},
      "actions":[
        {"addChatItemAction":{"item":{"liveChatViewerEngagementMessageRenderer":{"id":"notice-1","timestampUsec":"1792493761685847",
          "message":{"runs":[{"text":"Welcome to live chat!"}]}}}}},
        {"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"m-1","timestampUsec":"1792483141299449",
          "message":{"runs":[{"text":"Hello there "},
            {"emoji":{"emojiId":"🥺","shortcuts":[":pleading_face:"],"image":{"thumbnails":[{"url":"https://img.example/e1"}]}}},
            {"emoji":{"emojiId":"UC_test/wave","shortcuts":[":wave-test:"],"isCustomEmoji":true,
              "image":{"thumbnails":[{"url":"https://img.example/w24","width":24,"height":24},{"url":"https://img.example/w48","width":48,"height":48}]}}}]},
          "authorName":{"simpleText":"@viewer_one"},
          "authorPhoto":{"thumbnails":[{"url":"https://img.example/a32","width":32,"height":32},{"url":"https://img.example/a64","width":64,"height":64}]},
          "authorExternalChannelId":"UC_viewer_one"}}}},
        {"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"m-2","timestampUsec":"1792483142000000",
          "message":{"runs":[{"text":"Thanks for coming"}]},"authorName":{"simpleText":"@test_channel"},
          "authorExternalChannelId":"UC_test_channel",
          "authorBadges":[{"liveChatAuthorBadgeRenderer":{"icon":{"iconType":"OWNER"},"tooltip":"Owner"}},
                          {"liveChatAuthorBadgeRenderer":{"icon":{"iconType":"VERIFIED"},"tooltip":"Verified"}}]}}}},
        {"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"m-3","timestampUsec":"1792483143000000",
          "message":{"runs":[{"text":"Keep it kind"}]},"authorName":{"simpleText":"@helper"},"authorExternalChannelId":"UC_helper",
          "authorBadges":[{"liveChatAuthorBadgeRenderer":{"icon":{"iconType":"MODERATOR"},"tooltip":"Moderator"}}]}}}},
        {"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"m-4","timestampUsec":"1792483144000000",
          "message":{"simpleText":"Member here"},"authorName":{"simpleText":"@member"},"authorExternalChannelId":"UC_member",
          "authorBadges":[{"liveChatAuthorBadgeRenderer":{"tooltip":"Member (2 months)","customThumbnail":{"thumbnails":[
            {"url":"https://img.example/b16","width":16,"height":16},{"url":"https://img.example/b32","width":32,"height":32}]}}}]}}}},
        {"addChatItemAction":{"item":{"liveChatPaidMessageRenderer":{"id":"sc-1","timestampUsec":"1792483145000000",
          "authorName":{"simpleText":"@supporter"},"authorExternalChannelId":"UC_supporter",
          "purchaseAmountText":{"simpleText":"$5.00"},"message":{"runs":[{"text":"Great stream"}]},
          "headerBackgroundColor":4278239141,"bodyBackgroundColor":4280150454,"bodyTextColor":4278190080}}}},
        {"addChatItemAction":{"item":{"liveChatPaidStickerRenderer":{"id":"st-1","timestampUsec":"1792483146000000",
          "authorName":{"simpleText":"@sticker_fan"},"purchaseAmountText":{"simpleText":"$2.00"},
          "sticker":{"thumbnails":[{"url":"//img.example/s72","width":72,"height":72}]},
          "backgroundColor":4278248959,"moneyChipBackgroundColor":4278248959,"moneyChipTextColor":4278190080}}}},
        {"addChatItemAction":{"item":{"liveChatMembershipItemRenderer":{"id":"mb-1","timestampUsec":"1792483147000000",
          "authorName":{"simpleText":"@new_member"},"headerSubtext":{"runs":[{"text":"Welcome to "},{"text":"Test Channel"},{"text":"!"}]}}}}},
        {"addChatItemAction":{"item":{"liveChatSponsorshipsGiftPurchaseAnnouncementRenderer":{"id":"g-1","timestampUsec":"1792483148000000",
          "authorExternalChannelId":"UC_giver","header":{"liveChatSponsorshipsHeaderRenderer":{"authorName":{"simpleText":"@giver"},
          "primaryText":{"runs":[{"text":"Gifted "},{"text":"5"},{"text":" "},{"text":"Test Channel"},{"text":" memberships"}]}}}}}}},
        {"addChatItemAction":{"item":{"liveChatPlaceholderItemRenderer":{"id":"p-1","timestampUsec":"1792483149000000"}}}},
        {"removeChatItemAction":{"targetItemId":"gone-1"}},
        {"removeChatItemByAuthorAction":{"externalChannelId":"UC_gone"}}
      ]}}}
    """

    // Trimmed from a real chat replay answer, the names made up: messages with the moment of the video
    // each was written at, the key to what follows and the key to start again from another moment.
    private val replay = """
    {"continuationContents":{"liveChatContinuation":{
      "continuations":[{"liveChatReplayContinuationData":{"timeUntilLastMessageMsec":5000,"continuation":"replay-next"}},
                       {"playerSeekContinuationData":{"continuation":"replay-seek"}}],
      "actions":[
        {"replayChatItemAction":{"videoOffsetTimeMsec":"224875","actions":[{"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{
          "id":"r-1","message":{"runs":[{"text":"First"}]},"authorName":{"simpleText":"@early"}}}}}]}},
        {"replayChatItemAction":{"videoOffsetTimeMsec":"227922","actions":[{"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{
          "id":"r-2","message":{"runs":[{"text":"Second"}]},"authorName":{"simpleText":"@later"}}}}}]}}
      ]}}}
    """

    private fun page(text: String) = assertNotNull(readChatPage(Json.parseToJsonElement(text)))

    @Test
    fun readsTheKeyTheWaitAndTheWaysToReadIt() {
        val chat = page(live)
        assertEquals("next-key", chat.next)
        assertEquals(10_000, chat.waitMs)
        assertEquals(listOf("Top chat", "Live chat"), chat.modes.map { it.title })
        assertEquals("all-key", chat.modes[1].key)
        assertTrue(chat.modes[0].selected)
        assertEquals(listOf("gone-1"), chat.removed)
        assertEquals(listOf("UC_gone"), chat.removedAuthors)
    }

    @Test
    fun readsEveryKindOfMessageAndSkipsTheStandIns() {
        val chat = page(live)
        assertEquals(listOf("notice-1", "m-1", "m-2", "m-3", "m-4", "sc-1", "st-1", "mb-1", "g-1"), chat.messages.map { it.id })
        assertEquals(ChatKind.Notice, chat.messages[0].kind)
        assertEquals("Welcome to live chat!", chat.messages[0].text)
    }

    @Test
    fun readsTheWordsAndBothKindsOfEmoji() {
        val message = page(live).messages.first { it.id == "m-1" }
        assertEquals("@viewer_one", message.author)
        assertEquals("https://img.example/a64", message.authorPicture)
        assertEquals("UC_viewer_one", message.authorChannelId)
        assertEquals(1792483141299, message.atMs)
        assertEquals(3, message.pieces.size)
        assertEquals("🥺", message.pieces[1].text)
        assertNull(message.pieces[1].emoji)
        assertEquals(":wave-test:", message.pieces[2].text)
        assertEquals("https://img.example/w48", message.pieces[2].emoji)
        assertEquals("Hello there 🥺:wave-test:", message.text)
    }

    @Test
    fun readsTheMarksBesideNames() {
        val messages = page(live).messages.associateBy { it.id }
        assertTrue(messages.getValue("m-2").isOwner)
        assertTrue(messages.getValue("m-2").isVerified)
        assertTrue(messages.getValue("m-3").isModerator)
        assertFalse(messages.getValue("m-3").isOwner)
        assertTrue(messages.getValue("m-4").isMember)
        assertEquals("https://img.example/b32", messages.getValue("m-4").memberBadge)
        assertEquals("Member here", messages.getValue("m-4").text)
    }

    @Test
    fun readsPaidMessagesMembershipsAndGifts() {
        val messages = page(live).messages.associateBy { it.id }
        val superChat = messages.getValue("sc-1")
        assertEquals(ChatKind.SuperChat, superChat.kind)
        assertEquals("$5.00", superChat.amount)
        assertEquals(4280150454, superChat.colour)
        assertEquals(4278239141, superChat.headerColour)
        assertEquals("Great stream", superChat.text)

        val sticker = messages.getValue("st-1")
        assertEquals(ChatKind.Sticker, sticker.kind)
        assertEquals("$2.00", sticker.amount)
        assertEquals("https://img.example/s72", sticker.sticker)

        val member = messages.getValue("mb-1")
        assertEquals(ChatKind.Membership, member.kind)
        assertEquals("Welcome to Test Channel!", member.header)

        val gift = messages.getValue("g-1")
        assertEquals(ChatKind.Gift, gift.kind)
        assertEquals("@giver", gift.author)
        assertEquals("Gifted 5 Test Channel memberships", gift.header)
    }

    @Test
    fun readsAReplayWithTheMomentOfEachMessage() {
        val chat = page(replay)
        assertEquals("replay-next", chat.next)
        assertEquals("replay-seek", chat.seekKey)
        assertEquals(listOf(224875L, 227922L), chat.messages.map { it.offsetMs })
        assertEquals("First", chat.messages[0].text)
    }

    @Test
    fun anAnswerWithoutAChatIsNothing() {
        assertNull(readChatPage(Json.parseToJsonElement("{}")))
    }

    @Test
    fun anAnswerWithoutAKeyIsAChatThatIsOver() {
        val chat = page("""{"continuationContents":{"liveChatContinuation":{"actions":[]}}}""")
        assertNull(chat.next)
        assertTrue(chat.messages.isEmpty())
    }
}
