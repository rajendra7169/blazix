package com.blazify.video.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.library.fillTime
import com.blazify.video.core.library.secondsLeft
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ToggleRow
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/**
 * Fill my time: the person says how long they have, and gets a queue that fits it, from
 * Watch later, the videos they started, and, if they like, what is new from the channels
 * they follow. Nothing plays until they ask.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FillTimeSheet(onPlay: (List<Item.Video>) -> Unit, onClose: () -> Unit) {
    val services = services
    val library = rememberLibrary()
    var minutes by remember { mutableStateOf(30) }
    var withNew by remember { mutableStateOf(false) }
    // New uploads, read only when asked for; null while they are being read.
    val fresh by produceState<List<SavedVideo>?>(emptyList(), withNew) {
        value = null
        value = if (withNew) offScreen { services.engine.subscriptionFeed.latest(library.subscriptions, shorts = false) }.map(SavedVideo::from) else emptyList()
    }
    val finished = remember(library.history) { library.history.filter { !it.isUnfinished }.mapTo(HashSet()) { it.id } }
    val candidates = library.watchLater + library.unfinished + fresh.orEmpty().filter { it.id !in finished }
    val picked = remember(candidates, minutes) { fillTime(candidates, minutes) }
    val filled = picked.sumOf { it.secondsLeft() ?: 0 }
    val videos = picked.mapNotNull { it.toItem() }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Fill my time", style = Blazix.type.heading)
                Text("Say how long you have, and get a queue that fits it, from Watch later and the videos you started.", style = Blazix.type.caption)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MINUTES.forEach { each -> Chip("$each min", minutes == each, { minutes = each }) }
            }
            if (library.subscriptions.isNotEmpty()) {
                ToggleRow("Add new videos", "Ones you haven't watched, from the channels you follow", withNew, { on -> withNew = on }, icon = BlazixIcons.Bell)
            }
            when {
                fresh == null -> Text("Looking at what's new…", style = Blazix.type.caption)
                videos.isEmpty() -> Text(
                    "Nothing fits yet. Save videos to Watch later, or add new ones from the channels you follow.",
                    style = Blazix.type.caption,
                )
                else -> {
                    Text(
                        "${videos.size} ${if (videos.size == 1) "video" else "videos"} · ${minutesText(filled)} of $minutes min",
                        style = Blazix.type.title,
                    )
                    videos.forEachIndexed { index, video ->
                        VideoRow(video, onClick = {
                            onPlay(videos.drop(index))
                            onClose()
                        })
                    }
                    PrimaryButton("Play them", {
                        onPlay(videos)
                        onClose()
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** 1500 seconds as "25 min", 59 as "1 min". */
private fun minutesText(seconds: Long): String = "${((seconds + 59) / 60).coerceAtLeast(1)} min"

private val MINUTES = listOf(10, 15, 20, 30, 45, 60, 90, 120)
