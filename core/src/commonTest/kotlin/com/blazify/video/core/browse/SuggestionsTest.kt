package com.blazify.video.core.browse

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class SuggestionsTest {

    @Test
    fun readsTheSuggestionsInOrder() {
        val answer = """["open fi",[["open film",0,[512,433]],["open film studio",0,[512]],["",0,[]]],{"k":1}]"""
        assertEquals(listOf("open film", "open film studio"), readSuggestions(Json.parseToJsonElement(answer)))
    }

    @Test
    fun anUnexpectedAnswerHasNone() {
        assertEquals(emptyList(), readSuggestions(Json.parseToJsonElement("""{"error":1}""")))
    }
}
