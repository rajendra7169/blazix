package com.blazify.video.core.video

/** The codec families a device may be able to decode, best compression first. */
enum class VideoCodec { AV1, VP9, H264 }

enum class AudioCodec { OPUS, AAC }

/**
 * The tallest picture a device's decoder handles smoothly for one codec: at an
 * ordinary frame rate, and at 60 frames a second, which takes about twice the work.
 */
data class DecodeLimit(val maxHeight: Int, val maxHeightAtHighFrameRate: Int)

/** What the device can play and what the person asked for. */
data class PlaybackWish(
    /** The tallest picture wanted, such as 1080. Null means the best there is. */
    val maxHeight: Int? = null,
    /** The codecs this device decodes in hardware, in the order it prefers them. */
    val videoCodecs: List<VideoCodec> = listOf(VideoCodec.VP9, VideoCodec.H264),
    val audioCodecs: List<AudioCodec> = listOf(AudioCodec.OPUS, AudioCodec.AAC),
    val allowHdr: Boolean = false,
    /** Wants the quieter-range audio version when there is one. */
    val preferDrc: Boolean = false,
    /** An audio track id to prefer, such as an original language; otherwise the default track. */
    val audioTrackId: String? = null,
    /** What the decoder handles per codec. A codec missing here has no known limit. */
    val decodeLimits: Map<VideoCodec, DecodeLimit> = emptyMap(),
)

private fun PlaybackWish.decodes(stream: Stream, codec: VideoCodec): Boolean {
    val limit = decodeLimits[codec] ?: return true
    val height = stream.height ?: return true
    return height <= if ((stream.fps ?: 30) > 30) limit.maxHeightAtHighFrameRate else limit.maxHeight
}

/** The video and audio streams to play together, or one stream that has both. */
sealed interface FormatChoice {
    data class Separate(val video: Stream, val audio: Stream) : FormatChoice

    data class Combined(val stream: Stream) : FormatChoice

    data class AudioOnly(val audio: Stream) : FormatChoice
}

internal fun videoCodecOf(codecs: List<String>): VideoCodec? {
    val codec = codecs.firstOrNull()?.lowercase() ?: return null
    return when {
        codec.startsWith("av01") -> VideoCodec.AV1
        codec.startsWith("vp9") || codec.startsWith("vp09") -> VideoCodec.VP9
        codec.startsWith("avc1") -> VideoCodec.H264
        else -> null
    }
}

internal fun audioCodecOf(codecs: List<String>): AudioCodec? {
    val codec = codecs.firstOrNull()?.lowercase() ?: return null
    return when {
        codec == "opus" -> AudioCodec.OPUS
        codec.startsWith("mp4a") -> AudioCodec.AAC
        else -> null
    }
}

/**
 * The best way to play [streams] for [wish].
 *
 * Video: the tallest picture within the limit, then the most preferred codec,
 * then the highest frame rate, then the bitrate. Audio: the preferred track,
 * then the codec, then the bitrate. Only streams with a link are considered.
 * When no separate pair fits, a stream with both is used. Null when nothing can
 * play here.
 */
fun chooseFormats(streams: List<Stream>, wish: PlaybackWish, audioOnly: Boolean = false): FormatChoice? {
    val usable = streams.filter { it.link != StreamLink.None }
    val audio = bestAudio(usable, wish)
    if (audioOnly) return audio?.let(FormatChoice::AudioOnly)

    val video = usable
        .filter { it.kind == StreamKind.VIDEO }
        .filter { wish.maxHeight == null || (it.height ?: 0) <= wish.maxHeight }
        .filter { wish.allowHdr || !it.isHdr }
        .mapNotNull { stream -> videoCodecOf(stream.codecs)?.let { stream to it } }
        .filter { (_, codec) -> codec in wish.videoCodecs }
        .filter { (stream, codec) -> wish.decodes(stream, codec) }
        .sortedWith(
            compareByDescending<Pair<Stream, VideoCodec>> { (stream, _) -> stream.height ?: 0 }
                .thenBy { (_, codec) -> wish.videoCodecs.indexOf(codec) }
                .thenByDescending { (stream, _) -> stream.fps ?: 0 }
                .thenByDescending { (stream, _) -> stream.bitrate ?: 0 },
        )
        .firstOrNull()?.first

    if (video != null && audio != null) return FormatChoice.Separate(video, audio)

    return usable
        .filter { it.kind == StreamKind.VIDEO_WITH_AUDIO }
        .filter { wish.maxHeight == null || (it.height ?: 0) <= wish.maxHeight }
        .maxByOrNull { it.height ?: 0 }
        ?.let(FormatChoice::Combined)
}

private fun bestAudio(streams: List<Stream>, wish: PlaybackWish): Stream? {
    val audio = streams
        .filter { it.kind == StreamKind.AUDIO }
        .mapNotNull { stream -> audioCodecOf(stream.codecs)?.let { stream to it } }
        .filter { (_, codec) -> codec in wish.audioCodecs }
    if (audio.isEmpty()) return null

    val track = wish.audioTrackId?.let { id -> audio.filter { (stream, _) -> stream.audioTrack?.id == id } }
        ?.takeIf { it.isNotEmpty() }
        ?: audio.filter { (stream, _) -> stream.audioTrack?.isDefault != false }.ifEmpty { audio }

    return track
        .sortedWith(
            compareBy<Pair<Stream, AudioCodec>> { (stream, _) -> if (stream.isDrc == wish.preferDrc) 0 else 1 }
                .thenBy { (_, codec) -> wish.audioCodecs.indexOf(codec) }
                .thenByDescending { (stream, _) -> stream.bitrate ?: 0 },
        )
        .first().first
}

/**
 * The heights [streams] can play at on this device, best first, for the
 * quality menu. A height is offered only when asking for it really gives a
 * video that tall.
 */
fun qualitiesFor(streams: List<Stream>, wish: PlaybackWish): List<Int> =
    streams.filter { it.kind != StreamKind.AUDIO }.mapNotNull { it.height }.distinct().sortedDescending().filter { height ->
        when (val choice = chooseFormats(streams, wish.copy(maxHeight = height))) {
            is FormatChoice.Separate -> choice.video.height == height
            is FormatChoice.Combined -> choice.stream.height == height
            else -> false
        }
    }

/** This wish no taller than [height]; 0 leaves it as it is. For apps that can't pass a missing number. */
fun PlaybackWish.capped(height: Int): PlaybackWish = if (height > 0) copy(maxHeight = height) else this
