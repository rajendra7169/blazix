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
    fun wholeVideoLabelsComeApartFromTheParts() {
        val answer = """[
            {"category":"sponsor","actionType":"full","segment":[0,0]},
            {"category":"exclusive_access","actionType":"full","segment":[0,0]},
            {"category":"sponsor","actionType":"skip","segment":[30,45]},
            {"category":"selfpromo","actionType":"skip","segment":[5,9]},
            {"category":"poi_highlight","actionType":"poi","segment":[60,60]},
            {"category":"filler","actionType":"full","segment":[0,0]}
        ]"""
        val marks = readMarks(Json.parseToJsonElement(answer), partsOf = setOf("sponsor", HIGHLIGHT))
        // Self promotion was asked for only as a label, so its part is left out.
        assertEquals(listOf(Segment(30_000, 45_000, "sponsor"), Segment(60_000, 60_000, HIGHLIGHT)), marks.parts)
        assertEquals(listOf(WholeVideo.Sponsored, WholeVideo.ExclusiveAccess), marks.whole)
        assertEquals(emptyList(), readMarks(Json.parseToJsonElement("""[{"category":"sponsor","actionType":"skip","segment":[1,2]}]""")).whole)
    }

    @Test
    fun veryShortPartsAreLeftToPlay() {
        val parts = listOf(Segment(0, 800, "sponsor"), Segment(10_000, 12_000, "selfpromo"), Segment(20_000, 25_000, "sponsor"), Segment(30_000, 30_000, HIGHLIGHT))
        assertEquals(parts.take(3), skippableParts(parts, 0))
        assertEquals(parts.subList(1, 3), skippableParts(parts, 1))
        assertEquals(parts.subList(1, 3), skippableParts(parts, 2))
        assertEquals(listOf(parts[2]), skippableParts(parts, 3))
        assertEquals(listOf(parts[2]), skippableParts(parts, 5))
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
