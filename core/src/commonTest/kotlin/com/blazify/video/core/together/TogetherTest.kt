package com.blazify.video.core.together

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TogetherTest {

    private val video = TogetherVideo("Ab3_dE-6gH9", "An open film", "Open Film Studio", 600_000, "https://i.ytimg.com/vi/Ab3_dE-6gH9/mqdefault.jpg")

    @Test
    fun messagesComeBackAsTheyWent() {
        val bytes = envelope("playback_action", WireWriter().string(1, "play").string(2, video.id).long(3, 61_500).message(4, video.wire()).long(11, 1_760_000_000_123))
        val outer = WireReader(bytes)
        assertEquals("playback_action", outer.string(1))
        val inner = WireReader(outer.bytes(2))
        assertEquals("play", inner.string(1))
        assertEquals(61_500, inner.long(3))
        assertEquals(1_760_000_000_123, inner.long(11), "large numbers survive")
        assertEquals(video, inner.message(4)?.video())
    }

    @Test
    fun emptyFieldsAreLeftOutAndReadAsNothing() {
        val reader = WireReader(WireWriter().string(1, "").long(2, 0).bool(3, false).toBytes())
        assertEquals("", reader.string(1))
        assertEquals(0, reader.long(2))
        assertNull(reader.message(4))
        assertEquals(0, WireWriter().string(1, "").toBytes().size)
    }

    @Test
    fun repeatedMessagesAndFloatsAreRead() {
        val state = WireWriter()
            .string(1, "ROOM42")
            .message(3, WireWriter().string(1, "u1").string(2, "Asha").bool(3, true).bool(4, true))
            .message(3, WireWriter().string(1, "u2").string(2, "Bikash").bool(4, true))
            .float(8, 0.75f)
        val reader = WireReader(state.toBytes())
        assertEquals(listOf("Asha", "Bikash"), reader.messages(3).map { it.string(2) })
        assertTrue(reader.messages(3).first().bool(3))
        assertEquals(0.75f, reader.float(8))
    }

    @Test
    fun theRoomMovesOnWhilePlaying() {
        val room = RoomPlayback(video, playing = true, positionMs = 10_000, atServerMs = 1_000_000, revision = 1)
        assertEquals(15_000, room.positionAt(1_005_000))
        assertEquals(10_000, room.copy(playing = false).positionAt(1_005_000), "paused, it stays")
        assertEquals(600_000, room.positionAt(9_000_000), "never past the end")
    }

    @Test
    fun aGuestOpensTheRoomsVideoThenKeepsUp() {
        val room = RoomPlayback(video, playing = true, positionMs = 30_000, atServerMs = 1_000_000, revision = 2)
        assertEquals(listOf<FollowStep>(FollowStep.Open(video, 32_000, play = true)), TogetherRules.follow(room, LocalPlay(null, 0, false, false), 1_002_000))
        assertEquals(emptyList(), TogetherRules.follow(room, LocalPlay(video.id, 0, false, loading = true), 1_002_000), "opening, it waits")
        assertEquals(emptyList(), TogetherRules.follow(room, LocalPlay(video.id, 31_200, true, false), 1_002_000), "close enough")
        assertEquals(
            listOf(FollowStep.SeekTo(32_000 + TogetherRules.SEEK_LEAD_MS), FollowStep.Play),
            TogetherRules.follow(room, LocalPlay(video.id, 5_000, false, false), 1_002_000),
        )
        assertEquals(listOf<FollowStep>(FollowStep.Pause), TogetherRules.follow(room.copy(playing = false, positionMs = 32_000), LocalPlay(video.id, 32_100, true, false), 1_002_000))
    }

    @Test
    fun theHostSharesThenPlaysPausesAndJumps() {
        val empty = RoomPlayback.nothing
        assertEquals(listOf<LeadStep>(LeadStep.Share(video)), TogetherRules.lead(empty, LocalPlay(video.id, 0, true, false), video, 0))
        val shared = RoomPlayback(video, playing = false, positionMs = 0, atServerMs = 1_000_000, revision = 1)
        assertEquals(listOf<LeadStep>(LeadStep.Play(4_000)), TogetherRules.lead(shared, LocalPlay(video.id, 4_000, true, false), video, 1_000_500))
        val playing = shared.copy(playing = true, positionMs = 4_000)
        assertEquals(emptyList(), TogetherRules.lead(playing, LocalPlay(video.id, 5_000, true, false), video, 1_001_500), "as expected, nothing to say")
        assertEquals(listOf<LeadStep>(LeadStep.Seek(90_000)), TogetherRules.lead(playing, LocalPlay(video.id, 90_000, true, false), video, 1_001_500))
        assertEquals(listOf<LeadStep>(LeadStep.Pause(5_000)), TogetherRules.lead(playing, LocalPlay(video.id, 5_000, false, false), video, 1_001_500))
        assertEquals(emptyList(), TogetherRules.lead(playing, LocalPlay("Other_vid01", 0, true, false), video, 0), "the player still on another video")
        assertEquals(emptyList(), TogetherRules.lead(empty, LocalPlay(video.id, 0, true, false), video.copy(title = ""), 0), "no title yet")
        assertEquals(emptyList(), TogetherRules.lead(empty, LocalPlay(video.id, 0, true, false), video.copy(durationMs = 0), 0), "no length yet")
    }

    @Test
    fun codesAreTidiedAndInvitationsCarryThem() {
        assertEquals("AB12CD", TogetherRules.tidyCode(" ab12-cd "))
        assertTrue("blazix://together?room=AB12CD" in TogetherRules.invitation("AB12CD"))
    }
}
