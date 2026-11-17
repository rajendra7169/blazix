package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.core.music.RepeatMode
import com.blazify.video.core.music.Song
import com.blazify.video.core.music.SongQueue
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

    /** On a computer, how far the page under the open video has scrolled it up, in pixels, as a web page would. */
    var pageScroll by mutableFloatStateOf(0f)

    /** Moves the page under the video by this many pixels, for the wheel over the picture on a computer. */
    var scrollPage: ((Float) -> Unit)? = null

    /** On a computer, the video across the window's whole width with the page under it, as the service's site's theater mode. */
    var theater by mutableStateOf(false)

    companion object {
        /** The loudest the player goes, half again as loud as the video itself. */
        const val LOUDEST = 1.5f
    }

    /** On a computer, the video in a small window of its own, kept over every other window. */
    var poppedOut by mutableStateOf(false)

    /**
     * Sets how loud the player is, from 0 to [LOUDEST], as the slider and the keys both do, unmuting it: past 1 is
     * louder than the video itself, where the player can, as for a quiet video.
     */
    fun setLoudness(level: Float, playback: Playback) {
        volume = level.coerceIn(0f, LOUDEST)
        playback.setFade(volume)
        if (playback.state.value.muted && volume > 0f) playback.setMuted(false)
    }

    /** On a computer, the music player's panels beside it: the words of the song, and what plays next. */
    var lyricsShown by mutableStateOf(true)
    var songsShown by mutableStateOf(false)

    /** On a computer, the song as a record turning on a player rather than its square picture. */
    var record by mutableStateOf(true)

    /** On a computer, the sound's level from the music player's slider, from 0 to 1. */
    var volume by mutableFloatStateOf(1f)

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

    /**
     * What plays when this one ends or Next is pressed: the queue, the list again from the top when it loops, then
     * up next. For a song, the music player's next song, the first again when the whole queue repeats, then its radio.
     */
    val next: Item.Video?
        get() = if (songsOn) {
            songs.nextAt?.let { songsKnown[songs.ids[it]] } ?: upNext.firstOrNull()
        } else {
            queue.firstOrNull() ?: list?.takeIf { loopList }?.videos?.firstOrNull() ?: upNext.firstOrNull()
        }

    /**
     * The songs lined up in the music player while a song plays, as a music app keeps them: those played, the one
     * playing and those to come, by id, shuffled or not, and repeating as asked. Empty while a video plays, but for
     * how it repeats, which carries on to the next songs.
     */
    var songs: SongQueue by mutableStateOf(SongQueue())
        private set

    /** Every song the music player's queue holds, by id, to show and play them. */
    private var songsKnown: Map<String, Item.Video> by mutableStateOf(emptyMap())

    /** Where the songs lined up come from, such as an album's name, for the queue's heading; null when they are songs picked here and there. */
    var songsTitle: String? by mutableStateOf(null)
        private set

    /** Every song of the music player's queue, in the order they play. */
    val songList: List<Item.Video> get() = songs.ids.mapNotNull(songsKnown::get)

    /** Counts up each time the song playing is to start again from the top, as when the whole queue repeats and it is the only song. */
    var startsOver by mutableStateOf(0)
        private set

    /** True while a song plays, when the music player's queue says what comes next. */
    private val songsOn: Boolean get() = video?.isSong == true

    /** Lines up [next] in the music player, knowing the songs [known], and keeps what plays next and the shuffle key in step. */
    private fun lineUp(next: SongQueue, known: List<Item.Video> = emptyList()) {
        val held = next.ids.toSet()
        // Only the songs it still holds are kept, so a long listen doesn't gather every song ever queued.
        songsKnown = (songsKnown + known.associateBy { it.id.value }).filterKeys { it in held }
        songs = next
        shuffled = next.shuffled
        queue = next.coming.mapNotNull(songsKnown::get)
    }

    /** Leaves the music player's queue as a video starts: only how it repeats stays, for the next songs. */
    private fun leaveSongs() {
        if (songs.ids.isEmpty() && songsTitle == null) return
        songs = SongQueue(repeatMode = songs.repeatMode)
        songsKnown = emptyMap()
        songsTitle = null
        shuffled = false
    }

    /** Plays the song at [index] of the music player's queue now; the one playing just plays on. */
    fun playSongAt(index: Int) {
        val chosen = songs.ids.getOrNull(index)?.let(songsKnown::get) ?: return
        open(chosen)
    }

    /** Moves the song at [from] in the music player's queue to [to], as dragged. */
    fun moveSong(from: Int, to: Int) = lineUp(songs.moved(from, to))

    /** Takes the songs [ids] out of the music player's queue, all but the one playing. */
    fun takeOutSongs(ids: List<String>) = lineUp(songs.without(ids))

    /** Puts back [song], taken out a moment ago, where it was in the music player's queue. */
    fun putBackSong(song: Item.Video, index: Int) {
        val added = songs.withAdded(listOf(song.id.value))
        lineUp(added.moved(added.ids.lastIndex, index.coerceIn(0, added.ids.lastIndex)), listOf(song))
    }

    /** Moves the song at [index] of the music player's queue to play after the one playing, behind any picked before it. */
    fun playSongNext(index: Int) = lineUp(songs.playingNextFrom(index))

    /** Puts [picked] to play after the one playing, in their order, behind any picked before. */
    fun playSongsNext(picked: List<Item.Video>) = lineUp(songs.withNext(picked.map { it.id.value }), picked)

    /** Takes out every song in the music player's queue but the one playing. */
    fun clearSongs() = lineUp(songs.cleared())

    /** Plays [song] on its own, its radio playing on after it, as Start radio does. */
    fun startRadio(song: Item.Video) {
        open(song)
        lineUp(SongQueue.of(listOf(song.id.value), 0).repeating(songs.repeatMode), listOf(song))
        songsTitle = null
    }

    /** The music player's queue locked, as it opens: songs can't be dragged to new places until it is unlocked. */
    var songsLocked by mutableStateOf(true)

    /** The repeat key: off, the whole queue, this song, and off again. */
    fun repeatNext() {
        val mode = songs.repeatMode.following
        songs = songs.repeating(mode)
        loopingNow = mode == RepeatMode.One
    }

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

    /**
     * Moves the list's or the queue's video [id] to play straight after the one playing, as a swipe to the right
     * in the list panel does; with a song playing, in the music player's queue.
     */
    fun playNextInList(id: String) {
        val now = list
        if (now == null) {
            if (songsOn) return songs.ids.indexOf(id).takeIf { it >= 0 }?.let(::playSongNext) ?: Unit
            val from = queue.indexOfFirst { it.id.value == id }
            if (from > 0) queue = listOf(queue[from]) + queue.filterIndexed { at, _ -> at != from }
            return
        }
        val from = now.videos.indexOfFirst { it.id.value == id }
        val at = now.videos.indexOfFirst { it.id == video?.id }
        if (from < 0 || from == at) return
        // One played above the one playing leaves a gap when it moves, so right after is one place sooner.
        moveInList(from, if (from > at) at + 1 else at)
    }

    /**
     * Puts back [video], taken out of the list or the queue a moment ago, at [index] of the list panel: the list's
     * own place, or in the queue, the place under the one playing.
     */
    fun putBackInList(video: Item.Video, index: Int) {
        val now = list
        if (now != null) {
            if (now.videos.any { it.id == video.id }) return
            val at = index.coerceIn(0, now.videos.size)
            list = now.copy(videos = now.videos.take(at) + video + now.videos.drop(at))
            return queueRestOfList()
        }
        if (songsOn) return putBackSong(video, songs.at + index)
        if (queue.any { it.id == video.id }) return
        val at = (index - 1).coerceIn(0, queue.size)
        queue = queue.take(at) + video + queue.drop(at)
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

    /**
     * Plays [video] after the one playing, or now when nothing is; with a list playing, it joins the list there,
     * and with a song playing, the music player's queue, behind any picked to play next before it.
     */
    fun playNext(video: Item.Video) {
        if (this.video == null) return open(video)
        if (songsOn) return playSongsNext(listOf(video))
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
        if (songsOn) return lineUp(songs.withAdded(listOf(video.id.value)), listOf(video))
        list?.let { now ->
            list = now.copy(videos = now.videos.filter { it.id != video.id } + video)
            return queueRestOfList()
        }
        queue = queue.filter { it.id != video.id } + video
    }

    /** Takes [id] out of the queue. */
    fun removeFromQueue(id: String) {
        if (songsOn) return takeOutSongs(listOf(id))
        queue = queue.filter { it.id.value != id }
    }

    /** Moves the queued video at [from] to [to], as dragged. */
    fun moveInQueue(from: Int, to: Int) {
        if (songsOn) return moveSong(from + songs.at + 1, to + songs.at + 1)
        if (from !in queue.indices || to !in queue.indices || from == to) return
        queue = queue.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Plays the queued video [id] now, the rest of the queue after it. */
    fun playFromQueue(id: String) {
        if (songsOn) return songsKnown[id]?.let(::open) ?: Unit
        val chosen = queue.firstOrNull { it.id.value == id } ?: return
        queue = queue.filter { it.id.value != id }
        open(chosen)
    }

    /**
     * Plays [songs] from the one at [from], as an album or a list of songs does: all of them make the music
     * player's queue, the ones before it above it; with [shuffle], all of them in a mixed order, from any of
     * them. [title] says where they come from, for the queue's heading. Once the queue runs out, the song's
     * radio carries on, unless the whole queue repeats.
     */
    fun playSongs(songs: List<Song>, from: Int = 0, shuffle: Boolean = false, title: String? = null) =
        playQueue(songs.map { it.toVideo() }, from, shuffle, title)

    /** Plays [videos], songs as the music player has them, as [playSongs] does: a fresh queue of them all, from the one at [from]. */
    fun playQueue(videos: List<Item.Video>, from: Int = 0, shuffle: Boolean = false, title: String? = null) {
        val ids = videos.map { it.id.value }
        if (ids.isEmpty()) return
        val start = ids.getOrNull(from) ?: ids.first()
        val lined = (if (shuffle) SongQueue.shuffledOf(ids) else SongQueue.of(ids, ids.indexOf(start))).repeating(this.songs.repeatMode)
        val first = videos.firstOrNull { it.id.value == lined.playing } ?: return
        open(first)
        lineUp(lined, videos)
        songsTitle = title
    }

    /** Whether the comments fill the page under the video. */
    var commentsOpen by mutableStateOf(false)

    /** The comments open in full screen: on a computer beside the picture, which makes room for them. */
    var fullComments by mutableStateOf(false)

    /** Whether a broadcast's chat, live or replayed, fills the page under the video. */
    var chatOpen by mutableStateOf(false)

    /** Whether the person disliked the video playing, shared by its page and the full-screen buttons. */
    var disliked by mutableStateOf(false)

    /** Whether the queue shows every video on the video's page, or folds away to what plays next. */
    var queueOpen by mutableStateOf(false)

    /** True when the songs queued were mixed into a random order. */
    var shuffled by mutableStateOf(false)

    /**
     * Mixes what is queued and what plays next into a random order, or leaves them as they are. For songs, the
     * music player's whole queue after the one playing is mixed, and turned off again it goes back to its order.
     */
    fun shuffleUpNext(on: Boolean) {
        if (songsOn) {
            lineUp(songs.withShuffle(on))
            if (on) upNext = upNext.shuffled()
            return
        }
        shuffled = on
        if (on) {
            queue = queue.shuffled()
            upNext = upNext.shuffled()
        }
    }

    /** Moves on to what plays next, keeping the player open or minimised as it is. */
    fun advance() {
        val coming = next ?: return
        val wasOpen = expanded
        if (songsOn) {
            // The whole queue repeating with one song in it: that song again, from the top.
            if (coming.id == video?.id) startsOver++ else open(coming)
            if (!wasOpen) expanded = false
            return
        }
        queue = queue.filter { it.id != coming.id }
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
        // The music player's queue keeps the songs played, so the TV's song is only moved on to there.
        val at = if (songsOn) -1 else queue.indexOfFirst { it.id == video.id }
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

    private var loopingNow by mutableStateOf(false)

    /** Repeat what is playing; for a song, the music player's repeat set to this song, or, turned off, to no repeat. */
    var looping: Boolean
        get() = loopingNow
        set(value) {
            loopingNow = value
            if (songsOn) {
                val mode = when {
                    value -> RepeatMode.One
                    songs.repeatMode == RepeatMode.One -> RepeatMode.Off
                    else -> songs.repeatMode
                }
                songs = songs.repeating(mode)
            }
        }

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

    /**
     * What is playing has played to its end: a sleep timer counting songs counts one more. True when the timer
     * says stop here, at the end of this one or of the last song it counts.
     */
    fun playedThrough(): Boolean {
        val left = sleep.songs ?: return sleep.atEnd
        if (left <= 1) return true
        sleep = sleep.copy(songs = left - 1)
        return false
    }

    /** The sleep timer has run out. */
    fun slept() {
        sleep = SleepTimer.Off
    }

    /** Videos played before this one, the most recent last, for Previous. */
    private var before by mutableStateOf(emptyList<Item.Video>())

    /**
     * True when there is a video to go back to. For a song, a song above it in the music player's queue, or at its
     * top, a song played before it that the queue doesn't hold.
     */
    val hasPrevious: Boolean get() = if (songsOn) songs.previousAt != null || songBefore != null else before.isNotEmpty()

    /** For a song at the top of the music player's queue, the one played before it, when the queue doesn't hold it. */
    private val songBefore: Item.Video? get() = before.lastOrNull()?.takeIf { it.id.value !in songs.ids }

    /** Where the floating mini player rests: which side, and top or bottom. */
    var floatAtStart by mutableStateOf(false)
    var floatAtTop by mutableStateOf(false)

    /** Fills in what a video opened from a link didn't say, once its page has been read. */
    fun describe(title: String, channelName: String?, channelId: String?) {
        val now = video ?: return
        if (now.title.isNotBlank() || title.isBlank()) return
        video = now.copy(title = title, channelName = channelName ?: now.channelName, channelId = channelId ?: now.channelId)
    }

    /**
     * Goes back to the video played before this one; Next then returns to this one. For a song, to the song
     * above it in the music player's queue, and at its top, to the song played before it, which joins the queue.
     */
    fun previous() {
        if (songsOn) {
            songs.previousAt?.let { songsKnown[songs.ids[it]] }?.let { above ->
                lineUp(songs.playingNow(above.id.value))
                show(above)
                return
            }
            val earlier = songBefore ?: return
            if (earlier.isSong) {
                before = before.dropLast(1)
                lineUp(songs.goingBackTo(earlier.id.value), listOf(earlier))
                show(earlier)
                return
            }
            leaveSongs()
        }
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
            if (video.isSong) {
                // A song is played where it stands in the music player's queue, or joins it after the one
                // playing; the first song after videos starts it, with any songs asked for meanwhile after it.
                val asked = if (this.video?.isSong == true) emptyList() else queue.filter { it.isSong && it.id != video.id }
                lineUp(songs.playingNow(video.id.value).withAdded(asked.map { it.id.value }), asked + video)
            } else {
                leaveSongs()
                queue = queue.filter { !it.isSong }
            }
            // A video from outside the list playing ends the list, as in the service's app.
            if (list?.videos?.none { it.id == video.id } == true) list = null
            show(video)
        }
        expanded = true
    }

    /** Puts [video] in the player, with a fresh page, without touching the history. */
    private fun show(video: Item.Video) {
        if (video.id != this.video?.id) {
            backToShorts = null
            this.video = video
            entry = Entry(Screen.Watch(video))
            upNext = emptyList()
            chapters = emptyList()
            replays = emptyList()
            mostReplayedMs = emptyList()
            commentsOpen = false
            chatOpen = false
            disliked = false
            // A song repeats as the music player's repeat says; a video starts without.
            loopingNow = video.isSong && songs.repeatMode == RepeatMode.One
            loopFromMs = null
            loopToMs = null
            loopSpeedsUp = false
        }
    }

    fun expand() {
        // A short made small from its screen opens that screen again on it, where swiping goes on.
        backToShorts?.let { back ->
            backToShorts = null
            return back()
        }
        expanded = true
    }

    /**
     * A short video made small from its screen opened from a feed, as Back does, as the service's app has it: the
     * mini player carries it on from where it was, and tapped or pulled up, opens that screen again on it, not the
     * usual player. Null for anything else in the player.
     */
    private var backToShorts: (() -> Unit)? = null

    /** Puts [video], a short made small from its screen, in the mini player, carrying on; [backTo] opens that screen again. */
    fun openSmall(video: Item.Video, backTo: () -> Unit) {
        open(video)
        expanded = false
        backToShorts = backTo
    }

    fun minimize() {
        if (expanded) Diagnostics.info("screen", "player made small")
        fullscreen = false
        expanded = false
    }

    fun close() {
        if (video != null) Diagnostics.info("screen", "player closed")
        // The songs lined up go with the music player; videos queued stay for the next video.
        if (songsOn) queue = emptyList()
        onTheGo = false
        fullscreen = false
        expanded = false
        video = null
        backToShorts = null
        entry = null
        upNext = emptyList()
        before = emptyList()
        list = null
        queueOpen = false
        leaveSongs()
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
