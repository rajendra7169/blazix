package com.blazify.video.core.browse

import com.blazify.video.core.VideoId
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.net.Recent
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.bool
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.video.Image
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class ChannelPage(
    val id: String,
    val name: String,
    val handle: String?,
    val subscribersText: String?,
    /** Such as "287 videos". */
    val videosText: String?,
    val description: String?,
    val avatar: List<Image>,
    val banner: List<Image>,
    val tabs: List<ChannelTab>,
    /** What the channel opens on, usually its Home tab. */
    val opening: Page,
    /** The tick by the name, for a channel the service has confirmed, or an artist's note. */
    val verified: Boolean = false,
    /** Such as "example.org and 3 more links". */
    val linksText: String? = null,
    /** The video the channel puts first on its Home tab, when it has one. */
    val featured: Item.Video? = null,
    /** The shelves of the Home tab, in order. */
    val sections: List<Shelf> = emptyList(),
    internal val aboutKey: String? = null,
    internal val searchKey: String? = null,
)

/** What a tab is, from the name the service gives it inside, whatever language its title is in. */
enum class ChannelTabKind { Home, Videos, Shorts, Live, Podcasts, Playlists, Posts, Releases, Courses, Store, Other }

/** One tab of a channel, such as Videos or Playlists. [key] is how the service asks for it. */
data class ChannelTab(val title: String, internal val key: String, val kind: ChannelTabKind = tabKind(key))

/** An order a tab can be shown in, such as Latest or Popular. */
data class ChannelSort(val title: String, val selected: Boolean, internal val key: String)

/** A tab's first page, and the orders it can be shown in. */
data class ChannelTabPage(val page: Page, val sorts: List<ChannelSort>)

/** A link the channel lists about itself. */
data class ChannelLink(val title: String, val url: String)

/** What a channel says about itself, opened from its description. */
data class ChannelAbout(
    val description: String?,
    val links: List<ChannelLink>,
    /** Such as "Joined May 29, 2008". */
    val joinedText: String?,
    /** Such as "134,293,797 views". */
    val viewsText: String?,
    val country: String?,
    val subscribersText: String?,
    val videosText: String?,
    /** Such as "www.youtube.com/@example". */
    val address: String?,
)

/** A post on a channel's Posts tab. */
data class ChannelPost(
    val id: String,
    val authorName: String?,
    val authorAvatar: List<Image>,
    val text: String,
    /** The pictures in the post, each in the sizes offered, largest first. */
    val images: List<List<Image>>,
    /** A video the post shares. */
    val video: Item.Video?,
    /** The choices of a poll, when the post asks one. */
    val poll: List<String>,
    val publishedText: String?,
    val likesText: String?,
    /** Such as "27 comments". */
    val commentsText: String?,
)

/** One page of posts, and the key to the next. */
data class PostPage(val posts: List<ChannelPost>, val next: String?)

/** Reads channels: the header, the tabs, and any tab's items page by page. */
class Channels(private val api: WebApi, now: () -> Long = { 0 }) {

    // A channel opened again soon after shows at once.
    private val recent = Recent<String, ChannelPage>(CHANNELS_KEPT, CHANNEL_KEEP_MS, now)

    suspend fun get(id: String): ChannelPage? {
        val channel = resolve(id) ?: return null
        return recent.get(channel) { api.call("browse") { put("browseId", channel) }?.let { readChannelPage(channel, it) } }
    }

    /** The first page of [tab] on the channel [id]. */
    suspend fun tab(id: String, tab: ChannelTab): Page? = open(id, tab)?.page

    /** The first page of [tab] on the channel [id], with the orders it can be shown in. */
    suspend fun open(id: String, tab: ChannelTab): ChannelTabPage? {
        val channel = resolve(id) ?: return null
        return api.call("browse") {
            put("browseId", channel)
            put("params", tab.key)
        }?.let { answer ->
            val content = selectedTab(answer)
            ChannelTabPage(collectItems(content), readSorts(content))
        }
    }

    /** The channel id a handle or old address such as "@name" stands for, or the id itself; null when it stands for nothing. */
    suspend fun idOf(handle: String): String? = resolve(handle)

