package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.str
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/** Searches the service: videos, channels, playlists and short videos, one page at a time. */
class Search(private val api: WebApi) {

    /** The first page for [query], or null when the service gave no answer. */
    suspend fun first(query: String): Page? =
        api.call("search") { put("query", query) }?.let(::readSearchPage)

    /** The page after the one whose [Page.next] key is [next]. */
    suspend fun more(next: String): Page? =
        api.call("search") { put("continuation", next) }?.let(::readSearchPage)
}

/**
 * A search answer as a page. The first page and every later page hold the same
 * kind of sections, only in different places.
 */
internal fun readSearchPage(answer: JsonElement): Page {
    val sections = answer.arr("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents")
        ?: answer.arr("onResponseReceivedCommands")?.firstNotNullOfOrNull {
            it.arr("appendContinuationItemsAction", "continuationItems")
        }
        ?: return Page(emptyList(), null)

    val items = sections.flatMap { section ->
        section.arr("itemSectionRenderer", "contents").orEmpty().flatMap(::readItems)
    }
    val next = sections.firstNotNullOfOrNull {
        it.str("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token")
    }
    return Page(items.distinctBy(::key), next)
}

/** Results can repeat across shelves; one entry per thing is enough. */
private fun key(item: Item) = when (item) {
    is Item.Video -> "v:${item.id.value}"
    is Item.Channel -> "c:${item.id}"
    is Item.Playlist -> "p:${item.id}"
}
