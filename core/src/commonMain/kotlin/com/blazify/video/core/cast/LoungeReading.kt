package com.blazify.video.core.cast

import com.blazify.video.core.net.EngineJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** One thing a TV app said over the link: its number, its kind, and what came with it. */
internal data class LoungeEvent(val id: Int, val type: String, val args: List<JsonElement>)

/**
 * Gathers the TV link's answer, which comes as numbered chunks of JSON, each after a line holding
 * its length and often spread over several lines, into whole chunks. The lengths are skipped and the
 * brackets counted instead, so a length counted in other units can't cut a chunk short.
 */
internal class ChunkReader {
    private val chunk = StringBuilder()
    private var depth = 0
    private var inText = false
    private var escaped = false

    /** Takes one line of the answer and gives back each chunk it completes. */
    fun feed(line: String): List<String> {
        if (depth == 0 && line.isBlank()) return emptyList()
        if (depth == 0 && line.trim().all { it.isDigit() }) return emptyList()
        val done = mutableListOf<String>()
        for (char in line) {
            if (depth == 0) {
                if (char != '[') continue
                chunk.clear()
            }
            chunk.append(char)
            if (inText) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inText = false
                }
                continue
            }
            when (char) {
                '"' -> inText = true
                '[' -> depth++
                ']' -> if (--depth == 0) done += chunk.toString()
            }
        }
        if (depth > 0) chunk.append('\n')
        return done
    }
}

/** The events in one chunk: an array of `[number, [kind, ...]]`. */
internal fun readEvents(chunk: String): List<LoungeEvent> {
    val all = runCatching { EngineJson.parseToJsonElement(chunk) }.getOrNull() as? JsonArray ?: return emptyList()
    return all.mapNotNull { entry ->
        val pair = entry as? JsonArray ?: return@mapNotNull null
        val id = (pair.getOrNull(0) as? JsonPrimitive)?.content?.toIntOrNull() ?: return@mapNotNull null
        val body = pair.getOrNull(1) as? JsonArray ?: return@mapNotNull null
        val type = (body.getOrNull(0) as? JsonPrimitive)?.content ?: return@mapNotNull null
        LoungeEvent(id, type, body.drop(1))
    }
}

/** The events in a whole answer, as the first answer of a link comes. */
internal fun readAllEvents(answer: String): List<LoungeEvent> {
    val reader = ChunkReader()
    return answer.lines().flatMap { reader.feed(it) }.flatMap { readEvents(it) }
}
