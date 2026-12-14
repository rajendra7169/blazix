package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.blazify.video.core.browse.ChannelTabKind
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Link
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.music.Mood
import com.blazify.video.core.music.MusicCard
import com.blazify.video.core.music.MusicKind
import com.blazify.video.core.music.asSong
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.ui.blocks.boxHasTheKeys
import com.blazify.video.ui.play.PlayerSheet
import com.blazify.video.ui.play.PlayingList
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** The five places the bottom bar leads to. */
enum class Tab { Home, Shorts, Explore, Offline, Library }

/** The scheme of links to the app's own places, as shortcuts and widgets on the home screen open them. */
const val PLACE_SCHEME = "blazix"

/** A screen inside a tab. Tabs start at their own root and stack screens on top. */
sealed interface Screen {
    data class Root(val tab: Tab) : Screen

    /** A video with its player. The item is kept so its title and picture show before the page loads. */
    data class Watch(val video: Item.Video) : Screen

    /** Short videos one at a time, starting at [startId]; only those of [fixed] when it is given, such as a sound's. */
    /** Short videos from [startId]; with [fixed], those only, and with [ends] nothing after them, as Offline's Shorts, swiped both ways. */
    data class Shorts(val startId: String, val fixed: List<String>? = null, val ends: Boolean = false) : Screen

    /** A channel's page, on its tab of [startTab] kind when given, such as its short videos. */
    data class Channel(val id: String, val name: String?, val startTab: ChannelTabKind? = null) : Screen

    /** A sound of short videos, with every short made with it; [fromShort] is where it was found. */
    data class Sound(val key: String, val title: String, val picture: String?, val fromShort: String) : Screen

    /** The sounds the person saved. */
    data object SavedSounds : Screen

    data class Playlist(val id: String, val title: String?) : Screen

    data class TopicPage(val topic: Topic) : Screen

    /** A playlist the person made. */
    data class MyPlaylist(val id: String) : Screen

    /** Every playlist the person made or saved. */
    data object Playlists : Screen

    /** Every item of one shelf, from its "See all". */
    data class Shelf(val reason: String?, val title: String, val items: List<Item>) : Screen

    /** One of the library's lists. */
    data class Saved(val list: SavedList) : Screen

    /** Every setting. */
    data object Settings : Screen

    /** One page of the settings, such as "playing". */
    data class SettingsPage(val section: String) : Screen

    /** The person's account, signed in or not. */
    data object Account : Screen

    /** The service's own sign-in page. */
    data object SignIn : Screen

    /** A developer screen showing every building block, while the app is being built. */

    /** The customisation hub. */
    data object LookAndFeel : Screen

    /** The music hub: moods, the music home's shelves, and music search. */
    data object Music : Screen

    /** The seconds of videos the person marked, with their notes. */
    data object Moments : Screen

    /** The premieres and live broadcasts the person asked to be told about. */
    data object Reminders : Screen

    /** The bell's page: the new video alerts kept on this device, and the account's own notifications on the service. */
    data object Notifications : Screen

    data class MusicAlbum(val id: String, val title: String?) : Screen

    data class MusicArtist(val id: String, val name: String?) : Screen

    data class MusicPlaylist(val id: String, val title: String?) : Screen

    /** The playlists for one mood or genre. */
    data class MusicMood(val mood: Mood) : Screen

    /** Everything a music shelf's "More" leads to. */
    data class MusicMore(val browseId: String, val title: String) : Screen
}

enum class SavedList(val title: String) {
    History("History"),
    Liked("Liked videos"),
    WatchLater("Watch later"),
    Subscriptions("Subscriptions"),
    Playlists("Saved playlists"),
}

/**
 * One screen in a stack, with the state it keeps while it is there: what it
 * loaded, how far it was scrolled, what was typed. Going deeper and coming back
 * finds the screen exactly as it was left.
 */
@Stable
class Entry internal constructor(val screen: Screen) {
    private val kept = mutableMapOf<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    internal fun <T> keep(name: String, create: () -> T): T = kept.getOrPut(name, create) as T
}

