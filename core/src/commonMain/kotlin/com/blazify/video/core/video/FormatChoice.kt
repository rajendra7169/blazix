package com.blazify.video.core.video

/** The codec families a device may be able to decode, best compression first. */
enum class VideoCodec { AV1, VP9, H264 }

enum class AudioCodec { OPUS, AAC }

/**
 * The sharpest picture, by its shorter side, a device's decoder handles smoothly for
 * one codec: at an ordinary frame rate, and at 60 frames a second, which takes about
 * twice the work.
 */
data class DecodeLimit(val maxHeight: Int, val maxHeightAtHighFrameRate: Int)

/** What the device can play and what the person asked for. */
data class PlaybackWish(
    /** The sharpest picture wanted, by its shorter side, such as 1080. Null means the best there is. */
    val maxHeight: Int? = null,
    /** The codecs this device decodes in hardware, in the order it prefers them. */
    val videoCodecs: List<VideoCodec> = listOf(VideoCodec.VP9, VideoCodec.H264),
    val audioCodecs: List<AudioCodec> = listOf(AudioCodec.OPUS, AudioCodec.AAC),
    /**
     * Plays HDR versions where there are any this device can show: the HDR picture of a quality is
     * then chosen over the ordinary one. Which codecs that covers is [hdrCodecs].
     */
    val allowHdr: Boolean = false,
    /** Wants the quieter-range audio version when there is one. */
    val preferDrc: Boolean = false,
    /** An audio track id to prefer, such as an original language; otherwise the default track. */
    val audioTrackId: String? = null,
    /**
     * With no track asked for, plays the video in the language it was made in rather
     * than a dubbed track, even when the service would pick the dub by default.
     */
    val originalAudio: Boolean = true,
    /** What the decoder handles per codec. A codec missing here has no known limit. */
    val decodeLimits: Map<VideoCodec, DecodeLimit> = emptyMap(),
    /**
     * The codecs whose HDR versions this device decodes in hardware, when its screen shows HDR too;
     * empty where it can't, so HDR is never chosen however [allowHdr] is set.
     */
    val hdrCodecs: List<VideoCodec> = emptyList(),
)

/** Whether [stream], in [codec], may play for this wish: an ordinary picture always, an HDR one only where it shows. */
private fun PlaybackWish.shows(stream: Stream, codec: VideoCodec): Boolean = !stream.isHdr || (allowHdr && codec in hdrCodecs)

private fun PlaybackWish.decodes(stream: Stream, codec: VideoCodec): Boolean {
    val limit = decodeLimits[codec] ?: return true
    val quality = stream.quality ?: return true
    return quality <= if ((stream.fps ?: 30) > 30) limit.maxHeightAtHighFrameRate else limit.maxHeight
}

/**
 * True for audio in the language the video was made in, when the video also has
 * dubbed tracks: the service names that track "original" and tags its links so.
 */
val Stream.isOriginalAudio: Boolean
    get() {
        if (audioTrack == null) return false
        if (audioTrack.name?.contains("original", ignoreCase = true) == true) return true
        val url = when (val link = link) {
            is StreamLink.Plain -> link.url
            is StreamLink.Scrambled -> link.url
            StreamLink.None -> return false
        }
        return "acont%3Doriginal" in url || "acont=original" in url
    }

/**
 * How sharp a stream's picture is, by its shorter side, the way qualities are named:
 * an upright 1080 by 1920 video is 1080p, the same as a wide 1920 by 1080 one.
 */
val Stream.quality: Int? get() = height?.let { tall -> width?.let { minOf(it, tall) } ?: tall }

/**
 * The sharpest quality worth playing on a screen whose shorter side is [pixels]: the
 * first standard one that fills it. Anything sharper only costs data and start-up time.
 */
fun qualityForScreen(pixels: Int): Int = SCREEN_QUALITIES.firstOrNull { it >= pixels } ?: SCREEN_QUALITIES.last()

