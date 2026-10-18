package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import com.blazify.video.core.video.Image as Picture

/**
 * Every building block on one screen, for checking how they look and move on
 * a real device. A developer screen, reached from Library while the app is
 * being built. The pictures are from Creative Commons films by the Blender
 * Foundation.
 */
@Composable
fun BuildingBlocks() {
    var chip by remember { mutableStateOf("All") }
    var smooth by remember { mutableStateOf(true) }
    var silence by remember { mutableStateOf(false) }

    val blocks: List<@Composable () -> Unit> = listOf(
        { Text("Building blocks", style = Blazix.type.display) },
        { SectionHeader("Picked for you", action = "See all") },
        { VideoCard(SAMPLE_VIDEOS[0], onClick = {}, why = "you finish most of their films") },
        {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Videos", "Channels", "Under 4 min", "This week", "4K").forEach {
                    Chip(it, selected = it == chip, onClick = { chip = it })
                }
            }
        },
        { VideoRow(SAMPLE_VIDEOS[1], onClick = {}) },
        { VideoRow(SAMPLE_VIDEOS[2], onClick = {}) },
        { ChannelRow(SAMPLE_CHANNEL, onClick = {}) { PrimaryButton("Subscribe", onClick = {}) } },
        { PlaylistRow(SAMPLE_PLAYLIST, onClick = {}) },
        { SectionHeader("Continue") },
        { Thumbnail(SAMPLE_VIDEOS[1].picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = "14 min left", progress = 0.62f) },
        {
            Column(Modifier.fillMaxWidth().background(Blazix.colors.surface, BlazixShapes.card)) {
                ToggleRow("Smooth first", "Only pick what this phone plays without stutter", smooth, { smooth = it })
                ToggleRow("Skip silence", "Jump over quiet gaps", silence, { silence = it })
            }
        },
    )

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        itemsIndexed(blocks) { index, block ->
            Column(Modifier.riseIn(index)) { block() }
        }
    }
}

private fun picture(id: String) = listOf(Picture("https://i.ytimg.com/vi/$id/hqdefault.jpg", 480, 360))

private fun video(id: String, title: String, channel: String, length: Long, views: String, published: String, badges: List<String> = emptyList()) =
    Item.Video(
        id = VideoId.of(id)!!, title = title, channelName = channel, channelId = null, lengthSeconds = length,
        viewsText = views, publishedText = published, thumbnails = picture(id), isLive = false, isShort = false, badges = badges,
    )

private val SAMPLE_VIDEOS = listOf(
    video("aqz-KE-bpKQ", "A big rabbit, a sunny meadow and three troublemakers", "Blender Foundation", 635, "Creative Commons", "open film", listOf("4K")),
    video("WhWc3b3KhnY", "A shepherd girl and her dog chase spring", "Blender Studio", 465, "Creative Commons", "open film"),
    video("eRsGyueVLvQ", "A lonely girl searches for her dragon", "Blender Foundation", 888, "Creative Commons", "open film"),
)

private val SAMPLE_CHANNEL = Item.Channel(
    id = "UC_sample", name = "Open Film Studio", handle = "@openfilms", subscribersText = "577K subscribers",
    description = null, thumbnails = emptyList(),
)

private val SAMPLE_PLAYLIST = Item.Playlist(
    id = "PL_sample", title = "Open films, oldest first", channelName = "Open Film Studio", sizeText = "17 videos",
    thumbnails = picture("eRsGyueVLvQ"),
)
