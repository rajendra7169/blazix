package com.blazify.video.core

import com.blazify.video.core.browse.Search
import com.blazify.video.core.browse.VideoPages
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.PlayerScripts
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.StreamCheck
import com.blazify.video.core.service.StreamResolver
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.video.PlaybackWish

/**
 * The one object an app needs. It sets the engine up once, shares its
 * connections and caches, and is the same on Android, iPhone and desktop.
 */
class Engine internal constructor(private val http: Http) {

    constructor() : this(Http())

    private val visitor = Visitor(http)
    private val resolver = StreamResolver(PlayerService(http), PlayerScripts(http), StreamCheck(http), visitor)
    private val web = WebApi(http, visitor)

    val search = Search(web)
    val videos = VideoPages(web)

    /** What to play for a pasted [link] or id, or null when it isn't a video. */
    suspend fun resolve(link: String, wish: PlaybackWish, audioOnly: Boolean = false): Resolution? =
        VideoId.fromLink(link)?.let { resolver.resolve(it, wish, audioOnly) }

    fun close() = http.close()
}