    /** [channel] with its name and picture from its page, for one known only by its id. */
    suspend fun describe(channel: SavedChannel): SavedChannel =
        get(channel.id)?.let { page -> channel.copy(name = page.name, picture = page.avatar.firstOrNull()?.url ?: channel.picture) } ?: channel

    // Channels named by their handle or an old address, such as "@name", "c/name" or "user/name", and the ids they are.
    private val handles = mutableMapOf<String, String>()

    /**
     * The channel id for [id]: itself when it is one, else what the service says the handle
     * or old address it is stands for, asked once and remembered. Null when it stands for nothing.
     */
    private suspend fun resolve(id: String): String? {
        if (id.startsWith("UC")) return id
        handles[id]?.let { return it }
        val found = api.call("navigation/resolve_url") { put("url", "https://www.youtube.com/${id.removePrefix("/")}") }
            ?.obj("endpoint", "browseEndpoint")?.str("browseId")
            ?.takeIf { it.startsWith("UC") }
            ?: return null
        handles[id] = found
        return found
    }

    /** The tab shown in the order [sort], from its first page. */
    suspend fun sorted(sort: ChannelSort): Page? = more(sort.key)

    /** The page after the one whose [Page.next] key is [next]. */
    suspend fun more(next: String): Page? =
        api.call("browse") { put("continuation", next) }?.let { answer ->
            collectItems(answer.arr("onResponseReceivedActions"))
        }

    /** What [channel] says about itself: its whole description, links and numbers. */
    suspend fun about(channel: ChannelPage): ChannelAbout? {
        val key = channel.aboutKey ?: return null
        return api.call("browse") { put("continuation", key) }?.let(::readAbout)
    }

    /** The first page of the channel [id]'s posts, from its [tab] of them. */
    suspend fun posts(id: String, tab: ChannelTab): PostPage? {
        val channel = resolve(id) ?: return null
        return api.call("browse") {
            put("browseId", channel)
            put("params", tab.key)
        }?.let { readPosts(selectedTab(it)) }
    }

    /** The posts after the page whose [PostPage.next] key is [next]. */
    suspend fun morePosts(next: String): PostPage? =
        api.call("browse") { put("continuation", next) }?.let { readPosts(it.arr("onResponseReceivedActions")) }

    /** The videos on [channel] that match [query]. */
    suspend fun search(channel: ChannelPage, query: String): Page? =
        api.call("browse") {
            put("browseId", channel.id)
            put("params", channel.searchKey ?: CHANNEL_SEARCH)
            put("query", query)
        }?.let { collectItems(selectedTab(it)) }
}

internal fun readChannelPage(id: String, answer: JsonElement): ChannelPage? {
    val header = answer.obj("header", "pageHeaderRenderer", "content", "pageHeaderViewModel")
    val metadata = answer.obj("metadata", "channelMetadataRenderer")
    val title = header.obj("title", "dynamicTextViewModel", "text")
    val name = title.text() ?: metadata.str("title") ?: return null
    val rows = header.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty()
        .flatMap { row -> row.arr("metadataParts").orEmpty().mapNotNull { it.obj("text").text() } }
    val allTabs = answer.arr("contents", "twoColumnBrowseResultsRenderer", "tabs").orEmpty()
    val tabs = allTabs.mapNotNull { tab ->
        val renderer = tab.obj("tabRenderer") ?: return@mapNotNull null
        val tabTitle = renderer.str("title") ?: return@mapNotNull null
        val key = renderer.str("endpoint", "browseEndpoint", "params") ?: return@mapNotNull null
        ChannelTab(tabTitle, key)
    }
    // The tick is a picture after the name: a checked circle, or a note for an artist.
    val badges = title.arr("attachmentRuns").orEmpty()
        .mapNotNull { it.obj("element", "type", "imageType", "image").arr("sources")?.firstOrNull()?.str("clientResource", "imageName") }
    val attribution = header.obj("attribution", "attributionViewModel")
    val links = listOfNotNull(attribution.obj("text").text()?.trim(), attribution.obj("suffix").text()?.trim())
        .filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
    val home = selectedTab(answer)
    return ChannelPage(
        id = id,
        name = name,
        handle = rows.firstOrNull { it.startsWith("@") },
        subscribersText = rows.firstOrNull { it.endsWith("subscribers") || it.endsWith("subscriber") },
        videosText = rows.firstOrNull { it.endsWith("videos") || it.endsWith("video") },
        description = header.obj("description", "descriptionPreviewViewModel", "description").text()
            ?: metadata.str("description"),
        avatar = readImages(header.obj("image").find("sources") as? JsonArray),
        banner = readImages(header.arr("banner", "imageBannerViewModel", "image", "sources")),
        tabs = tabs,
        opening = collectItems(home),
        verified = badges.any { "CHECK_CIRCLE" in it || "AUDIO_BADGE" in it },
        linksText = links,
        featured = home.find("channelVideoPlayerRenderer")?.let { readFeatured(it, name, id) },
        sections = readShelves(home),
        aboutKey = (header.obj("description").find("continuationCommand") ?: attribution.find("continuationCommand")).str("token"),
        searchKey = allTabs.firstNotNullOfOrNull { it.str("expandableTabRenderer", "endpoint", "browseEndpoint", "params") },
    )
}

