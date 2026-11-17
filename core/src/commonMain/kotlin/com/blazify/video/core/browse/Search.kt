package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** What a search looks for. The service does the sorting, so every page is full of the kind asked for. */
enum class SearchFilter(internal val type: Int?) {
    All(null),
    Videos(1),
    Shorts(9),
    Channels(2),
    Playlists(3),
}

/** The order results come in. */
enum class SearchSort(internal val code: Int) { Relevance(0), UploadDate(2), Views(3), Rating(1) }

/** How recently the results were uploaded. */
enum class UploadedWithin(internal val code: Int) { AnyTime(0), LastHour(1), Today(2), ThisWeek(3), ThisMonth(4), ThisYear(5) }

/** How long the videos are. */
enum class VideoLength(internal val code: Int) { AnyLength(0), UnderFour(1), FourToTwenty(3), OverTwenty(2) }

/** Something every result must have. */
enum class SearchFeature(internal val field: Int) { Live(8), FourK(14), HD(4), Subtitles(5), CreativeCommons(6), Video360(15), HDR(25), VR180(26) }

/**
 * Everything a search can be narrowed by besides its words: the kind of result,
 * the order, how recent, how long, and what the videos must have. The service
 * applies them itself, so every page holds only what was asked for.
 */
data class SearchOptions(
    val kind: SearchFilter = SearchFilter.All,
    val sort: SearchSort = SearchSort.Relevance,
    val uploaded: UploadedWithin = UploadedWithin.AnyTime,
    val length: VideoLength = VideoLength.AnyLength,
    val features: Set<SearchFeature> = emptySet(),
) {
    /** How many choices beyond the kind are set, for showing that a search is narrowed. */
    val narrowedBy: Int
        get() = (if (sort != SearchSort.Relevance) 1 else 0) + (if (uploaded != UploadedWithin.AnyTime) 1 else 0) +
            (if (length != VideoLength.AnyLength) 1 else 0) + features.size

    /** The options in the service's own form: a small protocol-buffer message, in base 64. Null when nothing is narrowed. */
    @OptIn(ExperimentalEncodingApi::class)
    internal fun params(): String? {
        val filters = ProtoWriter().apply {
            if (uploaded.code > 0) number(1, uploaded.code)
            kind.type?.let { number(2, it) }
            if (length.code > 0) number(3, length.code)
            features.sortedBy { it.field }.forEach { number(it.field, 1) }
        }.bytes()
        val message = ProtoWriter().apply {
            if (sort.code > 0) number(1, sort.code)
            if (filters.isNotEmpty()) message(2, filters)
        }.bytes()
        return if (message.isEmpty()) null else Base64.Default.encode(message)
    }
}

/** These options showing [kind] instead, for apps that can't call copy with names. */
fun SearchOptions.withKind(kind: SearchFilter): SearchOptions = copy(kind = kind)

fun SearchOptions.withSort(sort: SearchSort): SearchOptions = copy(sort = sort)

fun SearchOptions.withUploaded(uploaded: UploadedWithin): SearchOptions = copy(uploaded = uploaded)

fun SearchOptions.withLength(length: VideoLength): SearchOptions = copy(length = length)

/** These options with [feature] asked for, or no longer asked for when it was. */
fun SearchOptions.toggling(feature: SearchFeature): SearchOptions =
    copy(features = if (feature in features) features - feature else features + feature)

/** Writes the few protocol-buffer fields search options need: whole numbers and one nested message. */
private class ProtoWriter {
    private val out = mutableListOf<Byte>()

    fun number(field: Int, value: Int) {
        varint(field shl 3)
        varint(value)
    }

    fun message(field: Int, bytes: ByteArray) {
        varint((field shl 3) or 2)
        varint(bytes.size)
        bytes.forEach { out += it }
    }

    private fun varint(value: Int) {
        var rest = value
        while (rest >= 0x80) {
            out += ((rest and 0x7F) or 0x80).toByte()
            rest = rest ushr 7
        }
        out += rest.toByte()
    }

    fun bytes(): ByteArray = out.toByteArray()
}

