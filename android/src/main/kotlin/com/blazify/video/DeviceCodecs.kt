package com.blazify.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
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

/**
 * The codecs whose HDR versions this phone decodes in hardware, when its screen shows HDR too. The service
 * sends HDR as HDR10 in VP9 profile 2 and in AV1 Main 10; a phone whose decoder only reads the ordinary
 * profile is never handed one. Empty when the screen can't show HDR, as most can't, so HDR videos play
 * their ordinary version there, as before.
 */
fun deviceHdrCodecs(context: Context): List<VideoCodec> {
    if (!screenShowsHdr(context)) return emptyList()
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }

    fun decodes(mime: String, profiles: Set<Int>) = decoders.any { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || info.isHardwareAccelerated) &&
            runCatching { info.getCapabilitiesForType(mime).profileLevels.any { it.profile in profiles } }.getOrDefault(false)
    }

    return buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            decodes("video/av01", setOf(CodecProfileLevel.AV1ProfileMain10HDR10, CodecProfileLevel.AV1ProfileMain10HDR10Plus))
        ) {
            add(VideoCodec.AV1)
        }
        if (decodes("video/x-vnd.on2.vp9", setOf(CodecProfileLevel.VP9Profile2HDR, CodecProfileLevel.VP9Profile2HDR10Plus))) add(VideoCodec.VP9)
    }
}

/** Whether the phone's own screen shows HDR10, the kind of HDR the service sends. */
private fun screenShowsHdr(context: Context): Boolean {
    val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return false
    if (!display.isHdr) return false
    val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        display.mode.supportedHdrTypes
    } else {
        @Suppress("DEPRECATION")
        display.hdrCapabilities?.supportedHdrTypes
    }
    return types?.any { it == Display.HdrCapabilities.HDR_TYPE_HDR10 || it == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS } == true
}
