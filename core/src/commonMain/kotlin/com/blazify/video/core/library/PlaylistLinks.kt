package com.blazify.video.core.library

import com.blazify.video.core.VideoId

/**
 * What a playlist made from links holds: the name found for it, if any, and its videos, in order. From a
 * playlist's link when [fromPlaylist], whose videos are empty when that playlist couldn't be opened.
 */
data class FromLinks(val name: String?, val videos: List<SavedVideo>, val fromPlaylist: Boolean)

/**
 * A playlist as plain words: its name on the first line, then a link to each of its videos, one a line,
 * to share or keep as a text file. And the other way: the videos in words like those, or in any links
 * pasted, to make a playlist of.
 */
object PlaylistLinks {

    /** [playlist] as its name on the first line, then a link to each of its videos, in order, one a line. */
    fun asText(playlist: MyPlaylist): String =
        (listOf(playlist.name) + playlist.videos.map { "https://www.youtube.com/watch?v=${it.id}" }).joinToString("\n")

    /** A file name for [playlist] as a text file: its name, without the marks file names can't hold. */
    fun fileName(playlist: MyPlaylist): String =
        playlist.name.replace(UNFIT, " ").replace(Regex("""\s+"""), " ").trim().take(80).ifEmpty { "Playlist" } + ".txt"

    /**
     * The videos [text] names, in the order it names them and each once: watch pages, short links, short
     * videos, embeds, live pages and the music side's links, with or without the scheme, and ids standing
     * on lines of their own. Words that only look like an id, such as a plain eleven-letter word, are not.
     */
    fun videosIn(text: String): List<String> {
        val found = LinkedHashSet<String>()
        text.lineSequence().forEach { line ->
            val alone = line.trim()
            if (ID.matches(alone) && !WORD.matches(alone)) {
                found += alone
                return@forEach
            }
            LINK.findAll(line).forEach { link -> VideoId.fromLink(link.value)?.let { found += it.value } }
        }
        return found.toList()
    }

    /** The playlist [text] links to, when the one link in it names a playlist, as a playlist's own page or a video in one does. */
    fun playlistIn(text: String): String? {
        val links = LINK.findAll(text).map { it.value }.toList()
        if (links.size != 1 || videosIn(text).size > 1) return null
        return LIST.find(links.single())?.groupValues?.get(1)
    }

    /** A name for a playlist made from [text]: its first line, when that is words rather than a link, as [asText] writes it. */
    fun nameIn(text: String): String? {
        val first = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        if (LINK.containsMatchIn(first) || (ID.matches(first) && !WORD.matches(first)) || first.length > NAME_MOST) return null
        return first
    }

    /** A link to one of the service's pages, from its address to the first space or mark that ends a link in words. */
    private val LINK = Regex("""(?<![\w.-])(?:https?://)?(?:[\w-]+\.)*(?:youtube\.com|youtu\.be|youtube-nocookie\.com)/[^\s<>"'()\[\]{}]+""", RegexOption.IGNORE_CASE)
    private val LIST = Regex("""[?&]list=([\w-]+)""")
    private val ID = Regex("[A-Za-z0-9_-]{11}")

    /** An eleven-letter word, as written in a sentence or in capitals, which an id standing alone is almost never. */
    private val WORD = Regex("[A-Za-z][a-z]{10}|[A-Z]{11}")

    private val UNFIT = Regex("""[\\/:*?"<>|\u0000-\u001f]""")
    private const val NAME_MOST = 150
}