/**
 * Where the person is: which tab is showing, and the screens stacked inside
 * each tab. Every tab keeps its own stack, so switching tabs and back returns
 * to where they were, the way people expect from a phone app.
 */
@Stable
class Navigator(start: Tab = Tab.Home) {

    /** The player over the whole app. */
    val player = PlayerSheet()

    /** The short video playing on the screen of short videos while that screen shows, for picture in picture. */
    var shortPlaying: String? by mutableStateOf(null)

    /** On a computer, the short videos across the whole screen, the window's bar and guide put away, as full screen does for a video. */
    var shortsFullscreen by mutableStateOf(false)

    /** On a computer, whether short videos show that ↑ and ↓ move through: set by their screen while it is there. */
    var shortsTakeArrows = false

    /**
     * ↑ and ↓ over the short videos, as -1 for the previous one and 1 for the next, for their screen to act on. Handed
     * over without waiting, from the window's keys: the screen itself drops those that come while it rests after a step.
     */
    private val arrowSteps = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val shortsArrowSteps: SharedFlow<Int> get() = arrowSteps

    /**
     * Hands ↑ (-1) or ↓ (1) to the short videos showing: true when they take it. A box to type in that has the keys
     * keeps them, as its own arrows move in what was typed.
     */
    fun arrowToShorts(by: Int): Boolean {
        if (!shortsTakeArrows || boxHasTheKeys) return false
        arrowSteps.tryEmit(by)
        return true
    }

    /**
     * While short videos opened from a feed show: the one playing, as a video for the mini player, with the screen that
     * brings it back, so Back makes it small rather than closing it. Null otherwise, or when nothing plays yet.
     */
    var shortShrinks: (() -> Pair<Item.Video, Screen.Shorts>?)? = null

    /** The short being watched when the Shorts tab was left, and how far into it, so coming back resumes it. */
    var lastShort: Pair<String, Long>? = null

    /** How many times Home was tapped again while showing itself, each asking it to go to its top and load afresh. */
    var homeRefreshes by mutableStateOf(0)
        private set

    /** The watch-together sheet is open, with the room code a link brought, if one did. */
    var togetherOpen by mutableStateOf(false)
    var togetherCode: String? by mutableStateOf(null)

    var tab by mutableStateOf(start)
        private set

    private var stacks by mutableStateOf(Tab.entries.associateWith { listOf(Entry(Screen.Root(it))) })

    val current: Entry get() = stacks.getValue(tab).last()

    val canGoBack: Boolean get() = player.onTheGo || player.fullscreen || (player.video != null && player.expanded) || stacks.getValue(tab).size > 1 || tab != Tab.Home

    /** Counts the times the Shorts tab was opened from another tab, so each visit starts somewhere new. */
    var shortsVisits by mutableStateOf(0)
        private set

    /** Asks for the search field, focused with the keyboard up; a count, so each ask is seen once. */
    var searchAsked by mutableStateOf(0)
    var searchHandled = 0

    /** On a computer: the list of the keys showing, as ? asks; and asks for the search across the top, as / does, a count. */
    var keysShown by mutableStateOf(false)
    var searchFocusAsked by mutableStateOf(0)

    /** Words typed into the search across the top of a wide window, for Explore to search for when it opens. */
    var pendingSearch: String? by mutableStateOf(null)

    /** Searches for [words] at once, as the search across the top of a wide window does on Enter. */
    fun search(words: String, exploreHidden: Boolean) {
        if (words.isBlank()) return
        pendingSearch = words.trim()
        if (exploreHidden) open(Screen.Root(Tab.Explore)) else select(Tab.Explore)
    }

    /** Asks Home for the feed of the channels followed, from Subscriptions in a wide window's guide; a count, so each ask is seen once. */
    var subscriptionsAsked by mutableStateOf(0)
        private set

    fun openSubscriptions() {
        subscriptionsAsked++
        select(Tab.Home)
        stacks = stacks + (Tab.Home to stacks.getValue(Tab.Home).take(1))
    }

