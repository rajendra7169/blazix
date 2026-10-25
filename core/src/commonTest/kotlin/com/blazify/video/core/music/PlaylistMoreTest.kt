package com.blazify.video.core.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistMoreTest {

    /** A playlist row as the service lists it: its video, its name, its artist and its length. */
    private fun row(id: String, title: String) = """
        {"musicResponsiveListItemRenderer": {
          "playlistItemData": {"videoId": "$id"},
          "flexColumns": [
            {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "$title"}]}}},
            {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "A band", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCabcdefghijklmnopqrstuv"}}}]}}}
          ],
          "fixedColumns": [{"musicResponsiveListItemFixedColumnRenderer": {"text": {"runs": [{"text": "3:25"}]}}}]
        }}
    """

    private fun parse(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun rowsToAppendAreReadWithTheKeyInTheirLast() {
        val answer = parse(
            """{"onResponseReceivedActions": [{"appendContinuationItemsAction": {"continuationItems": [
                ${row("Ab3_dE-6gH9", "First tune")},
                ${row("Cc3_dD-4eE5", "Second tune")},
                {"continuationItemRenderer": {"continuationEndpoint": {"continuationCommand": {"token": "PART3"}}}}
            ]}}]}""",
        )
        val more = readPlaylistMore(answer)!!
        assertEquals(listOf("Ab3_dE-6gH9", "Cc3_dD-4eE5"), more.songs.map { it.id.value })
        assertEquals(205, more.songs.first().lengthSeconds)
        assertEquals("A band", more.songs.first().artistNames)
        assertEquals("PART3", more.next)
    }

    @Test
    fun theShelfsOwnContinuationIsReadTooAndTheLastPartHasNoKey() {
        val answer = parse(
            """{"continuationContents": {"musicPlaylistShelfContinuation": {"contents": [
                ${row("Ab3_dE-6gH9", "First tune")}
            ]}}}""",
        )
        val more = readPlaylistMore(answer)!!
        assertEquals(1, more.songs.size)
        assertNull(more.next)
    }

    @Test
    fun anAnswerWithNoSongsInItIsNoPart() {
        assertNull(readPlaylistMore(parse("""{"responseContext": {}}""")))
    }
}