private val SCREEN_QUALITIES = listOf(360, 480, 720, 1080, 1440, 2160)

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
        .filter { wish.maxHeight == null || (it.quality ?: 0) <= wish.maxHeight }
        .mapNotNull { stream -> videoCodecOf(stream.codecs)?.let { stream to it } }
        .filter { (_, codec) -> codec in wish.videoCodecs }
        .filter { (stream, codec) -> wish.shows(stream, codec) }
        .filter { (stream, codec) -> wish.decodes(stream, codec) }
        .sortedWith(
            compareByDescending<Pair<Stream, VideoCodec>> { (stream, _) -> stream.quality ?: 0 }
                // Only HDR this device shows is left by now, and where a quality has it, it wins.
                .thenByDescending { (stream, _) -> stream.isHdr }
                .thenBy { (_, codec) -> wish.videoCodecs.indexOf(codec) }
                .thenByDescending { (stream, _) -> stream.fps ?: 0 }
                .thenByDescending { (stream, _) -> stream.bitrate ?: 0 },
        )
        .firstOrNull()?.first

    if (video != null && audio != null) return FormatChoice.Separate(video, audio)

    return usable
        .filter { it.kind == StreamKind.VIDEO_WITH_AUDIO }
        .filter { wish.maxHeight == null || (it.quality ?: 0) <= wish.maxHeight }
        .maxByOrNull { it.quality ?: 0 }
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
        ?: audio.filter { (stream, _) -> wish.originalAudio && stream.isOriginalAudio }.takeIf { it.isNotEmpty() }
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
 * The qualities [streams] can play at on this device, best first, for the
 * quality menu. A quality is offered only when asking for it really gives a
 * video that sharp.
 */
fun qualitiesFor(streams: List<Stream>, wish: PlaybackWish): List<Int> =
    streams.filter { it.kind != StreamKind.AUDIO }.mapNotNull { it.quality }.distinct().sortedDescending().filter { quality ->
        chooseFormats(streams, wish.copy(maxHeight = quality))?.quality == quality
    }

/**
 * What the quality menu calls a picture [height] tall: "1080p", with its frame rate past 30, as "1080p60",
 * and HDR, as "2160p60 HDR".
 */
fun qualityLabel(height: Int, fps: Int, hdr: Boolean): String =
    "${height}p${if (fps > 30) fps.toString() else ""}${if (hdr) " HDR" else ""}"

/**
 * The menu's names for the qualities [streams] play at for [wish] that say more than their height, by
 * height: a high frame rate, such as 1080 to "1080p60", or HDR, such as 2160 to "2160p60 HDR". The others
 * go by their plain height. (Named when only HDR was named.)
 */
fun hdrLabelsFor(streams: List<Stream>, wish: PlaybackWish): Map<Int, String> =
    allQualitiesFor(streams, wish).mapNotNull { height ->
        val video = when (val choice = chooseFormats(streams, wish.anySize().copy(maxHeight = height))) {
            is FormatChoice.Separate -> choice.video
            is FormatChoice.Combined -> choice.stream
            else -> null
        }
        video?.takeIf { it.quality == height && (it.isHdr || (it.fps ?: 30) > 30) }?.let { height to qualityLabel(height, it.fps ?: 30, it.isHdr) }
    }.toMap()

/** Whether what this plays is an HDR picture. */
val FormatChoice.isHdr: Boolean get() = (this as? FormatChoice.Separate)?.video?.isHdr == true

/** The quality of what this plays, or null for sound alone. */
val FormatChoice.quality: Int?
    get() = when (this) {
        is FormatChoice.Separate -> video.quality
        is FormatChoice.Combined -> stream.quality
        is FormatChoice.AudioOnly -> null
    }

/**
 * This wish without the decoder's own limits on size and frame rate, as when the person asks for a quality
 * themselves: the service's app offers every quality a phone's codecs can open, even ones its decoder says
 * it may not keep up with, and so does this. Auto keeps to the limits.
 */
fun PlaybackWish.anySize(): PlaybackWish = copy(decodeLimits = emptyMap())

/**
 * Every quality [streams] come in that this device's codecs can open, best first, for the quality menu:
 * [qualitiesFor] without the decoder's limits.
 */
fun allQualitiesFor(streams: List<Stream>, wish: PlaybackWish): List<Int> = qualitiesFor(streams, wish.anySize())

/** The best quality this device plays smoothly, by its decoder's own word; null when there is none. */
fun smoothestFor(streams: List<Stream>, wish: PlaybackWish): Int? = qualitiesFor(streams, wish).firstOrNull()

/** This wish no taller than [height]; 0 leaves it as it is. For apps that can't pass a missing number. */
fun PlaybackWish.capped(height: Int): PlaybackWish = if (height > 0) copy(maxHeight = height) else this

/** This wish with the original-language preference set, for apps that can't call copy with names. */
fun PlaybackWish.preferringOriginal(on: Boolean): PlaybackWish = copy(originalAudio = on)
