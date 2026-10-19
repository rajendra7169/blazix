package com.blazify.video.core.browse

import com.blazify.video.core.net.arr
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * What the service shows over a short video: who made it, with their picture and the way to their
 * short videos, its title, and the sound it uses, when it has one to open.
 */
data class ShortDetails(
    val channelId: String?,
    /** The channel's handle, such as "@name". */
    val handle: String?,
    val channelPicture: String?,
    val title: String?,
    val sound: ShortSound?,
)

/** The sound a short video uses: its name in full as the service writes it, its square picture, and the key to its page. */
data class ShortSound(val title: String, val picture: String?, val pageKey: String)

/**
 * A sound's page: its name, picture and artist, how many short videos use it, the video it comes
 * from when it comes from one, and the short videos made with it, with the key to more.
 */
data class SoundPage(
    val title: String,
    val artist: String?,
    val artistPicture: String?,
    val picture: String?,
    /** How many short videos use it, as the service words it: "325K Shorts". */
    val countText: String?,
    /** The video the sound comes from, to play in full or listen to, when it has one. */
    val sourceId: String?,
    val shorts: Page,
)

internal fun readShortDetails(answer: JsonElement): ShortDetails? {
    val overlay = answer.obj("overlay", "reelPlayerOverlayRenderer", "playerOverlay", "reelPlayerOverlayViewModel") ?: return null
    val items = overlay.arr("metapanel", "reelMetapanelViewModel", "metadataItems").orEmpty()
    val bar = items.firstNotNullOfOrNull { it.obj("reelChannelBarViewModel") }
    val avatar = bar.obj("decoratedAvatarViewModel", "decoratedAvatarViewModel")
    val title = items.firstNotNullOfOrNull { it.obj("shortsVideoTitleViewModel", "text").text() }
    val pivot = overlay.arr("actionBar", "reelActionBarViewModel", "buttonViewModels").orEmpty().firstNotNullOfOrNull { it.obj("pivotButtonViewModel") }
    // The carousel under the title words the sound in full, with the music in it; the button only names it.
    val carousel = items.firstNotNullOfOrNull { it.obj("reelCarouselViewModel") }
        .arr("buttonViewModels")?.firstNotNullOfOrNull { it.obj("reelCarouselButtonViewModel", "buttonViewModel", "buttonViewModel", "titleFormatted").text() }
    val key = answer.arr("engagementPanels").orEmpty()
        .map { it.obj("engagementPanelSectionListRenderer") }
        .firstOrNull { it.str("targetId") == SOUND_PANEL }
        .arr("content", "richGridRenderer", "contents")?.firstNotNullOfOrNull(::readNextKey)
    val opensSound = pivot.obj("onClickCommand", "innertubeCommand", "showEngagementPanelEndpoint") != null
    val sound = if (opensSound && key != null) {
        ShortSound(
            title = carousel ?: pivot.obj("soundAttributionTitle").text() ?: "Sound",
            picture = readImages(pivot.arr("thumbnail", "sources")).firstOrNull()?.url,
            pageKey = key,
        )
    } else {
        null
    }
    return ShortDetails(
        channelId = avatar.str("rendererContext", "commandContext", "onTap", "innertubeCommand", "browseEndpoint", "browseId")
            ?: bar.arr("channelName", "commandRuns")?.firstOrNull().str("onTap", "innertubeCommand", "browseEndpoint", "browseId"),
        handle = bar.obj("channelName").text(),
        channelPicture = readImages(avatar.arr("avatar", "avatarViewModel", "image", "sources")).firstOrNull()?.url,
        title = title,
        sound = sound,
    )
}

/** A sound's page, from the first answer for its key: the header comes in one part and the short videos in another. */
internal fun readSoundPage(answer: JsonElement): SoundPage? {
    val parts = answer.arr("onResponseReceivedActions").orEmpty().flatMap { action ->
        (action.arr("reloadContinuationItemsCommand", "continuationItems") ?: action.arr("appendContinuationItemsAction", "continuationItems")).orEmpty()
    }
    val header = parts.firstNotNullOfOrNull { it.obj("pageHeaderViewModel") } ?: return null
    val title = header.obj("title", "dynamicTextViewModel", "text").text() ?: return null
    val opens = { node: JsonElement? -> node.str("rendererContext", "commandContext", "onTap", "innertubeCommand", "watchEndpoint", "videoId") }
    val metadata = header.arr("metadata", "contentMetadataViewModel", "metadataRows").orEmpty().flatMap { it.arr("metadataParts").orEmpty() }
    val stack = metadata.firstNotNullOfOrNull { it.obj("avatarStack", "avatarStackViewModel") }
    val image = header.obj("image", "contentPreviewImageViewModel")
    return SoundPage(
        title = title,
        artist = stack.obj("text").text()?.takeIf { it.isNotBlank() },
        artistPicture = stack.arr("avatars")?.firstOrNull()?.let { readImages(it.arr("avatarViewModel", "image", "sources")).firstOrNull()?.url },
        picture = readImages(image.arr("image", "sources")).firstOrNull()?.url,
        countText = metadata.firstNotNullOfOrNull { it.obj("text").text() }?.takeIf { it.isNotBlank() },
        sourceId = opens(header.obj("title", "dynamicTextViewModel")) ?: opens(image),
        shorts = collectItems(JsonArray(parts.filter { it.obj("pageHeaderViewModel") == null })),
    )
}

private const val SOUND_PANEL = "engagement-panel-shorts-audio-pivot"