    /** Opens search with the keyboard up, from a search button anywhere: in Explore, or over this tab when Explore is hidden. */
    fun openSearch(exploreHidden: Boolean) {
        searchAsked++
        if (exploreHidden) open(Screen.Root(Tab.Explore)) else select(Tab.Explore)
    }

    /**
     * Opens search with the keyboard up over the tab showing, as Home's search button does, so that tab stays lit in
     * the bar and Back comes back to it; in Explore, Explore's own search.
     */
    fun openSearchHere() {
        searchAsked++
        when {
            tab == Tab.Explore -> select(Tab.Explore)
            (stacks.getValue(tab).last().screen as? Screen.Root)?.tab == Tab.Explore -> Unit
            else -> open(Screen.Root(Tab.Explore))
        }
    }

    /** Opens [tab]. Opening the tab that is already showing returns it to its root. */
    fun select(tab: Tab) {
        if (tab == this.tab) {
            // Home tapped again while showing itself goes to its top and builds it afresh, as the service's app does.
            if (tab == Tab.Home && stacks.getValue(tab).size == 1) homeRefreshes++
            stacks = stacks + (tab to stacks.getValue(tab).take(1))
        }
        if (tab == Tab.Shorts && this.tab != Tab.Shorts) shortsVisits++
        if (tab != this.tab) Diagnostics.info("screen", "${tab.name} tab")
        this.tab = tab
    }

    fun open(screen: Screen) {
        Diagnostics.info("screen", "opened ${screen::class.simpleName?.substringAfterLast('$')}")
        stacks = stacks + (tab to stacks.getValue(tab) + Entry(screen))
    }

    /**
     * Opens a link to one of the service's own pages, as shared in from another
     * app, pasted, or tapped in a description: a video plays, from the time the
     * link names when it names one, a short opens in the short-video player, and
     * a playlist or channel opens as a page. False when it is none of these.
     */
    fun openLink(link: String): Boolean {
        when (val target = Link.of(link)) {
            is Link.Video -> {
                player.startAt = target.startSeconds
                open(target.video)
            }
            is Link.Playlist -> open(Screen.Playlist(target.id, ""))
            is Link.Channel -> open(Screen.Channel(target.id, ""))
            null -> return false
        }
        return true
    }

    /**
     * Opens one of the app's own places from a blazix:// link, as the home screen's shortcuts and
     * widgets hand them over: blazix://search, blazix://shorts, blazix://offline, blazix://music,
     * blazix://subscriptions, or blazix://watch?v=<id>&t=<seconds> for a video from a time. A tab
     * taken out of the bar opens as a screen instead. False when the link is none of these.
     */
    fun openPlace(link: String, hiddenTabs: List<String>): Boolean {
        val rest = link.takeIf { it.startsWith("$PLACE_SCHEME://") }?.removePrefix("$PLACE_SCHEME://") ?: return false
        val query = rest.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        fun go(to: Tab) = if (to.name in hiddenTabs) open(Screen.Root(to)) else select(to)
        when (rest.substringBefore('?').trimEnd('/')) {
            "search" -> openSearch(exploreHidden = Tab.Explore.name in hiddenTabs)
            "shorts" -> go(Tab.Shorts)
            "offline" -> go(Tab.Offline)
            "music" -> open(Screen.Music)
            // An invitation to watch together, from a friend: the sheet opens with their room's code.
            "together" -> {
                togetherCode = query["room"]?.takeIf { it.isNotBlank() }
                togetherOpen = true
            }
            "subscriptions" -> {
                select(Tab.Library)
                open(Screen.Saved(SavedList.Subscriptions))
            }
            "watch" -> {
                val id = query["v"]?.takeIf { it.isNotBlank() } ?: return false
                return openLink("https://www.youtube.com/watch?v=$id" + (query["t"]?.toLongOrNull()?.let { "&t=$it" } ?: ""))
            }
            else -> return false
        }
        return true
    }

