package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.core.music.Song
import com.blazify.video.core.music.isSong
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.ui.frame.Entry
import com.blazify.video.ui.frame.Screen

/**
 * The player that sits over the whole app, the way it does in the service's
 * own app: open, it fills the screen with the video and its page; pulled down,
 * it shrinks into the mini player over the tabs; swiped up, it goes full
 * screen. One video at a time.
 */
/** How the player settles into the full page or the mini player when let go. */
internal val SettleSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 420f)

@Stable
class PlayerSheet {

    /** The video open in the player, or null when it is closed. */
    var video: Item.Video? by mutableStateOf(null)
        private set

    /** Where the video's page keeps its state while the video is open. */
    internal var entry: Entry? by mutableStateOf(null)
        private set

    /** True when the person last asked for the full page rather than the mini player. */
    var expanded by mutableStateOf(false)
        private set

    private var fullscreenNow by mutableStateOf(false)

    /** Full screen; leaving it unlocks the screen too. */
    var fullscreen: Boolean
        get() = fullscreenNow
        set(value) {
            fullscreenNow = value
            if (!value) locked = false
        }

    /** In full screen, every touch on the picture is ignored until it is unlocked, as in the service's app. */
    var locked by mutableStateOf(false)

    /** On-the-go mode: big buttons, sound only, over everything. */
    var onTheGo by mutableStateOf(false)

    /** Only the sound is fetched and played, to save data, the video's picture standing in; kept from video to video until turned off. */
    var soundOnly by mutableStateOf(false)

    /**
     * How far it is pulled down: 0 is the full page, 1 is the mini player. Follows the finger while dragging.
     * Bounded, because the settling spring overshoots a little past either end, and a page pulled past
     * 0 or 1 would ask for negative padding, which stops the app.
     */
    val collapse = Animatable(1f).apply { updateBounds(0f, 1f) }

    /** The videos to play next, best first, for autoplay. Filled in by the video's page. */
    var upNext: List<Item.Video> by mutableStateOf(emptyList())

    /** Videos the person asked to play next, before anything from [upNext]. */
    var queue: List<Item.Video> by mutableStateOf(emptyList())
        private set

    /** What plays when this one ends or Next is pressed: the queue, the list again from the top when it loops, then up next. */
    val next: Item.Video? get() = queue.firstOrNull() ?: list?.takeIf { loopList }?.videos?.firstOrNull() ?: upNext.firstOrNull()

    /** The playlist or mix being played through, every video of it in order; null while single videos play. */
    var list: PlayingList? by mutableStateOf(null)
        private set

    /** Starts the list again from the top after its last video. */
    var loopList by mutableStateOf(false)

    /** Plays [list] from its video at [from], the rest of it after, as a playlist's Play does. */
    fun playList(list: PlayingList, from: Int = 0) {
        val first = list.videos.getOrNull(from) ?: return
        // A video a playlist holds twice plays once, as each place in the list is found by its id.
        this.list = list.copy(videos = list.videos.distinctBy { it.id })
        loopList = false
        open(first)
        queueRestOfList()
    }

    /** Plays the list's video [id] now, the list going on from there. */
    fun playInList(id: String) {
        val now = list ?: return playFromQueue(id)
        val chosen = now.videos.firstOrNull { it.id.value == id } ?: return
        open(chosen)
        queueRestOfList()
    }

    /** Moves the list's video at [from] to [to], as dragged; what plays next follows the new order. */
    fun moveInList(from: Int, to: Int) {
        val now = list ?: return
        if (from !in now.videos.indices || to !in now.videos.indices || from == to) return
        list = now.copy(videos = now.videos.toMutableList().apply { add(to, removeAt(from)) })
        queueRestOfList()
    }

    /** Takes [id] out of the list, unless it is the one playing. */
    fun removeFromList(id: String) {
        val now = list ?: return removeFromQueue(id)
        if (id == video?.id?.value) return
        list = now.copy(videos = now.videos.filter { it.id.value != id })
        queueRestOfList()
    }

    /** Mixes the list's videos after the one playing into a random order. */
    fun shuffleList() {
        val now = list ?: return shuffleUpNext(!shuffled)
        val at = now.videos.indexOfFirst { it.id == video?.id }
        list = now.copy(videos = now.videos.take(at + 1) + now.videos.drop(at + 1).shuffled())
        queueRestOfList()
    }

    /** With a list playing, what plays next is the rest of the list after the video playing. */
    private fun queueRestOfList() {
        val now = list ?: return
        val at = now.videos.indexOfFirst { it.id == video?.id }
        if (at >= 0) queue = now.videos.drop(at + 1)
    }

