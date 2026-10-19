package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MixTest {

    @Test
    fun readsAMixFromTheSidePanelOfAVideosPage() {
        val page = readMix(
            "RDAb3_dE-6gH9",
            Json.parseToJsonElement(
                """
                {"contents":{"twoColumnWatchNextResults":{"playlist":{"playlist":{
                  "titleText":{"simpleText":"Mix - Rain on a tin roof"},
                  "ownerName":{"simpleText":"Made for you"},
                  "contents":[
                    {"playlistPanelVideoRenderer":{"videoId":"Ab3_dE-6gH9","title":{"simpleText":"Rain on a tin roof"},
                      "shortBylineText":{"runs":[{"text":"Quiet Sounds","navigationEndpoint":{"browseEndpoint":{"browseId":"UCquiet"}}}]},
                      "lengthText":{"simpleText":"1:02:03"},"thumbnail":{"thumbnails":[{"url":"https://pic/1","width":120,"height":90}]}}},
                    {"playlistPanelVideoRenderer":{"videoId":"Cc3_dD-4eE5","title":{"runs":[{"text":"Waves at night"}]},
                      "shortBylineText":{"runs":[{"text":"Sea Recordings"}]},"lengthText":{"simpleText":"9:30"}}}
                  ]}}}}}
                """,
            ),
        )!!
        assertEquals("Mix - Rain on a tin roof", page.title)
        assertEquals("Made for you", page.ownerName)
        val videos = page.items.items.map { it as Item.Video }
        assertEquals(listOf("Ab3_dE-6gH9", "Cc3_dD-4eE5"), videos.map { it.id.value })
        assertEquals("Quiet Sounds", videos[0].channelName)
        assertEquals("UCquiet", videos[0].channelId)
        assertEquals(3723L, videos[0].lengthSeconds)
        assertEquals("Waves at night", videos[1].title)
        assertEquals("https://pic/1", page.cover.single().url)
    }

    @Test
    fun aPageWithNoMixHasNone() {
        assertNull(readMix("RDAb3_dE-6gH9", Json.parseToJsonElement("""{"contents":{"twoColumnWatchNextResults":{"results":{}}}}""")))
    }
}
