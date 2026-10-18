package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CommunityTest {

    @Test
    fun readsVotes() {
        assertEquals(Votes(1200, 34), readVotes(Json.parseToJsonElement("""{"id":"x","likes":1200,"dislikes":34,"rating":4.9}""")))
        assertNull(readVotes(Json.parseToJsonElement("""{"error":1}""")))
    }

    @Test
    fun readsMarkedPartsInOrder() {
        val answer = """[{"segment":[65.5,90.25],"category":"selfpromo"},{"segment":[10,22.4],"category":"sponsor"},{"bad":1}]"""
        assertEquals(
            listOf(Segment(10_000, 22_400, "sponsor"), Segment(65_500, 90_250, "selfpromo")),
            readSegments(Json.parseToJsonElement(answer)),
        )
        assertEquals(emptyList(), readSegments(Json.parseToJsonElement("""{"message":"Not Found"}""")))
    }

    @Test
    fun countsReadTheServicesWay() {
        assertEquals("999", compactCount(999))
        assertEquals("1.2K", compactCount(1234))
        assertEquals("12K", compactCount(12_040))
        assertEquals("3.4M", compactCount(3_400_000))
        assertEquals("1B", compactCount(1_000_000_000))
    }
}
