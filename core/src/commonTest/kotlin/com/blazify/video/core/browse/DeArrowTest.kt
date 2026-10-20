package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeArrowTest {

    @Test
    fun theFirstTrustedTitleAndPictureAreTaken() {
        val answer = Json.parseToJsonElement(
            """{"titles":[{"title":"Original one","original":true,"votes":5,"locked":false},
               {"title":"Voted down","original":false,"votes":-2,"locked":false},
               {"title":"Planning dioramas in a >CaseLabs >SMA8","original":false,"votes":0,"locked":true}],
               "thumbnails":[{"timestamp":1117.99,"original":false,"votes":0,"locked":true}],
               "videoDuration":1143.9}""",
        )
        val branding = readBranding(answer)!!
        assertEquals("Planning dioramas in a CaseLabs SMA8", branding.title)
        assertEquals("https://i.ytimg.com/vi/abc/mq3.jpg", branding.pictureFor("abc"))
    }

    @Test
    fun nothingGivenIsNothing() {
        val answer = Json.parseToJsonElement("""{"titles":[],"thumbnails":[],"videoDuration":100}""")
        assertEquals(Branding.NONE, readBranding(answer))
        assertNull(Branding.NONE.pictureFor("abc"))
    }

    @Test
    fun shoutingIsCalmedButInitialsAndNumbersStay() {
        assertEquals("This Is Insane: NASA Tested 4K TV", calmTitle("THIS IS INSANE: NASA TESTED 4K TV"))
        assertEquals("I tried the NEW iPhone for a week", calmTitle("I tried the NEW iPhone for a week"))
    }
}
