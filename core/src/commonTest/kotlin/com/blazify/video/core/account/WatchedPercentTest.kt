package com.blazify.video.core.account

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchedPercentTest {

    @Test
    fun readsHowFarEachVideoWasWatchedInEitherShape() {
        val answer = Json.parseToJsonElement(
            """
            {"contents":[
              {"videoRenderer":{"videoId":"Ab3_dE-6gH9","thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":37}}]}},
              {"lockupViewModel":{"contentId":"Cc3_dD-4eE5","contentImage":{"thumbnailViewModel":{"overlays":[
                {"thumbnailBottomOverlayViewModel":{"progressBar":{"thumbnailOverlayProgressBarViewModel":{"startPercent":82}}}}]}}}},
              {"videoRenderer":{"videoId":"Ee5_fF-6gG7"}}
            ]}
            """,
        )
        assertEquals(mapOf("Ab3_dE-6gH9" to 37, "Cc3_dD-4eE5" to 82), readWatchedPercent(answer))
    }
}
