package com.blazify.video.core

import kotlin.jvm.JvmInline

/** The 11-character id every video has, the one thing needed to fetch it. */
@JvmInline
value class VideoId private constructor(val value: String) {

    override fun toString() = value

    companion object {
        private val pattern = Regex("[A-Za-z0-9_-]{11}")

        /** Paths that put the id in the segment after them, as in `/shorts/<id>`. */
        private val idPaths = setOf("shorts", "embed", "live", "v", "e")

        /** Subdomains that serve the same videos as the main site. */
        private val mirrors = listOf("www.", "m.", "music.")

        /** [value] as an id, or null when it can't be one. */
        fun of(value: String): VideoId? = value.takeIf { pattern.matches(it) }?.let(::VideoId)

        /**
         * The video a pasted [text] points at: a bare id, or any of the link
         * shapes people share (watch pages, short links, short videos, embeds,
         * live pages), with or without the scheme. Null when it isn't a video.
         */
        fun fromLink(text: String): VideoId? {
            val trimmed = text.trim()
            of(trimmed)?.let { return it }

            val afterScheme = trimmed.substringAfter("://", trimmed)
            val hostEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
                .takeIf { it >= 0 } ?: afterScheme.length
            val host = mirrors.fold(afterScheme.substring(0, hostEnd).lowercase()) { h, prefix ->
                h.removePrefix(prefix)
            }.substringBefore(':')
            val rest = afterScheme.substring(hostEnd).substringBefore('#')
            val segments = rest.substringBefore('?').split('/').filter { it.isNotEmpty() }
            val query = rest.substringAfter('?', "")

            return when (host) {
                "youtu.be" -> segments.firstOrNull()?.let(::of)
                "youtube.com", "youtube-nocookie.com" -> when {
                    segments.firstOrNull() == "watch" -> queryValue(query, "v")?.let(::of)
                    segments.size >= 2 && segments[0] in idPaths -> of(segments[1])
                    else -> null
                }
                else -> null
            }
        }

        private fun queryValue(query: String, key: String): String? =
            query.split('&').firstNotNullOfOrNull { pair ->
                pair.split('=', limit = 2).takeIf { it.size == 2 && it[0] == key }?.get(1)
            }
    }
}
