package com.blazify.video

import android.media.MediaCodecList
import android.os.Build
import com.blazify.video.core.video.DecodeLimit
import com.blazify.video.core.video.VideoCodec

/**
 * The video codecs this phone decodes in hardware, best compression first.
 * Software decoding of 4K drains the battery and drops frames, so a codec only
 * counts when a hardware decoder exists for it. Every phone has H.264.
 */
fun deviceVideoCodecs(): List<VideoCodec> {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }

    fun hardware(mime: String) = decoders.any { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || info.isHardwareAccelerated)
    }

    return buildList {
        if (hardware("video/av01")) add(VideoCodec.AV1)
        if (hardware("video/x-vnd.on2.vp9")) add(VideoCodec.VP9)
        add(VideoCodec.H264)
    }
}

private val MIME = mapOf(
    VideoCodec.AV1 to "video/av01",
    VideoCodec.VP9 to "video/x-vnd.on2.vp9",
    VideoCodec.H264 to "video/avc",
)

/** The service's standard picture sizes, tallest first, as width to height. */
private val SIZES = listOf(
    7680 to 4320, 3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720,
    854 to 480, 640 to 360, 426 to 240, 256 to 144,
)

/**
 * The tallest picture each hardware decoder handles at 30 and at 60 frames a
 * second, as the decoder itself reports it. A phone that can open a 4K stream
 * may still not keep up with it, and then playback falls behind real time.
 */
fun deviceDecodeLimits(): Map<VideoCodec, DecodeLimit> {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    return MIME.mapNotNull { (codec, mime) ->
        val capabilities = decoders
            .filter { info ->
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || info.isHardwareAccelerated)
            }
            .mapNotNull { runCatching { it.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() }
        if (capabilities.isEmpty()) return@mapNotNull null

        fun tallest(fps: Double) = SIZES.firstOrNull { (width, height) ->
            capabilities.any { runCatching { it.areSizeAndRateSupported(width, height, fps) }.getOrDefault(false) }
        }?.second ?: 0

        codec to DecodeLimit(maxHeight = tallest(30.0), maxHeightAtHighFrameRate = tallest(60.0))
    }.toMap()
}
