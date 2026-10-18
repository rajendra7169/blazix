package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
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

    var fullscreen by mutableStateOf(false)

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

    /** What plays when this one ends or Next is pressed. */
    val next: Item.Video? get() = queue.firstOrNull() ?: upNext.firstOrNull()

    /** Plays [video] after the one playing, or now when nothing is. */
    fun playNext(video: Item.Video) {
        if (this.video == null) open(video) else queue = listOf(video) + queue.filter { it.id != video.id }
    }

    /** Plays [videos] in order from the first, as a playlist's Play does. */
    fun playAll(videos: List<Item.Video>) {
        val first = videos.firstOrNull() ?: return
        open(first)
        queue = videos.drop(1)
    }

    /** Moves on to what plays next, keeping the player open or minimised as it is. */
    fun advance() {
        val coming = next ?: return
        queue = queue.filter { it.id != coming.id }
        val wasOpen = expanded
        open(coming)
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

    /** Repeat what is playing. */
    var looping by mutableStateOf(false)

    var sleep by mutableStateOf(SleepTimer.Off)
        private set

    /** Counts up each time a timer is set, so a new timer of the same length starts over. */
    var sleepStarts by mutableStateOf(0)
        private set

    fun startSleep(timer: SleepTimer) {
        sleep = timer
        sleepStarts++
    }

    /** The sleep timer has run out. */
    fun slept() {
        sleep = SleepTimer.Off
    }

    fun open(video: Item.Video) {
        if (video.id != this.video?.id) {
            this.video = video
            entry = Entry(Screen.Watch(video))
            upNext = emptyList()
            chapters = emptyList()
            replays = emptyList()
            mostReplayedMs = emptyList()
            looping = false
        }
        expanded = true
    }

    fun expand() {
        expanded = true
    }

    fun minimize() {
        fullscreen = false
        expanded = false
    }

    fun close() {
        fullscreen = false
        expanded = false
        video = null
        entry = null
        upNext = emptyList()
    }

    /** One step back: out of full screen, then down to the mini player. False when there was nothing to do. */
    fun back(): Boolean = when {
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
