package com.blazify.video.core

import com.blazify.video.core.account.AccountInfo
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.account.Accounts
import com.blazify.video.core.browse.CaptionService
import com.blazify.video.core.browse.Channels
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.Search
import com.blazify.video.core.browse.ShortsFeed
import com.blazify.video.core.browse.Suggestions
import com.blazify.video.core.browse.Topics
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.browse.VideoPages
import com.blazify.video.core.home.HomeFeed
import com.blazify.video.core.net.Http
import com.blazify.video.core.script.Challenges
import com.blazify.video.core.script.ScriptRunner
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
class Engine internal constructor(private val http: Http, private val account: AccountStore?) {

    /** An engine that never signs in. */
    constructor() : this(Http(), null)

    /** An engine that asks as the person signed in to [account], when they are. Playback stays anonymous. */
    constructor(account: AccountStore) : this(Http(), account)

    private val visitor = Visitor(http)
    private val runner = ScriptRunner()
    private val players = PlayerService(http)
    private val scripts = PlayerScripts(http)
    private val resolver = StreamResolver(players, scripts, StreamCheck(http), visitor, Challenges(runner))
    private val web = WebApi(http, visitor, cookies = { account?.current?.cookies })

    val search = Search(web)
    val videos = VideoPages(web)
    val channels = Channels(web)
    val playlists = Playlists(web)
    val captions = CaptionService(http, players, scripts, visitor)
    val topics = Topics(web)
    val shorts = ShortsFeed(web, search)
    val suggestions = Suggestions(http)
    val home = HomeFeed(videos, playlists, topics, web) { account?.current != null }
    val accounts = Accounts(web)

    /** Asks who is signed in and keeps their name and picture with the account. Null when no one is, or the service didn't say. */
    suspend fun describeAccount(): AccountInfo? {
        val store = account ?: return null
        if (store.current == null) return null
        val info = accounts.info() ?: return null
        store.describe(info.name, info.handle, info.picture)
        return info
    }

    /** The page under the player for the video [id], for apps that hold ids as text. */
    suspend fun videoPage(id: String): VideoPage? = VideoId.of(id)?.let { videos.get(it) }

    /** What to play for a pasted [link] or id, or null when it isn't a video. */
    suspend fun resolve(link: String, wish: PlaybackWish, audioOnly: Boolean = false): Resolution? =
        VideoId.fromLink(link)?.let { resolver.resolve(it, wish, audioOnly) }

    fun close() {
        runner.close()
        http.close()
    }
}
