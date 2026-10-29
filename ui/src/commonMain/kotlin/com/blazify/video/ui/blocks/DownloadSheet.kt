package com.blazify.video.ui.blocks

import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.download.DownloadChoice
import com.blazify.video.core.download.DownloadState
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.qualityName
import com.blazify.video.ui.screens.sizeText
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.blazify.video.core.net.Diagnostics
import kotlinx.coroutines.launch

/** One way to download: a height (0 for the best) or the sound alone. */
private class DownloadKind(val title: String, val help: String?, val maxHeight: Int, val audioOnly: Boolean = false)

/**
 * How to download a video: the best it comes in, a smaller size, or the sound
 * alone. It stays inside the app and plays from the Offline tab, or from
 * anywhere it is opened, with no connection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(video: Item.Video, onClose: () -> Unit) {
    val services = services
    val downloads = services.downloads ?: return
    val prefs = rememberPreferences()
    val existing = rememberDownloads().firstOrNull { it.id == video.id.value }
    val best = prefs.downloadQuality.maxHeight
    // The heights this video really comes in, with their sizes, looked up as the sheet opens;
    // null while looking, empty when it couldn't be found, when the usual list stands in.
    val choices by produceState<List<DownloadChoice>?>(null, video.id) {
        value = if (existing == null) offScreen { downloads.choices(video.id.value) }.orEmpty() else emptyList()
    }
    val kinds = when {
        choices.isNullOrEmpty() -> listOf(
            DownloadKind(if (best == null) "Best available" else "${best}p", if (best == null) "The highest quality this device plays" else "From your download settings", best ?: 0),
            DownloadKind("1080p", "Full HD", 1080),
            DownloadKind("720p", "HD, smaller", 720),
            DownloadKind("480p", "Smaller still", 480),
            DownloadKind("360p", "The smallest picture", 360),
            DownloadKind("Sound only", "For listening, the smallest of all", 0, audioOnly = true),
        ).distinctBy { it.title }
        else -> choices.orEmpty().map { choice ->
            val size = choice.bytes?.let(::sizeText)
            if (choice.audioOnly) {
                DownloadKind("Sound only", listOfNotNull("For listening", size).joinToString(" · "), 0, audioOnly = true)
            } else {
                val yours = "Your download setting".takeIf { choice.height == best }
                DownloadKind("${choice.height}p", listOfNotNull(qualityName(choice.height), size, yours).joinToString(" · ").ifEmpty { null }, choice.height)
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Download", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                if (existing == null && choices == null) "Looking up the sizes this video comes in…" else "Kept inside Blazix, to watch with no connection.",
                style = Blazix.type.caption,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (existing != null) {
                val what = when (existing.state) {
                    DownloadState.Done -> "Downloaded"
                    DownloadState.Failed -> existing.problem ?: "The download stopped"
                    DownloadState.Paused -> "Paused at ${(existing.progress * 100).toInt()}%"
                    else -> "Downloading, ${(existing.progress * 100).toInt()}%"
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(what, style = Blazix.type.title, modifier = Modifier.weight(1f))
                    Text(
                        "Remove",
                        style = Blazix.type.label.copy(color = Blazix.colors.accent),
                        modifier = Modifier.clickable {
                            downloads.remove(existing.id)
                            onClose()
                        }.padding(8.dp),
                    )
                }
            } else {
                kinds.forEach { kind ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            downloads.add(video, kind.maxHeight, kind.audioOnly)
                            onClose()
                        }.padding(horizontal = 20.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(BlazixIcons.Offline, null, tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(kind.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
                            kind.help?.let { Text(it, style = Blazix.type.caption) }
                        }
                    }
                }
            }
        }
    }
}

/** What the Download button says for a video: its state when it is downloading or downloaded, and whether it is lit. */
@Composable
fun downloadLabel(id: String): Pair<String, Boolean> {
    val live by (services.downloads?.progress ?: NO_PROGRESS).collectAsState()
    val item = rememberDownloads().firstOrNull { it.id == id } ?: return "Download" to false
    val done = live[id] ?: item.bytesDone
    val percent = if (item.bytesTotal > 0) ((done.toFloat() / item.bytesTotal) * 100).toInt().coerceIn(0, 99) else 0
    return when (item.state) {
        DownloadState.Done -> "Downloaded" to true
        DownloadState.Downloading -> "$percent%" to true
        DownloadState.Queued -> "Waiting" to true
        DownloadState.Paused -> "Paused" to true
        DownloadState.Failed -> "Try again" to false
    }
}

private val NO_PROGRESS = MutableStateFlow(emptyMap<String, Long>())

/**
 * Downloads many videos at once: a whole playlist, or a channel's latest. It asks how many, where there is
 * a choice, and in what size, then adds each to the downloads, leaving out live videos and any already there.
 * [load] gets the videos when asked, newest or first first; [counts] are the choices of how many, null for all.
 * For [songs], an album's or a music playlist's, it speaks of songs, and the sound alone comes first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManySheet(name: String, load: suspend () -> List<Item.Video>, counts: List<Int>?, onClose: () -> Unit, songs: Boolean = false) {
    val downloads = services.downloads ?: return
    val prefs = rememberPreferences()
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf(counts?.first()) }
    var working by remember { mutableStateOf(false) }
    val best = prefs.downloadQuality.maxHeight
    fun start(maxHeight: Int, audioOnly: Boolean) {
        if (working) return
        working = true
        scope.launch {
            val all = offScreen { load() }.filter { !it.isLive }
            val chosen = count?.let { all.take(it) } ?: all
            val have = downloads.items.value.mapTo(HashSet()) { it.id }
            val fresh = chosen.filter { it.id.value !in have }
            fresh.forEach { downloads.add(it, maxHeight, audioOnly) }
            Diagnostics.info("downloads", "${fresh.size} ${if (songs) "songs" else "videos"} added at once, ${chosen.size - fresh.size} already there")
            onClose()
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Download $name", style = Blazix.type.heading, maxLines = 2, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                when {
                    working && songs -> "Getting the list of songs…"
                    working -> "Getting the list of videos…"
                    songs -> "Each is kept inside Blazix, to listen to with no connection. Any already downloaded are left as they are."
                    else -> "Each is kept inside Blazix, to watch with no connection. Any already downloaded are left as they are."
                },
                style = Blazix.type.caption,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            counts?.let { choices ->
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { n -> Chip("Latest $n", count == n, { count = n }) }
                }
            }
            val picture = DownloadKind(if (best == null) "Best available" else "${best}p", "From your download settings", best ?: 0)
            val sound = DownloadKind("Sound only", if (songs) "Best for music, the smallest of all" else "For listening, the smallest of all", 0, audioOnly = true)
            (if (songs) listOf(sound, picture) else listOf(picture, sound)).forEach { kind ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !working) { start(kind.maxHeight, kind.audioOnly) }.padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(BlazixIcons.Offline, null, tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(kind.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
                        kind.help?.let { Text(it, style = Blazix.type.caption) }
                    }
                }
            }
        }
    }
}
