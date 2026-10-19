package com.blazify.video.ui.blocks

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.video.Image as Picture

// Sample items for the developer gallery and the Look & Feel previews, so a
// preview shows real pictures without asking the service. The pictures are from
// Creative Commons films by the Blender Foundation.

internal fun samplePicture(id: String) = listOf(Picture("https://i.ytimg.com/vi/$id/hqdefault.jpg", 480, 360))

private fun sampleVideo(id: String, title: String, channel: String, length: Long, views: String, published: String, badges: List<String> = emptyList()) =
    Item.Video(
        id = VideoId.of(id)!!, title = title, channelName = channel, channelId = null, lengthSeconds = length,
        viewsText = views, publishedText = published, thumbnails = samplePicture(id), isLive = false, isShort = false, badges = badges,
    )

internal val SAMPLE_VIDEOS = listOf(
    sampleVideo("aqz-KE-bpKQ", "A big rabbit, a sunny meadow and three troublemakers", "Blender Foundation", 635, "Creative Commons", "open film", listOf("4K")),
    sampleVideo("WhWc3b3KhnY", "A shepherd girl and her dog chase spring", "Blender Studio", 465, "Creative Commons", "open film"),
    sampleVideo("eRsGyueVLvQ", "A lonely girl searches for her dragon", "Blender Foundation", 888, "Creative Commons", "open film"),
)

internal val SAMPLE_CHANNEL = Item.Channel(
    id = "UC_sample", name = "Open Film Studio", handle = "@openfilms", subscribersText = "577K subscribers",
    description = null, thumbnails = emptyList(),
)

internal val SAMPLE_MIX = Item.Playlist(
    id = "RDeRsGyueVLvQ", title = "Mix – Open films and more", channelName = "Open Film Studio, Free Cinema Club, and more", sizeText = null,
    thumbnails = samplePicture("YE7VzlLtp-4"),
)

internal val SAMPLE_PLAYLIST = Item.Playlist(
    id = "PL_sample", title = "Open films, oldest first", channelName = "Open Film Studio", sizeText = "17 videos",
    thumbnails = samplePicture("eRsGyueVLvQ"),
)
