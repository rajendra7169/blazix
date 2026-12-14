package com.blazify.video.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blazify.video.core.cast.CastConnection
import com.blazify.video.core.cast.CastLink
import com.blazify.video.core.cast.CastVideo
import com.blazify.video.core.cast.Casting
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The player the video's page uses: the phone's own, or, while a TV or speaker is connected, that
 * device. Play, pause, seeking and loudness then go there, and the state comes from what it says,
 * so every control in the app works the same either way. Connecting moves what plays on the phone
 * over, from where it was; letting go brings it back to the phone, from where the TV was.
 * Previews in feeds and Shorts keep using the phone's player.
 */
@OptIn(ExperimentalTime::class)
class CastPlayback(
    /** The phone's own player. */
    val local: Playback,
    val casting: Casting,
    scope: CoroutineScope,
    /** Whether the person wants something to play on by itself when the queue runs out. */
    private val autoplay: () -> Boolean,
) : Playback {

    private val merged = MutableStateFlow(local.state.value)
    override val state: StateFlow<PlayerState> = merged.asStateFlow()

    private class About(val title: String, val channel: String?)

    private val about = mutableMapOf<String, About>()
    private var queue: List<String> = emptyList()

    /** The connection as last seen, to notice it starting and ending. */
    private var seen: CastConnection? = null

    /** The last video the phone asked the TV to play, and when, so an older video the TV still reports isn't taken for it. */
    private var asked: Pair<String, Long>? = null

    init {
        scope.launch { local.state.collect { refresh() } }
        scope.launch {
            casting.connection.collect { now ->
                changed(seen, now)
                seen = now
                refresh()
            }
        }
        // The TV only says where it is when something changes, so the position counts on here between; only while
        // one is connected, so the phone isn't woken twice a second for nothing the rest of the time.
        scope.launch {
            casting.connection.map { it != null && it.link != CastLink.Gone }.distinctUntilChanged().collectLatest { up ->
                while (up) {
                    delay(TICK_MS)
                    if (onTv() != null) refresh()
                }
            }
        }
    }

    /** The connection while one is up and usable, or null while videos play on the phone. */
    private fun onTv(): CastConnection? = casting.connection.value?.takeIf { it.link != CastLink.Gone }

    private fun changed(before: CastConnection?, now: CastConnection?) {
        val wasUp = before != null && before.link != CastLink.Gone && before.link != CastLink.Connecting
        val isUp = now != null && now.link != CastLink.Gone && now.link != CastLink.Connecting
        if (!wasUp && isUp) {
            // Just connected: what played on the phone goes on from where it was.
            casting.setAutoplay(autoplay())
            val playing = local.state.value
            val id = playing.id ?: return
            local.pause()
            send(id, playing.positionMs / 1000)
            local.stop()
        }
        if (wasUp && !isUp) {
            // Let go, or lost: the phone takes over from where the TV was, paused.
            val there = before!!.state
            val id = there.videoId ?: return
            val at = there.positionAt(nowMs())
            local.load(id, at / 1000, loop = false)
            local.seekTo(at)
            local.pause()
            if (now?.link == CastLink.Gone) casting.disconnect(stopPlaying = false)
        }
    }

    private fun refresh() {
        val tv = onTv()
        if (tv == null) {
            merged.value = local.state.value
            return
        }
        val there = tv.state
        val id = asked?.takeIf { (wanted, at) -> there.videoId != wanted && nowMs() - at < ASK_SETTLE_MS }?.first ?: there.videoId
        val words = id?.let { about[it] }
        merged.value = PlayerState(
            id = id,
            title = words?.title,
            channelName = words?.channel,
            playing = there.playing,
            loading = tv.link != CastLink.Connected || there.loading,
            positionMs = there.positionAt(nowMs()),
            durationMs = there.durationMs,
            bufferedMs = there.bufferedMs,
            problem = tv.problem,
            ended = there.ended,
            speed = there.speed,
            muted = there.muted,
            castTo = tv.target.name,
        )
    }

    private fun send(id: String, startSeconds: Long) {
        asked = id to nowMs()
        val words = about[id]
        casting.play(CastVideo(id, words?.title.orEmpty(), words?.channel, "https://i.ytimg.com/vi/$id/hqdefault.jpg"), startSeconds, queue)
    }

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        val tv = onTv() ?: return local.load(id, startSeconds, loop)
        // A video the TV already plays, as when the phone follows the TV to it, carries on as it is.
        if (tv.state.videoId == id) return
        send(id, startSeconds)
        refresh()
    }

    override fun about(id: String, title: String, channel: String?) {
        if (title.isNotBlank()) about[id] = About(title, channel)
        local.about(id, title, channel)
    }

    override fun setQueue(ids: List<String>) {
        val added = ids.filter { it !in queue }
        val before = queue
        queue = ids
        // A video added to the end of the queue while a TV plays goes to the TV's queue too.
        if (onTv() != null && before.isNotEmpty() && ids.take(before.size) == before) added.forEach(casting::addToQueue)
        local.setQueue(ids)
    }

    override fun toggle() = if (onTv() != null) (if (merged.value.playing) pause() else play()) else local.toggle()

    override fun play() = onTv()?.let { casting.resume() } ?: local.play()

    override fun pause() = onTv()?.let { casting.pause() } ?: local.pause()

    override fun seekTo(positionMs: Long) = onTv()?.let { casting.seekTo(positionMs); refresh() } ?: local.seekTo(positionMs)

    override fun goLive() {
        if (onTv() == null) local.goLive()
    }

    override fun retry() {
        val tv = onTv() ?: return local.retry()
        tv.state.videoId?.let { send(it, tv.state.positionMs / 1000) }
    }

    override fun setSpeed(speed: Float) = onTv()?.let { casting.setSpeed(speed) } ?: local.setSpeed(speed)

    override fun setMuted(muted: Boolean) = onTv()?.let { casting.setMuted(muted) } ?: local.setMuted(muted)

    override fun setFade(level: Float) = local.setFade(level)

    override fun setQuality(height: Int?) = local.setQuality(height)

    override fun setAudioTrack(id: String?) = local.setAudioTrack(id)

    override fun setSkips(next: (() -> Unit)?, previous: (() -> Unit)?) = local.setSkips(next, previous)

    override fun setSoundOnly(on: Boolean) = local.setSoundOnly(on)

    override fun stats(): PlaybackStats? = if (onTv() != null) null else local.stats()

    override fun setLooping(loop: Boolean) = local.setLooping(loop)

    override fun stop() = onTv()?.let { casting.stopVideo() } ?: local.stop()

    override fun prefetch(id: String) = local.prefetch(id)

    override fun preload(id: String) = local.preload(id)

    override fun ready(id: String?) = local.ready(id)

    override val canShiftPitch: Boolean get() = local.canShiftPitch

    // A TV plays on at its own pace, so frames are stepped only on this device.
    override val canStepFrames: Boolean get() = casting.connection.value?.takeIf { it.link != CastLink.Gone } == null && local.canStepFrames

    override fun stepFrame(forward: Boolean) = local.stepFrame(forward)

    override fun linkForOtherApps(): String? = local.linkForOtherApps()

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        val now by casting.connection.collectAsState()
        val tv = now?.takeIf { it.link != CastLink.Gone }
        if (tv == null) local.Picture(modifier, fill) else PlayingThere(tv, merged.value.id, modifier)
    }

    @Composable
    override fun ShapedPicture(modifier: Modifier, fill: Boolean) {
        val now by casting.connection.collectAsState()
        val tv = now?.takeIf { it.link != CastLink.Gone }
        if (tv == null) local.ShapedPicture(modifier, fill) else PlayingThere(tv, merged.value.id, modifier)
    }

    @Composable
    override fun PictureOf(id: String, modifier: Modifier, fill: Boolean, cover: @Composable () -> Unit) = local.PictureOf(id, modifier, fill, cover)

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    private companion object {
        const val TICK_MS = 500L
        const val ASK_SETTLE_MS = 8_000L
    }
}

/** What the video's place shows while it plays on a TV or speaker: its picture, dimmed, and where it plays. */
@Composable
private fun PlayingThere(tv: CastConnection, id: String?, modifier: Modifier) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (id != null) Thumbnail("https://i.ytimg.com/vi/$id/hqdefault.jpg", Modifier.fillMaxSize(), shape = androidx.compose.ui.graphics.RectangleShape)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            Icon(if (tv.target.speaker) BlazixIcons.Speaker else BlazixIcons.Cast, null, tint = Blazix.colors.accent, modifier = Modifier.size(34.dp))
            Text(
                when (tv.link) {
                    CastLink.Connecting -> "Connecting to ${tv.target.name}…"
                    CastLink.Reconnecting -> "Reconnecting to ${tv.target.name}…"
                    else -> "Playing on ${tv.target.name}"
                },
                style = Blazix.type.label.copy(color = Color.White),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The phone's own player, for what never goes to a TV: previews in feeds, Shorts and fetching ahead. */
val Playback.onThisDevice: Playback get() = (this as? CastPlayback)?.local ?: this