    /**
     * Opens a music tile: an album, artist or playlist as a page. A song or a video plays in the music player, as
     * everything on the music side does, with the other songs and videos of its [shelf] queued around it, as a
     * shelf's Play all has them, and the song's radio playing on once they run out. [title] names the shelf.
     */
    fun open(card: MusicCard, shelf: List<MusicCard> = emptyList(), title: String? = null) {
        when (card.kind) {
            MusicKind.Album -> open(Screen.MusicAlbum(card.id, card.title))
            MusicKind.Artist -> open(Screen.MusicArtist(card.id, card.title))
            MusicKind.Playlist -> open(Screen.MusicPlaylist(card.id, card.title))
            MusicKind.Song, MusicKind.Video -> {
                val songs = shelf.mapNotNull { it.asSong() }.distinctBy { it.id }
                val from = songs.indexOfFirst { it.id.value == card.id }
                if (from >= 0) {
                    player.playSongs(songs, from = from, title = title)
                } else {
                    card.asSong()?.let { player.playSongs(listOf(it)) }
                }
            }
        }
    }

    /**
     * Opens short videos. A short tapped under a video playing opens over it: the full player steps down to its small
     * form first, else the short would open behind it and nothing would seem to happen.
     */
    private fun openShorts(screen: Screen.Shorts) {
        if (player.expanded) player.minimize()
        open(screen)
    }

    /** Opens whatever [item] is: a video (short ones in the short-video player), a channel or a playlist. */
    fun open(item: Item) {
        when (item) {
            is Item.Video -> if (item.isShort) openShorts(Screen.Shorts(item.id.value)) else player.open(item)
            is Item.Channel -> open(Screen.Channel(item.id, item.name))
            is Item.Playlist -> open(Screen.Playlist(item.id, item.title))
        }
    }

    /**
     * Opens [item] as one of [list], as the service's app does from a channel or a playlist: a video plays with the
     * list's videos after it, and a short opens among the list's short videos, on that one, the ones before it a swipe back and whatever
     * the service would pick next only after them. [title] names the list in the player; [owner] says whose it is.
     */
    fun openFrom(item: Item, list: List<Item>, title: String, owner: String? = null, id: String? = null) {
        if (item !is Item.Video) return open(item)
        if (item.isShort) {
            val shorts = list.filterIsInstance<Item.Video>().filter { it.isShort }.map { it.id.value }.distinct()
            val from = shorts.indexOf(item.id.value)
            return openShorts(Screen.Shorts(item.id.value, fixed = if (from >= 0) shorts else null))
        }
        val videos = list.filterIsInstance<Item.Video>().filterNot { it.isShort }.distinctBy { it.id }
        val from = videos.indexOfFirst { it.id == item.id }
        if (from < 0) return player.open(item)
        player.playList(PlayingList(title, videos, id = id, owner = owner), from = from)
    }

    /** One step back: out of the player, then the previous screen in this tab, else Home. False when there is nowhere to go. */
    fun back(): Boolean {
        if (player.back()) return true
        val stack = stacks.getValue(tab)
        return when {
            stack.size > 1 -> {
                // Short videos opened from a feed go on in the mini player, as a video does, rather than closing; on
                // the Shorts tab they just go back, as before.
                val shrunk = if (tab != Tab.Shorts && stack.last().screen is Screen.Shorts) shortShrinks?.invoke() else null
                stacks = stacks + (tab to stack.dropLast(1))
                shrunk?.let { (video, screen) -> player.openSmall(video) { open(screen) } }
                true
            }
            tab != Tab.Home -> {
                tab = Tab.Home
                true
            }
            else -> false
        }
    }
}

internal val LocalEntry = staticCompositionLocalOf<Entry> { Entry(Screen.Root(Tab.Home)) }

/**
 * Like `remember`, but kept for as long as the screen is in its stack rather
 * than only while it is showing. [name] tells a screen's kept values apart.
 */
@Composable
fun <T> rememberKept(name: String, vararg keys: Any?, create: () -> T): T {
    val entry = LocalEntry.current
    val fullName = name + keys.joinToString(prefix = "|", separator = "|")
    return remember(entry, fullName) { entry.keep(fullName, create) }
}
