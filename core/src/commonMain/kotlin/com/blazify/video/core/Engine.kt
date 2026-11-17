package com.blazify.video.core

import com.blazify.video.core.account.AccountActions
import com.blazify.video.core.account.AccountNotifications
import com.blazify.video.core.settings.appSettings
import com.blazify.video.core.account.AccountPlaylists
import com.blazify.video.core.account.WatchReports
import com.blazify.video.core.account.AccountInfo
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.account.Accounts
import com.blazify.video.core.browse.CaptionService
import com.blazify.video.core.cast.CastAudio
import com.blazify.video.core.cast.CastSockets
import com.blazify.video.core.cast.Casting
import com.blazify.video.core.browse.Channels
import com.blazify.video.core.browse.Comments
import com.blazify.video.core.browse.Community
import com.blazify.video.core.browse.DeArrow
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.LiveChat
import com.blazify.video.core.browse.UpcomingVideos
import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.browse.Search
import com.blazify.video.core.browse.ShortsFeed
import com.blazify.video.core.browse.Suggestions
import com.blazify.video.core.browse.Topics
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.browse.VideoPages
import com.blazify.video.core.download.Downloads
import com.blazify.video.core.download.OfflinePicks
import com.blazify.video.core.home.HomeFeed
import com.blazify.video.core.home.SubscriptionFeed
import com.blazify.video.core.library.Inbox
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.library.FromLinks
import com.blazify.video.core.library.PlaylistLinks
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.browse.VideoNames
import com.blazify.video.core.browse.OriginalTitles
import com.blazify.video.core.music.Music
import com.blazify.video.core.music.MusicApi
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
import com.blazify.video.core.video.AudioCodec
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.StreamLink
import com.russhwolf.settings.Settings
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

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
    private val web = WebApi(http, visitor, country = feedCountry, cookies = { account?.current?.cookies })

    /** Videos' titles as their makers wrote them, where the service shows them translated. */
    val originalTitles = OriginalTitles(appSettings())

    val search = Search(web)
    val videos = VideoPages(web, ::nowMillis, heard = originalTitles::heardFromPage)
    val channels = Channels(web, ::nowMillis)
    val playlists = Playlists(web, ::nowMillis)
    val captions = CaptionService(http, players, scripts, visitor)
    val topics = Topics(web, ::nowMillis)
    val shorts = ShortsFeed(web, search, ::nowMillis)
    val suggestions = Suggestions(http, country = feedCountry)
    val home = HomeFeed(videos, playlists, topics, web, signedIn = { account?.current != null })

    /** The newest videos of the channels followed on this device, with no account. */
    val subscriptionFeed = SubscriptionFeed(http, playlists, ::nowMillis)
    val accounts = Accounts(web)
    val comments = Comments(web)

    /** The chat of a broadcast, live or replayed, read as anyone watching sees it. */
    val chat = LiveChat(web)

    /** When premieres and live broadcasts still to come start. */
    val upcoming = UpcomingVideos(web)
    val community = Community(http)

    /** What viewers gave videos in place of clickbait titles and pictures. */
    val dearrow = DeArrow(http, ::nowMillis)

    /** The music side: home shelves, charts, moods, albums, artists, music search, radio and lyrics. */
    /** Names songs heard through the microphone, from a fingerprint of them. */
    val songs = com.blazify.video.core.music.SongFinder(http)
    val music = Music(MusicApi(http, visitor, country = feedCountry, cookies = { account?.current?.cookies }), http)

    /** The signed-in person's actions, sent to their account. Use only while someone is signed in. */
    val actions = AccountActions(web, playlists)

    /** The signed-in person's own playlists on the service, read and changed. Use only while someone is signed in. */
    val accountPlaylists = AccountPlaylists(web, playlists)

    // Another account in use, or none: which playlists were the person's own belongs to the one before.
    private val accountChanges = account?.let { store ->
        var before = store.current?.id
        store.watch { now ->
            if (now?.id != before) accountPlaylists.forget()
            before = now?.id
        }
    }

    /** What the signed-in person watches, told to their account so every device of theirs shows it. */
    val watching = WatchReports(web, http, cookies = { account?.current?.cookies }, now = ::nowMillis)

    /** The signed-in account's own notifications on the service, for the bell's page. Use only while someone is signed in. */
    val notifications = AccountNotifications(web)

    /**
     * Does the one-time set-up the first video would otherwise wait for, such
     * as getting a visitor id, so the first video starts sooner. Call it once
     * when the app starts; it is quiet about failures.
     */
    suspend fun warmUp() {
        visitor.id()
    }

    /**
     * The downloads, kept in [folder], a directory inside the app. [wish]
     * says what this device plays, the same as for playing. Make one per app.
     */
    fun downloads(folder: String, wish: () -> PlaybackWish): Downloads =
        Downloads(appSettings(), folder, http, { id, asked, audioOnly -> resolve(id, asked, audioOnly) }, wish, ::nowMillis, captions)

    /**
     * Videos picked for the person, best first, for Offline picks to download: the newest uploads
     * of the channels they follow, their own feed when signed in, and what Home builds from what
     * they watch, taken in turn. A place that doesn't answer is passed over.
     */
    suspend fun offlineCandidates(library: LibraryState): List<Item.Video> = coroutineScope {
        val followed = async {
            runCatching { subscriptionFeed.latest(library.subscriptions.shuffled().take(FOLLOWED_FOR_PICKS), shorts = false) }.getOrDefault(emptyList())
        }
        val own = async { runCatching { home.recommended()?.items.orEmpty().filterIsInstance<Item.Video>() }.getOrDefault(emptyList()) }
        val built = async { runCatching { home.build(library).flatMap { it.items }.filterIsInstance<Item.Video>() }.getOrDefault(emptyList()) }
        OfflinePicks.inTurn(followed.await(), own.await(), built.await())
    }

    /**
     * Shorts picked for the person, best first, for Offline picks to download: the newest Shorts of the channels
     * they follow, the Shorts in their own feed when signed in, and the endless Shorts feed started from the first
     * of those, taken in turn. Those from the endless feed are known by id alone; the downloader fills in the rest.
     */
    suspend fun offlineShortCandidates(library: LibraryState): List<Item.Video> = coroutineScope {
        val followed = async {
            runCatching { subscriptionFeed.latest(library.subscriptions.shuffled().take(FOLLOWED_FOR_PICKS), shorts = true).filter { it.isShort } }.getOrDefault(emptyList())
        }
        val own = async { runCatching { home.recommended()?.items.orEmpty().filterIsInstance<Item.Video>().filter { it.isShort } }.getOrDefault(emptyList()) }
        val known = OfflinePicks.inTurn(followed.await(), own.await())
        val seed = known.firstOrNull()?.id?.value
            ?: library.history.firstOrNull { it.isShort }?.id
        val feed = seed?.let { start -> runCatching { shorts.after(start)?.ids.orEmpty() }.getOrDefault(emptyList()) }.orEmpty()
            .mapNotNull { id -> VideoId.of(id) }
            .map { id ->
                Item.Video(
                    id = id, title = "", channelName = null, channelId = null, lengthSeconds = null, viewsText = null, publishedText = null,
                    thumbnails = emptyList(), isLive = false, isShort = true, badges = emptyList(),
                )
            }
        OfflinePicks.inTurn(known, feed)
    }

    /** Whether someone is signed in right now. */
    val signedIn: Boolean get() = account?.current != null

    /** Joins only the account's history into [library]: light enough to do whenever the app comes back or the library opens. */
    suspend fun syncHistory(library: LibraryStore): Boolean {
        if (!signedIn) return false
        val theirs = actions.history() ?: return false
        library.mergeAccount(theirs)
        return true
    }

    /** Brings the signed-in person's subscriptions, likes, Watch later, history and playlists to [library]. False when no one is signed in or the service didn't answer. */
    suspend fun syncAccount(library: LibraryStore): Boolean {
        if (!signedIn) return false
        val theirs = actions.library() ?: return false
        library.mergeAccount(theirs)
        return true
    }

    /**
     * Asks the service how many of the account's notifications are unseen and keeps the count in [inbox], for the
     * bell: one light request, at most every quarter of an hour however often it is called. Nothing while no one
     * is signed in.
     */
    suspend fun checkNotifications(inbox: Inbox) {
        if (!signedIn) return
        inbox.serviceFor(account?.current?.id)
        if (!inbox.claimServiceCheck()) return
        notifications.unseenCount()?.let(inbox::heardUnseen)
    }

    /** Asks who is signed in and keeps their name and picture with the account. Null when no one is, or the service didn't say. */
    suspend fun describeAccount(): AccountInfo? {
        val store = account ?: return null
        val id = store.current?.id ?: return null
        val info = accounts.info() ?: return null
        // Switched to another account while the service answered: the answer was about the one before.
        if (store.current?.id != id) return null
        store.describe(id, info)
        return info
    }

    /** The channel [channelId]'s videos, newest first, without short ones: for Play all and Shuffle on its page. */
    suspend fun uploads(channelId: String): List<com.blazify.video.core.browse.Item.Video> {
        val id = channels.idOf(channelId) ?: return emptyList()
        val list = com.blazify.video.core.home.uploadsPlaylist(id)?.replaceFirst("UU", "UULF") ?: return emptyList()
        return playlists.get(list)?.items?.items.orEmpty().filterIsInstance<com.blazify.video.core.browse.Item.Video>()
    }

    private val names = VideoNames(http)

    /**
     * The videos [text] names, to make a playlist of. When its one link is a playlist's, that playlist's
     * videos, up to [FROM_PLAYLIST_MOST], with its title; otherwise every video it links to, in order and
     * each once, with the name on its first line when it has one, as a playlist shared as links does.
     * Null when it names no video and no playlist.
     */
    suspend fun videosFrom(text: String): FromLinks? {
        PlaylistLinks.playlistIn(text)?.let { list ->
            val page = playlists.get(list) ?: return FromLinks(null, emptyList(), fromPlaylist = true)
            val videos = page.items.items.filterIsInstance<Item.Video>().toMutableList()
            var next = page.items.next
            while (next != null && videos.size < FROM_PLAYLIST_MOST) {
                val more = playlists.more(next) ?: break
                videos += more.items.filterIsInstance<Item.Video>()
                next = more.next
            }
            return FromLinks(page.title.ifBlank { null }, videos.distinctBy { it.id }.take(FROM_PLAYLIST_MOST).map(SavedVideo::from), fromPlaylist = true)
        }
        val ids = PlaylistLinks.videosIn(text).ifEmpty { return null }
        return FromLinks(PlaylistLinks.nameIn(text), ids.map { SavedVideo(it, "", picture = "https://i.ytimg.com/vi/$it/mqdefault.jpg") }, fromPlaylist = false)
    }

    /**
     * Fills in the titles and channels of the videos in [ids] that [library] keeps without them, such as a
     * playlist made from links, a few at a time, up to [NAMED_MOST], from the service's light description of
     * a link to each. What isn't found stays as it was, to try again another time.
     */
    suspend fun nameVideos(ids: List<String>, library: LibraryStore) {
        ids.distinct().take(NAMED_MOST).chunked(NAMED_TOGETHER).forEach { group ->
            val named = coroutineScope { group.map { id -> async { names.of(id) } }.map { it.await() } }.filterNotNull()
            if (named.isNotEmpty()) library.describeVideos(named)
        }
    }

    /** The page under the player for the video [id], for apps that hold ids as text. */
    suspend fun videoPage(id: String): VideoPage? = VideoId.of(id)?.let { videos.get(it) }

    /** What to play for a pasted [link] or id, or null when it isn't a video. */
    suspend fun resolve(link: String, wish: PlaybackWish, audioOnly: Boolean = false): Resolution? =
        VideoId.fromLink(link)?.let { resolver.resolve(it, wish, audioOnly) }?.also { noteTitle(it) }

    /** The player's answer carries the title as its maker wrote it, kept when the page shows another. */
    private suspend fun noteTitle(found: Resolution) {
        val info = when (found) {
            is Resolution.Playable -> found.info
            is Resolution.Live -> found.info
            else -> return
        }
        originalTitles.heardFromPlayer(info.id.value, info.title)
    }

    /**
     * Playing to TVs and speakers. A TV shows this phone as [remoteName]; [sockets] reaches cast
     * devices where the platform can, and without it only TVs with YouTube are played to.
     */
    fun casting(remoteName: String, sockets: CastSockets?): Casting =
        Casting(http, appSettings(), sockets, remoteName, findAudio = ::castAudio, now = ::nowMillis)

    /** A link to [id]'s sound that a speaker can fetch by itself, in a format every speaker plays. */
    private suspend fun castAudio(id: String): CastAudio? {
        val video = VideoId.of(id) ?: return null
        val found = resolver.resolve(video, PlaybackWish(audioCodecs = listOf(AudioCodec.AAC, AudioCodec.OPUS)), audioOnly = true)
        val audio = ((found as? Resolution.Playable)?.choice as? FormatChoice.AudioOnly)?.audio ?: return null
        val link = (audio.link as? StreamLink.Plain)?.url ?: return null
        return CastAudio(link, audio.mimeType.substringBefore(';').trim())
    }

    /**
     * Finds [link]'s streams for a player that plays the single stream a door gives, as the iPhone's does:
     * a door with one is taken at once, without checking its files' links.
     */
    suspend fun resolveStreaming(link: String, wish: PlaybackWish): Resolution? =
        VideoId.fromLink(link)?.let { resolver.resolve(it, wish, audioOnly = false, streamFirst = true) }?.also { noteTitle(it) }

    fun close() {
        runner.close()
        http.close()
    }
}

@OptIn(ExperimentalTime::class)
private fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** How many followed channels are read for Offline picks each time. */
private const val FOLLOWED_FOR_PICKS = 30

/** The most videos a playlist made from a playlist's link takes. */
private const val FROM_PLAYLIST_MOST = 500

/** The most videos named at once after a playlist is made from links, and how many are asked about together. */
private const val NAMED_MOST = 200
private const val NAMED_TOGETHER = 4
