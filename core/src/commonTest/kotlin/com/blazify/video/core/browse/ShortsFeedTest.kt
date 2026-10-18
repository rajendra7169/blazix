package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortsFeedTest {

    @Test
    fun startsTheFeedTheWayTheServicesOwnPageDoes() {
        assertEquals("CgtBYjNfZEUtNmdIOSoCGAw=", sequenceParams("Ab3_dE-6gH9"))
    }

    @Test
    fun readsTheIdsInOrderAndTheKeyToMore() {
        val page = readShortsPage(
            Json.parseToJsonElement(
                """
                {"entries":[
                  {"command":{"reelWatchEndpoint":{"videoId":"Ab3_dE-6gH9"}}},
                  {"command":{"somethingElse":{}}},
                  {"command":{"reelWatchEndpoint":{"videoId":"Cc3_dD-4eE5"}}},
                  {"command":{"reelWatchEndpoint":{"videoId":"Ab3_dE-6gH9"}}}
                ],"continuationEndpoint":{"continuationCommand":{"token":"more-shorts"}}}
                """,
            ),
        )
        assertEquals(listOf("Ab3_dE-6gH9", "Cc3_dD-4eE5"), page.ids)
        assertEquals("more-shorts", page.next)
    }

    @Test
    fun leavesOutTheAdvertsSlippedInAmongTheShorts() {
        val page = readShortsPage(
            Json.parseToJsonElement(
                """
                {"entries":[
                  {"command":{"reelWatchEndpoint":{"videoId":"Ab3_dE-6gH9"}}},
                  {"command":{"reelWatchEndpoint":{"videoId":"Ad0_aD-0aD0","adClientParams":{"isAd":true}}}},
                  {"adSlotRenderer":{},"command":{"reelWatchEndpoint":{"videoId":"Ad1_aD-1aD1"}}},
                  {"command":{"reelWatchEndpoint":{"videoId":"Ad2_aD-2aD2","overlay":{"reelPlayerOverlayRenderer":
                    {"badge":{"metadataBadgeRenderer":{"label":"Sponsored"}}}}}}},
                  {"command":{"reelWatchEndpoint":{"videoId":"Cc3_dD-4eE5","overlay":{"reelPlayerOverlayRenderer":{}},
                    "unserializedPrefetchData":{"playerResponse":{"adPlacements":[],"playerConfig":{"daiConfig":{}}}}}}}
                ]}
                """,
            ),
        )
        assertEquals(listOf("Ab3_dE-6gH9", "Cc3_dD-4eE5"), page.ids)
    }

    @Test
    fun anEmptyAnswerHasNoShorts() {
        val page = readShortsPage(Json.parseToJsonElement("{}"))
        assertEquals(emptyList(), page.ids)
        assertNull(page.next)
    }
}
