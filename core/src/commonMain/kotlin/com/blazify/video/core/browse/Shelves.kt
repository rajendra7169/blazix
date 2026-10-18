package com.blazify.video.core.browse

import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A titled row of items, the way topic pages and Home group them. */
data class Shelf(
    val title: String,
    val items: List<Item>,
    /** The playlist the shelf shows, when it is one, which can be played or opened whole. */
    val playlistId: String? = null,
)

/** The shapes the service draws a shelf with: the older list shelf, the grid shelf, and the short-video shelf. */
private val SHELF_KEYS = setOf("shelfRenderer", "richShelfRenderer", "reelShelfRenderer")

/**
 * Every shelf under [node], in order, with the items inside it. Topic pages
 * nest their shelves in grids, sections or plain lists depending on the page,
 * so this walks the whole tree and stops at every shelf it finds. Shelves with
 * nothing Blazix can show, such as ones made only of ads, are left out.
 */
internal fun readShelves(node: JsonElement?): List<Shelf> {
    val shelves = mutableListOf<Shelf>()

    fun walk(element: JsonElement?) {
        when (element) {
            is JsonObject -> {
                val key = element.keys.firstOrNull { it in SHELF_KEYS }
                if (key != null) {
                    val shelf = element.getValue(key)
                    val items = collectItems(shelf).items
                    // A shelf of a playlist opens that playlist's page; its id there has "VL" in front.
                    val playlist = shelf.str("endpoint", "browseEndpoint", "browseId")?.takeIf { it.startsWith("VL") }?.removePrefix("VL")
                    if (items.isNotEmpty()) shelves += Shelf(shelf.obj("title").text().orEmpty(), items, playlist)
                    return
                }
                element.values.forEach(::walk)
            }
            is JsonArray -> element.forEach(::walk)
            else -> Unit
        }
    }

    walk(node)
    return shelves
}
