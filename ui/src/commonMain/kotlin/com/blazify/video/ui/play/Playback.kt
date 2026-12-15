package com.blazify.video.ui.play

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.blazify.video.core.video.AudioTrackInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How the video playing is played, for the curious, as named lines: shown under Stats for nerds. */
data class PlaybackStats(val lines: List<Pair<String, String>>)

/** What the player is doing, for the screens to draw their own controls from. */
data class PlayerState(
    /** The video loaded, or null when nothing is. */
    val id: String? = null,
    val title: String? = null,
    val channelName: String? = null,
    val playing: Boolean = false,
    /** True while the video is being found or the picture is waiting for data. */
    val loading: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    /** Why it can't play, in words for the person, or null. */
    val problem: String? = null,
    /** True once it has played to the end (and isn't looping). */
    val ended: Boolean = false,
    val speed: Float = 1f,
    val muted: Boolean = false,
    /** The heights this video can play at here, best first, for the quality menu. */
    val qualities: List<Int> = emptyList(),
    /** The tallest of them this phone's decoder says it keeps up with; taller ones may stutter. Null when unknown. */
    val smoothUpTo: Int? = null,
    /** The height playing now. */
    val quality: Int? = null,
    /** True when the person picked the quality rather than leaving it to the settings. */
    val qualityPicked: Boolean = false,
    /** True for a broadcast that is live now, which has no end to show or seek to. */
    val live: Boolean = false,
    /** The languages the video's sound comes in, when it has more than one. */
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    /** The audio track playing, by its id. */
    val audioTrack: String? = null,
    /** The TV or speaker it plays on instead of this device, by name; null while it plays here. */
    val castTo: String? = null,
    /**
     * For a broadcast live now that can be rewound, how far back it goes, in milliseconds, with
     * [positionMs] counted from that far back; 0 when it can only be watched at the live edge.
     */
    val liveWindowMs: Long = 0,
    /** How far behind the live edge a rewound broadcast plays, in milliseconds. */
    val behindLiveMs: Long = 0,
    /** The menu's names for the qualities that play in HDR here, by height, such as "2160p60 HDR"; the rest go by height. */
    val qualityLabels: Map<Int, String> = emptyMap(),
    /** True while the picture playing is an HDR one. */
    val hdr: Boolean = false,
    /** The picture's width for its height, once the player knows it; a video wider than 16:9 makes a computer's player lower. */
    val aspect: Float? = null,
    /** For a video kept on the device, the height of its downloaded copy, which the quality menu goes back to. */
    val downloadedHeight: Int? = null,
) {
    /** True while a broadcast live now plays behind its live edge, rewound. */
    val behindLive: Boolean get() = live && behindLiveMs > LIVE_EDGE_SLACK_MS
}

/** Within this of the live edge, a broadcast counts as live, not rewound. */
private const val LIVE_EDGE_SLACK_MS = 8_000L

/**
 * The one player each platform gives the screens. The screens are shared and
 * draw the controls themselves; the platform only finds the streams, plays
 * them and shows the moving picture. There is one player for the whole app, so
 * opening a video anywhere stops the one before it.
 */
interface Playback {
    val state: StateFlow<PlayerState>

    /** Whether the sound's pitch can be moved by semitones on its own, apart from the speed. */
    val canShiftPitch: Boolean get() = false

    /** The address another player app can play what is loaded from, picture and sound together; null when there is none. */
    fun linkForOtherApps(): String? = null

    /** Whether the picture can be moved one frame at a time. */
    val canStepFrames: Boolean get() = false

    /** Moves the paused picture exactly one frame on, or back when not [forward]. */
    fun stepFrame(forward: Boolean) = Unit

    /** Plays [id] from [startSeconds]. Loading the video already loaded keeps it playing. [loop] repeats it, for short videos. */
    fun load(id: String, startSeconds: Long, loop: Boolean)

    /**
     * Plays [id] silently from its start as a preview in a feed. Unlike a video watched, it never shows on the
     * lock screen, in the notification or in the system's media controls; [load] of the same video, as when the
     * preview is opened, makes it a video watched, which does.
     */
    fun preview(id: String) {
        setMuted(true)
        load(id, 0, loop = false)
    }

