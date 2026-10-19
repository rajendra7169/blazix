package com.blazify.video.core.cast

import kotlinx.coroutines.flow.StateFlow

/** What the TV or speaker is playing, as it last said. */
data class CastState(
    /** The video playing there, or null when nothing is. */
    val videoId: String? = null,
    /** True while it plays or is about to: starting and buffering count. */
    val playing: Boolean = false,
    /** True while it is finding or fetching the video. */
    val loading: Boolean = false,
    /** True once the video played to its end with nothing after it. */
    val ended: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    /** When it said [positionMs], in milliseconds since 1970, to count on from while it plays. */
    val saidAtMs: Long = 0,
    /** The loudness there, 0 to 100. */
    val volume: Int = 100,
    val muted: Boolean = false,
    val speed: Float = 1f,
    /** The videos lined up there, the one playing first. */
    val queue: List<String> = emptyList(),
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Whether the TV picks something to play when its queue runs out. */
    val autoplay: Boolean = true,
) {
    /** Where it is at [nowMs], counting on from where it last said while it plays. */
    fun positionAt(nowMs: Long): Long {
        if (!playing || loading || saidAtMs == 0L) return positionMs
        val moved = positionMs + ((nowMs - saidAtMs).coerceAtLeast(0) * speed).toLong()
        return if (durationMs > 0) moved.coerceAtMost(durationMs) else moved
    }
}

/** How the link to the TV or speaker is. */
enum class CastLink { Connecting, Connected, Reconnecting, Gone }

/** What a TV or speaker shows of the video sent to it. */
data class CastVideo(
    val id: String,
    val title: String,
    val channel: String?,
    /** A picture of it, as a link. */
    val artwork: String?,
)

/** Something videos play on instead of the phone, as [Casting] drives it. */
internal interface CastRemote {
    val state: StateFlow<CastState>
    val link: StateFlow<CastLink>

    /** Connects; false when it can't be reached. */
    suspend fun open(): Boolean

    /** Plays [video] there from [startSeconds], with [queue] lined up after it where it keeps a queue. */
    fun play(video: CastVideo, startSeconds: Long, queue: List<String>)

    fun resume()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Sets the loudness there, 0 to 100. */
    fun setVolume(level: Int)

    fun setMuted(muted: Boolean)

    fun setSpeed(speed: Float)

    fun setAutoplay(on: Boolean)

    fun addToQueue(videoId: String)

    /** Stops the video there, staying connected. */
    fun stopVideo()

    /** Lets go of the link; with [stopPlaying], what plays there stops too. */
    fun close(stopPlaying: Boolean)
}
