package com.blazify.video.core.video

import com.blazify.video.core.VideoId

/** Everything one player request tells us about a video. */
data class VideoInfo(
    val id: VideoId,
    val title: String,
    val channelId: String?,
    val channelName: String?,
    val description: String,
    val lengthSeconds: Long,
    val viewCount: Long?,
    val isLive: Boolean,
    val thumbnails: List<Image>,
    val playability: Playability,
    val streams: List<Stream>,
    val hlsManifestUrl: String?,
    val dashManifestUrl: String?,
    /** Set when the service offers only its own adaptive protocol and no plain links. */
    val adaptiveProtocolUrl: String?,
    /** How long the stream links stay valid, counted from when the answer arrived. */
    val linksValidForSeconds: Long?,
    /** How loud the video is compared to the service's target, for volume levelling. */
    val loudnessDb: Double?,
)

data class Image(val url: String, val width: Int?, val height: Int?)

sealed interface Playability {
    data object Playable : Playability

    /** The service won't play it here: [status] is its code, [reason] what it says to people. */
    data class Refused(val status: String, val reason: String?) : Playability
}

enum class StreamKind { VIDEO, AUDIO, VIDEO_WITH_AUDIO }

/** One format a video comes in. */
data class Stream(
    val itag: Int,
    val kind: StreamKind,
    /** The container, such as `mp4` or `webm`. */
    val container: String,
    val codecs: List<String>,
    val mimeType: String,
    val bitrate: Int?,
    val width: Int?,
    val height: Int?,
    val fps: Int?,
    val sizeBytes: Long?,
    val durationMs: Long?,
    val audioSampleRate: Int?,
    val audioChannels: Int?,
    val audioTrack: AudioTrackInfo?,
    val isHdr: Boolean,
    /** A version with a compressed loudness range, for quiet surroundings. */
    val isDrc: Boolean,
    val link: StreamLink,
)

data class AudioTrackInfo(val id: String?, val name: String?, val isDefault: Boolean)

sealed interface StreamLink {
    /** Ready to use, apart from the throttling challenge some links carry. */
    data class Plain(val url: String) : StreamLink

    /** The link only works once [signature] is unscrambled by the player script and added as [parameter]. */
    data class Scrambled(val url: String, val signature: String, val parameter: String) : StreamLink

    /** No link at all: the format is only reachable through the adaptive protocol. */
    data object None : StreamLink
}