/** The video a channel puts first on its Home tab. */
private fun readFeatured(node: JsonElement, channelName: String, channelId: String): Item.Video? {
    val id = node.str("videoId")?.let(VideoId::of) ?: return null
    return Item.Video(
        id = id,
        title = node.obj("title").text().orEmpty(),
        channelName = channelName,
        channelId = channelId,
        lengthSeconds = null,
        viewsText = node.obj("viewCountText").text(),
        publishedText = node.obj("publishedTimeText").text(),
        thumbnails = listOf(Image("https://i.ytimg.com/vi/${id.value}/hqdefault.jpg", 480, 360)),
        isLive = false,
        isShort = false,
        badges = emptyList(),
    )
}

/** The orders a tab offers, as chips over its grid, in either of the shapes the service draws them. */
internal fun readSorts(content: JsonElement?): List<ChannelSort> {
    val header = content.obj("richGridRenderer", "header")
    val chips = header.arr("chipBarViewModel", "chips").orEmpty().mapNotNull { chip ->
        val node = chip.obj("chipViewModel") ?: return@mapNotNull null
        val title = node.str("text") ?: return@mapNotNull null
        val key = node.str("tapCommand", "innertubeCommand", "continuationCommand", "token") ?: return@mapNotNull null
        ChannelSort(title, node.bool("selected") == true, key)
    }
    if (chips.isNotEmpty()) return chips
    return header.arr("feedFilterChipBarRenderer", "contents").orEmpty().mapNotNull { chip ->
        val node = chip.obj("chipCloudChipRenderer") ?: return@mapNotNull null
        val title = node.obj("text").text() ?: return@mapNotNull null
        val key = node.str("navigationEndpoint", "continuationCommand", "token") ?: return@mapNotNull null
        ChannelSort(title, node.bool("isSelected") == true, key)
    }
}

/** A channel's about panel, from the answer to its key. */
internal fun readAbout(answer: JsonElement): ChannelAbout? {
    val about = answer.find("aboutChannelViewModel") ?: return null
    fun words(key: String): String? = about.str(key) ?: about.obj(key).text()
    return ChannelAbout(
        description = words("description"),
        links = about.arr("links").orEmpty().mapNotNull { link ->
            val node = link.obj("channelExternalLinkViewModel") ?: return@mapNotNull null
            val shown = node.obj("link").text()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            ChannelLink(node.obj("title").text() ?: shown, if (shown.startsWith("http")) shown else "https://$shown")
        },
        joinedText = words("joinedDateText"),
        viewsText = words("viewCountText"),
        country = words("country"),
        subscribersText = words("subscriberCountText"),
        videosText = words("videoCountText"),
        address = words("displayCanonicalChannelUrl"),
    )
}

