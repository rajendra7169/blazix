package com.blazify.video

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import com.blazify.video.core.Engine
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.play.PlayerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Android player behind the shared screens: the engine finds the streams,
 * ExoPlayer plays them, and the state is read out a few times a second for the
 * screens' own controls. One player for the whole app.
 */
@OptIn(UnstableApi::class)
class ExoPlayback(context: Context, private val engine: Engine) : Playback {

    private val player = ExoPlayer.Builder(context).build()
    private val scope = MainScope()
    private val wish by lazy { PlaybackWish(videoCodecs = deviceVideoCodecs(), decodeLimits = deviceDecodeLimits()) }
    private val current = MutableStateFlow(PlayerState())
    private var finding: Job? = null
    private var asked: Ask? = null

    private data class Ask(val id: String, val startSeconds: Long, val loop: Boolean)

    override val state: StateFlow<PlayerState> = current.asStateFlow()

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                current.update { it.copy(problem = "This video stopped playing.", playing = false, loading = false) }
            }
        })
        scope.launch {
            while (isActive) {
                readPlayer()
                delay(TICK_MS)
            }
        }
    }

    private fun readPlayer() {
        val now = current.value
        if (now.id == null || now.problem != null) return
        current.value = now.copy(
            playing = player.isPlaying,
            loading = finding?.isActive == true || player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: now.durationMs,
            bufferedMs = player.bufferedPosition.coerceAtLeast(0),
        )
    }

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val now = current.value
        if (now.id == id && now.problem == null) {
            player.play()
            return
        }
        asked = Ask(id, startSeconds, loop)
        finding?.cancel()
        player.stop()
        player.clearMediaItems()
        current.value = PlayerState(id = id, loading = true)
        finding = scope.launch {
            // Finding the streams can mean solving the service's challenge, which is real work: off the main thread.
            when (val resolution = withContext(Dispatchers.Default) { engine.resolve(id, wish) }) {
                is Resolution.Playable -> {
                    current.update {
                        it.copy(title = resolution.info.title, channelName = resolution.info.channelName, durationMs = resolution.info.lengthSeconds * 1000)
                    }
                    player.play(resolution)
                    if (startSeconds > 0) player.seekTo(startSeconds * 1000)
                }
                is Resolution.Refused -> current.update { it.copy(problem = resolution.reason, loading = false) }
                else -> current.update { it.copy(problem = "This video can't be played right now.", loading = false) }
            }
        }
    }

    override fun toggle() {
        when {
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            else -> player.play()
        }
        readPlayer()
    }

    override fun pause() {
        player.pause()
        readPlayer()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
        readPlayer()
    }

    override fun retry() {
        val again = asked ?: return
        current.value = PlayerState()
        load(again.id, again.startSeconds, again.loop)
    }

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        ContentFrame(player = player, modifier = modifier, contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
    }

    fun release() {
        scope.cancel()
        player.release()
    }

    private companion object {
        const val TICK_MS = 250L
    }
}
