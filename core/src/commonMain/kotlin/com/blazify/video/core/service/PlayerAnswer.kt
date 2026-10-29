package com.blazify.video.core.service

import kotlinx.serialization.Serializable

// The service's answer to a player request, field for field. Only what Blazix
// reads is declared; everything else is skipped. These shapes stay inside the
// engine: the apps see the clean models in `video/` instead.

@Serializable
internal data class PlayerAnswer(
    val playabilityStatus: PlayabilityStatus? = null,
    val videoDetails: VideoDetails? = null,
    val streamingData: StreamingData? = null,
    val playerConfig: PlayerConfig? = null,
    val captions: Captions? = null,
    val storyboards: Storyboards? = null,
)

@Serializable
internal data class Storyboards(val playerStoryboardSpecRenderer: StoryboardSpec? = null)

@Serializable
internal data class StoryboardSpec(val spec: String? = null)

@Serializable
internal data class Captions(val playerCaptionsTracklistRenderer: CaptionList? = null)

@Serializable
internal data class CaptionList(
    val captionTracks: List<WireCaptionTrack> = emptyList(),
    val translationLanguages: List<WireTranslationLanguage> = emptyList(),
)

@Serializable
internal data class WireCaptionTrack(
    val baseUrl: String,
    val languageCode: String,
    val name: WireText? = null,
    val kind: String? = null,
    val isTranslatable: Boolean? = null,
)

@Serializable
internal data class WireTranslationLanguage(val languageCode: String, val languageName: WireText? = null)

@Serializable
internal data class WireText(val simpleText: String? = null, val runs: List<WireRun> = emptyList()) {
    val text get() = simpleText ?: runs.joinToString("") { it.text }
}

@Serializable
internal data class WireRun(val text: String = "")

@Serializable
internal data class PlayabilityStatus(
    val status: String? = null,
    val reason: String? = null,
)

@Serializable
internal data class VideoDetails(
    val videoId: String? = null,
    val title: String? = null,
    val lengthSeconds: String? = null,
    val channelId: String? = null,
    val author: String? = null,
    val shortDescription: String? = null,
    val viewCount: String? = null,
    val isLiveContent: Boolean? = null,
    val isLive: Boolean? = null,
    val thumbnail: Thumbnails? = null,
)

@Serializable
internal data class Thumbnails(val thumbnails: List<Thumbnail> = emptyList())

@Serializable
internal data class Thumbnail(val url: String, val width: Int? = null, val height: Int? = null)

@Serializable
internal data class StreamingData(
    val expiresInSeconds: String? = null,
    val formats: List<WireFormat> = emptyList(),
    val adaptiveFormats: List<WireFormat> = emptyList(),
    val hlsManifestUrl: String? = null,
    val dashManifestUrl: String? = null,
    val serverAbrStreamingUrl: String? = null,
)

@Serializable
internal data class WireFormat(
    val itag: Int,
    val url: String? = null,
    val signatureCipher: String? = null,
    val cipher: String? = null,
    val mimeType: String,
    val bitrate: Int? = null,
    val averageBitrate: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fps: Int? = null,
    val qualityLabel: String? = null,
    val contentLength: String? = null,
    val approxDurationMs: String? = null,
    val audioSampleRate: String? = null,
    val audioChannels: Int? = null,
    val loudnessDb: Double? = null,
    val isDrc: Boolean? = null,
    val audioTrack: AudioTrack? = null,
    val colorInfo: ColorInfo? = null,
    val initRange: WireRange? = null,
    val indexRange: WireRange? = null,
)

/** A span of a file's bytes, as the service writes it: first and last, as text. */
@Serializable
internal data class WireRange(val start: String? = null, val end: String? = null)

@Serializable
internal data class AudioTrack(
    val id: String? = null,
    val displayName: String? = null,
    val audioIsDefault: Boolean? = null,
)

@Serializable
internal data class ColorInfo(val primaries: String? = null, val transferCharacteristics: String? = null)

@Serializable
internal data class PlayerConfig(val audioConfig: AudioConfig? = null)

@Serializable
internal data class AudioConfig(val loudnessDb: Double? = null)