/** The posts under [node], in order, and the key to more. */
internal fun readPosts(node: JsonElement?): PostPage {
    val posts = mutableListOf<ChannelPost>()
    var next: String? = null

    fun walk(element: JsonElement?) {
        when (element) {
            is JsonObject -> {
                val post = element.obj("backstagePostRenderer") ?: element.obj("postRenderer")
                if (post != null) {
                    readPost(post)?.let(posts::add)
                    return
                }
                if (next == null) next = readNextKey(element)
                element.values.forEach(::walk)
            }
            is JsonArray -> element.forEach(::walk)
            else -> Unit
        }
    }

    walk(node)
    return PostPage(posts.distinctBy { it.id }, next)
}

private fun readPost(node: JsonObject): ChannelPost? {
    val id = node.str("postId") ?: return null
    val attachment = node.obj("backstageAttachment")
    val single = attachment.arr("backstageImageRenderer", "image", "thumbnails")?.let { listOf(readImages(it)) }
    val several = attachment.arr("postMultiImageRenderer", "images")?.map { readImages(it.arr("backstageImageRenderer", "image", "thumbnails")) }
    val replies = node.obj("actionButtons", "commentActionButtonsRenderer", "replyButton", "buttonRenderer")
    return ChannelPost(
        id = id,
        authorName = node.obj("authorText").text(),
        authorAvatar = readImages(node.arr("authorThumbnail", "thumbnails")),
        text = node.obj("contentText").text().orEmpty(),
        images = (several ?: single).orEmpty().filter { it.isNotEmpty() },
        video = attachment.obj("videoRenderer")?.let { readItems(JsonObject(mapOf("videoRenderer" to it))).firstOrNull() as? Item.Video },
        poll = attachment.arr("pollRenderer", "choices").orEmpty().mapNotNull { it.obj("text").text() },
        publishedText = node.obj("publishedTimeText").text(),
        likesText = node.obj("voteCount").text(),
        commentsText = replies.obj("text").text()?.let { count -> if (count.any(Char::isLetter)) count else "$count comments" }
            ?: replies.str("accessibility", "accessibilityData", "label"),
    )
}

/**
 * What a tab is, from its key: a small message whose second field is the name the service
 * gives the tab inside, such as "videos" or "streams", the same in every language.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun tabKind(key: String): ChannelTabKind {
    val bytes = runCatching {
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(key.replace("%3D", "=").replace('+', '-').replace('/', '_'))
    }.getOrNull() ?: return ChannelTabKind.Other
    if (bytes.size < 2 || bytes[0] != 0x12.toByte()) return ChannelTabKind.Other
    val length = bytes[1].toInt() and 0xFF
    if (bytes.size < 2 + length) return ChannelTabKind.Other
    return when (bytes.decodeToString(2, 2 + length)) {
        "featured" -> ChannelTabKind.Home
        "videos" -> ChannelTabKind.Videos
        "shorts" -> ChannelTabKind.Shorts
        "streams" -> ChannelTabKind.Live
        "podcasts" -> ChannelTabKind.Podcasts
        "playlists" -> ChannelTabKind.Playlists
        "posts", "community" -> ChannelTabKind.Posts
        "releases" -> ChannelTabKind.Releases
        "courses" -> ChannelTabKind.Courses
        "store" -> ChannelTabKind.Store
        else -> ChannelTabKind.Other
    }
}

/** The content of whichever tab the answer opened on, a searched channel's too. */
internal fun selectedTab(answer: JsonElement): JsonElement? =
    answer.arr("contents", "twoColumnBrowseResultsRenderer", "tabs").orEmpty()
        .mapNotNull { it.obj("tabRenderer") ?: it.obj("expandableTabRenderer") }
        .firstOrNull { it.bool("selected") == true }
        ?.get("content")

/** What the service's own page sends to search a channel, when the channel's page didn't say. */
private const val CHANNEL_SEARCH = "EgZzZWFyY2jyBgQKAloA"

/** How many channels are kept for opening again, and for how long. */
private const val CHANNELS_KEPT = 20
private const val CHANNEL_KEEP_MS = 10 * 60_000L
