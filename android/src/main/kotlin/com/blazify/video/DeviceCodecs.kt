package com.blazify.video

import android.media.MediaCodecList
import android.os.Build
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
