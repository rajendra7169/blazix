package com.blazify.video

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamLink

/** Builds the player for a resolved video: separate video and audio streams are played as one. */
@OptIn(UnstableApi::class)
fun ExoPlayer.play(resolution: Resolution.Playable) {
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent(resolution.userAgent)
        .setAllowCrossProtocolRedirects(true)
    val progressive = ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(http))

    fun source(stream: Stream): MediaSource =
        progressive.createMediaSource(MediaItem.fromUri((stream.link as StreamLink.Plain).url))

    val source = when (val choice = resolution.choice) {
        is FormatChoice.Separate -> MergingMediaSource(source(choice.video), source(choice.audio))
        is FormatChoice.Combined -> source(choice.stream)
        is FormatChoice.AudioOnly -> source(choice.audio)
    }
    setMediaSource(source)
    prepare()
    playWhenReady = true
}

fun testPlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context).build()

/** Counts frames the decoder had to drop because it fell behind. */
@OptIn(UnstableApi::class)
class DroppedFrames : AnalyticsListener {
    var count = 0
        private set

    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        count += droppedFrames
    }
}