    fun toggle()

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Jumps a rewound broadcast back to its live edge. */
    fun goLive() {}

    /** Tries the video that failed again. */
    fun retry()

    fun setSpeed(speed: Float)

    /** Silences it, as previews in feeds are. */
    fun setMuted(muted: Boolean)

    /** Plays the sound at [level] of its usual loudness, 1 for all of it: the sleep timer fades out with it. */
    fun setFade(level: Float) {}

    /** Plays at [height] from now on, keeping its place; null goes back to what the settings say. */
    fun setQuality(height: Int?)

    /** Plays the sound in the audio track [id] from now on, keeping its place; null goes back to the usual one. */
    fun setAudioTrack(id: String?) {}

    /**
     * What Next and Previous do outside the app: on the lock screen, in the notification,
     * on headphones and on a watch. Null hides the button there.
     */
    fun setSkips(next: (() -> Unit)?, previous: (() -> Unit)?) {}

    /** With [on], only the sound is fetched and played, to save data and battery, as in on-the-go mode; off, the picture comes back. */
    fun setSoundOnly(on: Boolean) {}

    /** How what plays now is played: where it was found, its formats, the buffer and the connection. Null when nothing plays. */
    fun stats(): PlaybackStats? = null

    /** Tells the player what [id] is called, for where it is shown outside the app, such as a TV or speaker. */
    fun about(id: String, title: String, channel: String?) {}

    /** The videos queued after the one playing, for a player that keeps its own queue, such as a TV's. */
    fun setQueue(ids: List<String>) {}

    /** Repeats the video when it ends. */
    fun setLooping(loop: Boolean)

    /** Stops and lets go of the video, as when the player is closed. */
    fun stop()

    /** Finds [id]'s streams ahead of time, so it starts at once when it is played, as the next short video does. */
    fun prefetch(id: String) {}

    /**
     * Finds [id]'s streams and fetches their first seconds ahead of time, so it starts
     * playing the moment it is shown: for the next short videos and what autoplay starts next.
     */
    fun preload(id: String) = prefetch(id)

    /**
     * Gets [id] ready in a player of its own while another plays, its first picture drawn and its start
     * fetched, so that playing it starts the moment it is asked for: the next short video. Null lets it
     * go. Where a platform can't, it fetches the start ahead as [preload] does.
     */
    fun ready(id: String?) {
        if (id != null) preload(id)
    }

    /** The moving picture of what is loaded. [fill] crops it to fill the space, for short videos. */
    @Composable
    fun Picture(modifier: Modifier, fill: Boolean)

    /**
     * As [Picture], for a picture cut to a shape, such as the round popup player: drawn so the
     * shape can cut it, where a platform's quickest way to draw video can't be cut.
     */
    @Composable
    fun ShapedPicture(modifier: Modifier, fill: Boolean) = Picture(modifier, fill)

    /**
     * The moving picture of [id] wherever it is held: playing, or got [ready] with its first picture
     * drawn. [cover] shows until there is a picture, and whenever no player holds [id]. One per short
     * video, so the video got ready is already showing on its page when it is swiped to.
     */
    @Composable
    fun PictureOf(id: String, modifier: Modifier, fill: Boolean, cover: @Composable () -> Unit) {
        cover()
    }
}

/** A player for platforms that can't play yet, such as the desktop app for now. */
object NoPlayback : Playback {
    private val idle = MutableStateFlow(PlayerState(problem = "Playing videos here comes in a later step."))
    override val state: StateFlow<PlayerState> = idle.asStateFlow()

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        idle.value = idle.value.copy(id = id)
    }

    override fun toggle() = Unit
    override fun play() = Unit
    override fun pause() = Unit
    override fun setSpeed(speed: Float) = Unit
    override fun setMuted(muted: Boolean) = Unit
    override fun setQuality(height: Int?) = Unit
    override fun setLooping(loop: Boolean) = Unit
    override fun stop() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun retry() = Unit

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        Box(modifier, contentAlignment = Alignment.Center) { Text(idle.value.problem.orEmpty(), textAlign = TextAlign.Center) }
    }
}