    /** Plays [video] after the one playing, or now when nothing is; with a list playing, it joins the list there. */
    fun playNext(video: Item.Video) {
        if (this.video == null) return open(video)
        list?.let { now ->
            val rest = now.videos.filter { it.id != video.id }
            val at = rest.indexOfFirst { it.id == this.video?.id }
            list = now.copy(videos = rest.take(at + 1) + video + rest.drop(at + 1))
            return queueRestOfList()
        }
        queue = listOf(video) + queue.filter { it.id != video.id }
    }

    /** Puts [video] at the end of the queue, or plays it now when nothing is playing; with a list playing, at its end. */
    fun addToQueue(video: Item.Video) {
        if (this.video == null) return open(video)
        list?.let { now ->
            list = now.copy(videos = now.videos.filter { it.id != video.id } + video)
            return queueRestOfList()
        }
        queue = queue.filter { it.id != video.id } + video
    }

    /** Takes [id] out of the queue. */
    fun removeFromQueue(id: String) {
        queue = queue.filter { it.id.value != id }
    }

    /** Moves the queued video at [from] to [to], as dragged. */
    fun moveInQueue(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        queue = queue.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Plays the queued video [id] now, the rest of the queue after it. */
    fun playFromQueue(id: String) {
        val chosen = queue.firstOrNull { it.id.value == id } ?: return
        queue = queue.filter { it.id.value != id }
        open(chosen)
    }

    /**
     * Plays [songs] from the one at [from], the rest after it, as an album or a list of
     * songs does; with [shuffle], all of them in a mixed order. Once the queue runs out,
     * the song's radio carries on.
     */
    fun playSongs(songs: List<Song>, from: Int = 0, shuffle: Boolean = false) {
        val order = if (shuffle) songs.shuffled() else songs.drop(from)
        val first = order.firstOrNull() ?: return
        open(first.toVideo())
        queue = order.drop(1).map { it.toVideo() }
        shuffled = shuffle
    }

    /** Whether the comments fill the page under the video. */
    var commentsOpen by mutableStateOf(false)

    /** Whether a broadcast's chat, live or replayed, fills the page under the video. */
    var chatOpen by mutableStateOf(false)

    /** Whether the person disliked the video playing, shared by its page and the full-screen buttons. */
    var disliked by mutableStateOf(false)

    /** Whether the queue shows every video on the video's page, or folds away to what plays next. */
    var queueOpen by mutableStateOf(false)

    /** True when the songs queued were mixed into a random order. */
    var shuffled by mutableStateOf(false)

    /** Mixes what is queued and what plays next into a random order, or leaves them as they are. */
    fun shuffleUpNext(on: Boolean) {
        shuffled = on
        if (on) {
            queue = queue.shuffled()
            upNext = upNext.shuffled()
        }
    }

    /** Moves on to what plays next, keeping the player open or minimised as it is. */
    fun advance() {
        val coming = next ?: return
        queue = queue.filter { it.id != coming.id }
        val wasOpen = expanded
        open(coming)
        // In a list, what comes after is the list from there, which also starts it again when it loops.
        if (list?.videos?.any { it.id == coming.id } == true) queueRestOfList()
        if (!wasOpen) expanded = false
    }

    /**
     * Shows [video], which a TV moved on to by itself, keeping the player open or minimised as it
     * is; the queue drops what the TV played through on its way there.
     */
    fun follow(video: Item.Video) {
        val at = queue.indexOfFirst { it.id == video.id }
        if (at >= 0) queue = queue.drop(at + 1)
        val wasOpen = expanded
        open(video)
        if (!wasOpen) expanded = false
    }

    /** Where the next video opened should start, in seconds, when a link asked for a moment; taken once. */
    var startAt: Long? = null

    /** The open video's chapters, filled in by its page. */
    var chapters: List<Chapter> by mutableStateOf(emptyList())

    /** How much each stretch of the open video is replayed, and its most replayed moments, filled in by its page. */
    var replays: List<Float> by mutableStateOf(emptyList())
    var mostReplayedMs: List<Long> by mutableStateOf(emptyList())

    /** Captions on for what is playing; starts from the setting. */
    var captions by mutableStateOf(false)

    /** The language captions are shown in, chosen in the player; null takes the setting, else the phone's own. */
    var captionLanguage by mutableStateOf<String?>(null)

    /** Repeat what is playing. */
    var looping by mutableStateOf(false)

    /** A part of the open video played over and over, for practising, from [loopFromMs] to [loopToMs]; both null when off. */
    var loopFromMs by mutableStateOf<Long?>(null)
    var loopToMs by mutableStateOf<Long?>(null)

    /** Each time round, the looped part plays a little faster, up to normal speed. */
    var loopSpeedsUp by mutableStateOf(false)

    var sleep by mutableStateOf(SleepTimer.Off)
        private set

    /** Counts up each time a timer is set, so a new timer of the same length starts over. */
    var sleepStarts by mutableStateOf(0)
        private set

    fun startSleep(timer: SleepTimer) {
        sleep = timer
        sleepStarts++
        sleepEndsAtMs = timer.minutes?.let { nowMs() + it * 60_000L }
    }

    /** When a timer of minutes runs out, in milliseconds since 1970; null for none. */
    private var sleepEndsAtMs: Long? = null

    /** How long the sleep timer has left, in milliseconds, while one of minutes runs. */
    fun sleepLeftMs(): Long? = sleepEndsAtMs?.let { (it - nowMs()).coerceAtLeast(0) }

    /** The sleep timer has run out. */
    fun slept() {
        sleep = SleepTimer.Off
    }

    /** Videos played before this one, the most recent last, for Previous. */
    private var before by mutableStateOf(emptyList<Item.Video>())

    /** True when there is a video to go back to. */
    val hasPrevious: Boolean get() = before.isNotEmpty()

    /** Where the floating mini player rests: which side, and top or bottom. */
    var floatAtStart by mutableStateOf(false)
    var floatAtTop by mutableStateOf(false)

    /** Fills in what a video opened from a link didn't say, once its page has been read. */
    fun describe(title: String, channelName: String?, channelId: String?) {
        val now = video ?: return
        if (now.title.isNotBlank() || title.isBlank()) return
        video = now.copy(title = title, channelName = channelName ?: now.channelName, channelId = channelId ?: now.channelId)
    }

    /** Goes back to the video played before this one; Next then returns to this one. */
    fun previous() {
        val back = before.lastOrNull() ?: return
        val current = video
        before = before.dropLast(1)
        show(back)
        expanded = expanded || current == null
        current?.let { queue = listOf(it) + queue.filter { queued -> queued.id != it.id } }
        if (list?.videos?.any { it.id == back.id } == true) queueRestOfList()
    }

    fun open(video: Item.Video) {
        if (video.id != this.video?.id) {
            Diagnostics.info("screen", "opened ${if (video.isSong) "song" else "video"} ${video.id.value}")
            this.video?.let { playing -> before = (before.filter { it.id != playing.id } + playing).takeLast(HISTORY_KEPT) }
            // Videos and songs never share a queue, as in the service's own apps: a video starts with the
            // songs left from an album taken out, so a video is followed by videos, and a song by songs.
            queue = queue.filter { it.isSong == video.isSong }
            // A video from outside the list playing ends the list, as in the service's app.
            if (list?.videos?.none { it.id == video.id } == true) list = null
            show(video)
        }
        expanded = true
    }

    /** Puts [video] in the player, with a fresh page, without touching the history. */
    private fun show(video: Item.Video) {
        if (video.id != this.video?.id) {
            this.video = video
            entry = Entry(Screen.Watch(video))
            upNext = emptyList()
            chapters = emptyList()
            replays = emptyList()
            mostReplayedMs = emptyList()
            commentsOpen = false
            chatOpen = false
            disliked = false
            looping = false
            loopFromMs = null
            loopToMs = null
            loopSpeedsUp = false
        }
    }

    fun expand() {
        expanded = true
    }

    fun minimize() {
        if (expanded) Diagnostics.info("screen", "player made small")
        fullscreen = false
        expanded = false
    }

    fun close() {
        if (video != null) Diagnostics.info("screen", "player closed")
        onTheGo = false
        fullscreen = false
        expanded = false
        video = null
        entry = null
        upNext = emptyList()
        before = emptyList()
        list = null
        queueOpen = false
    }

    /** One step back: out of full screen, then down to the mini player. False when there was nothing to do. */
    fun back(): Boolean = when {
        onTheGo -> {
            onTheGo = false
            true
        }
        chatOpen && expanded -> {
            chatOpen = false
            true
        }
        commentsOpen && expanded -> {
            commentsOpen = false
            true
        }
        queueOpen && expanded -> {
            queueOpen = false
            true
        }
        fullscreen -> {
            fullscreen = false
            true
        }
        video != null && expanded -> {
            minimize()
            true
        }
        else -> false
    }
}

/**
 * A playlist or mix played through, as its panel shows it: its name, its id when it is the service's,
 * who made it, whether it is one of the service's mixes, and its videos in the order they play.
 */
data class PlayingList(
    val title: String,
    val videos: List<Item.Video>,
    val id: String? = null,
    val owner: String? = null,
    val isMix: Boolean = id?.startsWith("RD") == true,
)

/** How many earlier videos Previous can go back through. */
private const val HISTORY_KEPT = 50

@OptIn(kotlin.time.ExperimentalTime::class)
private fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
