package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.str
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/** What a search looks for. The service does the sorting, so every page is full of the kind asked for. */
enum class SearchFilter(internal val params: String?) {
    All(null),
    Videos("EgIQAQ=="),
    Shorts("EgIQCQ=="),
    Channels("EgIQAg=="),
    Playlists("EgIQAw=="),
}

/** Searches the service: videos, channels, playlists and short videos, one page at a time. */
class Search(private val api: WebApi) {

    /** The first page for [query], or null when the service gave no answer. */
    suspend fun first(query: String): Page? = first(query, SearchFilter.All)

    /** The first page of [filter]'s kind of results for [query]. Later pages keep the same kind. */
    suspend fun first(query: String, filter: SearchFilter): Page? =
        api.call("search") {
            put("query", query)
            filter.params?.let { put("params", it) }
        }?.let(::readSearchPage)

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
    val next = sections.firstNotNullOfOrNull(::readNextKey)
    return Page(items.distinctBy(::itemKey), next)
}
