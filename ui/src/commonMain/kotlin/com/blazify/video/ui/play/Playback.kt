package com.blazify.video.ui.play

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
)

/**
 * The one player each platform gives the screens. The screens are shared and
 * draw the controls themselves; the platform only finds the streams, plays
 * them and shows the moving picture. There is one player for the whole app, so
 * opening a video anywhere stops the one before it.
 */
interface Playback {
    val state: StateFlow<PlayerState>

    /** Plays [id] from [startSeconds]. Loading the video already loaded keeps it playing. [loop] repeats it, for short videos. */
    fun load(id: String, startSeconds: Long, loop: Boolean)

    fun toggle()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Tries the video that failed again. */
    fun retry()

    /** The moving picture of what is loaded. [fill] crops it to fill the space, for short videos. */
    @Composable
    fun Picture(modifier: Modifier, fill: Boolean)
}

/** A player for platforms that can't play yet, such as the desktop app for now. */
object NoPlayback : Playback {
    private val idle = MutableStateFlow(PlayerState(problem = "Playing videos here comes in a later step."))
    override val state: StateFlow<PlayerState> = idle.asStateFlow()

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        idle.value = idle.value.copy(id = id)
    }

    override fun toggle() = Unit
    override fun pause() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun retry() = Unit

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        Box(modifier, contentAlignment = Alignment.Center) { Text(idle.value.problem.orEmpty(), textAlign = TextAlign.Center) }
    }
}