/** Searches the service: videos, channels, playlists and short videos, one page at a time. */
class Search(private val api: WebApi) {

    /** The first page for [query], or null when the service gave no answer. */
    suspend fun first(query: String): Page? = first(query, SearchFilter.All)

    /** The first page of [filter]'s kind of results for [query]. Later pages keep the same kind. */
    suspend fun first(query: String, filter: SearchFilter): Page? = first(query, SearchOptions(kind = filter))

    /** The first page of results for [query], narrowed by [options]. Later pages keep the same options. */
    suspend fun first(query: String, options: SearchOptions): Page? =
        api.call("search") {
            put("query", query)
            options.params()?.let { put("params", it) }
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
    // A chip's answer comes as a new body and a new header in place of the old ones.
    val reloads = answer.arr("onResponseReceivedCommands").orEmpty().mapNotNull { it.arr("reloadContinuationItemsCommand", "continuationItems")?.firstOrNull() }
    val sections = answer.arr("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents")
        ?: reloads.firstNotNullOfOrNull { it.arr("twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents") }
        ?: answer.arr("onResponseReceivedCommands")?.firstNotNullOfOrNull {
            it.arr("appendContinuationItemsAction", "continuationItems")
        }
        ?: return Page(emptyList(), null)
    val chips = (answer.arr("header", "searchHeaderRenderer", "chipBar", "chipCloudRenderer", "chips")
        ?: reloads.firstNotNullOfOrNull { it.arr("searchHeaderRenderer", "chipBar", "chipCloudRenderer", "chips") })
        .orEmpty()
        .mapNotNull { chip ->
            val title = chip.obj("chipCloudChipRenderer")?.obj("text")?.text() ?: return@mapNotNull null
            SearchChip(title, chip.str("chipCloudChipRenderer", "navigationEndpoint", "continuationCommand", "token"), chip.bool("chipCloudChipRenderer", "isSelected") == true)
        }

    val items = sections.flatMap { section ->
        section.arr("itemSectionRenderer", "contents").orEmpty().flatMap(::readItems)
    }
    val next = sections.firstNotNullOfOrNull(::readNextKey)
    return Page(items.distinctBy(::itemKey), next, chips)
}

/** One of the chips the service offers over a search's results: what it says, the key to its results, and whether it is the one showing. */
data class SearchChip(val title: String, val token: String?, val selected: Boolean)

/**
 * A plain search's results as the service's site lays them out: its short videos together in one shelf near the top,
 * under a channel the search put first, whatever places the answer gave them. [more] are short videos asked for apart,
 * for a search whose own results had few.
 */
fun withOneShortsShelf(items: List<Item>, more: List<Item.Video>): List<Item> {
    val shorts = (items.filterIsInstance<Item.Video>() + more).filter { it.isShort }.distinctBy { it.key }
    val others = items.filterNot { it is Item.Video && it.isShort }
    val channels = others.takeWhile { it is Item.Channel }
    return channels + shorts + others.drop(channels.size)
}

/** Whether results with this few short videos need more asked for, to fill their shelf. */
fun needsMoreShorts(items: List<Item>): Boolean =
    items.isNotEmpty() && items.count { it is Item.Video && it.isShort } < SHORTS_SHELF_MIN

private const val SHORTS_SHELF_MIN = 5

/**
 * The person's recent searches laid out as two rows that run sideways, at most [most] of them, newest first: each
 * search goes into whichever row is shorter so far, measured by its letters and the room a chip takes around them,
 * so the two rows end about level however long the searches are. One row when there is only one search.
 */
fun recentRows(searches: List<String>, most: Int): List<List<String>> {
    val top = mutableListOf<String>()
    val bottom = mutableListOf<String>()
    var topLength = 0
    var bottomLength = 0
    for (words in searches.take(most)) {
        val length = words.length + CHIP_ROOM
        if (topLength <= bottomLength) {
            top += words
            topLength += length
        } else {
            bottom += words
            bottomLength += length
        }
    }
    return listOf(top, bottom).filter { it.isNotEmpty() }
}

/** The room a recent search's chip takes besides its words, counted in letters: its padding and its cross. */
private const val CHIP_ROOM = 6
