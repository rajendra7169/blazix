package com.blazify.video.core.net

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Small helpers for walking the service's deeply nested answers, where any
// level may be missing. Every step returns null instead of throwing, so a
// changed shape loses one field rather than the whole result.

internal fun JsonElement?.obj(vararg path: String): JsonObject? {
    var node: JsonElement? = this
    for (key in path) node = (node as? JsonObject)?.get(key)
    return node as? JsonObject
}

internal fun JsonElement?.arr(vararg path: String): JsonArray? {
    if (path.isEmpty()) return this as? JsonArray
    return (obj(*path.dropLast(1).toTypedArray()) ?: return null)[path.last()] as? JsonArray
}

internal fun JsonElement?.str(vararg path: String): String? {
    val parent = if (path.size > 1) obj(*path.dropLast(1).toTypedArray()) else this as? JsonObject
    return (parent?.get(path.last()) as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** The words in any of the service's text shapes: `simpleText`, `runs`, or `content`. */
internal fun JsonElement?.text(): String? {
    val node = this as? JsonObject ?: return null
    node.str("simpleText")?.let { return it }
    node.str("content")?.let { return it }
    return node.arr("runs")?.mapNotNull { it.str("text") }?.joinToString("")?.takeIf { it.isNotEmpty() }
}

/** The first value under [key] anywhere below this node, searching depth first. */
internal fun JsonElement?.find(key: String): JsonElement? = when (this) {
    is JsonObject -> this[key] ?: values.firstNotNullOfOrNull { it.find(key) }
    is JsonArray -> firstNotNullOfOrNull { it.find(key) }
    else -> null
}

internal fun JsonElement?.bool(vararg path: String): Boolean? {
    val parent = if (path.size > 1) obj(*path.dropLast(1).toTypedArray()) else this as? JsonObject
    return (parent?.get(path.last()) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()
}
