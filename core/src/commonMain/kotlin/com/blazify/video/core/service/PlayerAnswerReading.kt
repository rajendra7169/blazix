package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.video.AudioTrackInfo
import com.blazify.video.core.video.Image
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.VideoInfo
import io.ktor.http.parseQueryString

/** The clean [VideoInfo] for an answer about [id], or null when the answer says nothing usable. */
internal fun PlayerAnswer.toVideoInfo(id: VideoId): VideoInfo? {
    val playable = playabilityStatus ?: return null
    val status = playable.status ?: return null
    val details = videoDetails
    val data = streamingData
    return VideoInfo(
        id = id,
        title = details?.title.orEmpty(),
        channelId = details?.channelId,
        channelName = details?.author,
        description = details?.shortDescription.orEmpty(),
        lengthSeconds = details?.lengthSeconds?.toLongOrNull() ?: 0,
        viewCount = details?.viewCount?.toLongOrNull(),
        isLive = details?.isLive == true,
        thumbnails = details?.thumbnail?.thumbnails.orEmpty()
            .map { Image(it.url, it.width, it.height) }
            .sortedByDescending { (it.width ?: 0) * (it.height ?: 0) },
        playability = if (status == "OK") {
            Playability.Playable
        } else {
            Playability.Refused(status, playable.reason)
        },
        streams = data?.let { it.formats + it.adaptiveFormats }.orEmpty().mapNotNull { it.toStream() },
        hlsManifestUrl = data?.hlsManifestUrl,
        dashManifestUrl = data?.dashManifestUrl,
        adaptiveProtocolUrl = data?.serverAbrStreamingUrl,
        linksValidForSeconds = data?.expiresInSeconds?.toLongOrNull(),
        loudnessDb = playerConfig?.audioConfig?.loudnessDb,
    )
}

/** `video/mp4; codecs="avc1.640028, mp4a.40.2"` split into its type, container and codecs. */
internal data class MimeParts(val type: String, val container: String, val codecs: List<String>)

internal fun parseMime(mimeType: String): MimeParts? {
    val base = mimeType.substringBefore(';').trim()
    val type = base.substringBefore('/', "").takeIf { it.isNotEmpty() } ?: return null
    val container = base.substringAfter('/', "").takeIf { it.isNotEmpty() } ?: return null
    val codecs = mimeType.substringAfter("codecs=", "")
        .trim().removeSurrounding("\"")
        .split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return MimeParts(type, container, codecs)
}

private fun WireFormat.toStream(): Stream? {
    val mime = parseMime(mimeType) ?: return null
    val kind = when {
        mime.type == "audio" -> StreamKind.AUDIO
        mime.type == "video" && mime.codecs.size >= 2 -> StreamKind.VIDEO_WITH_AUDIO
        mime.type == "video" -> StreamKind.VIDEO
        else -> return null
    }
    return Stream(
        itag = itag,
        kind = kind,
        container = mime.container,
        codecs = mime.codecs,
        mimeType = mimeType,
        bitrate = averageBitrate ?: bitrate,
        width = width,
        height = height,
        fps = fps,
        sizeBytes = contentLength?.toLongOrNull(),
        durationMs = approxDurationMs?.toLongOrNull(),
        audioSampleRate = audioSampleRate?.toIntOrNull(),
        audioChannels = audioChannels,
        audioTrack = audioTrack?.let { AudioTrackInfo(it.id, it.displayName, it.audioIsDefault == true) },
        isHdr = colorInfo?.primaries == "COLOR_PRIMARIES_BT2020",
        isDrc = isDrc == true,
        link = link(),
    )
}

private fun WireFormat.link(): StreamLink {
    url?.let { return StreamLink.Plain(it) }
    val packed = signatureCipher ?: cipher ?: return StreamLink.None
    val parts = parseQueryString(packed)
    val target = parts["url"] ?: return StreamLink.None
    val signature = parts["s"] ?: return StreamLink.Plain(target)
    return StreamLink.Scrambled(target, signature, parts["sp"] ?: "signature")
}
