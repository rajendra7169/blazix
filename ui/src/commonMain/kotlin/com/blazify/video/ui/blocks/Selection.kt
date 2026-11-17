package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.PlayingList
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * Videos picked together in a list, to act on at once. A hold on a video starts picking, as does a Select
 * button where a list has one; while picking, a tap picks or lets go instead of opening.
 */
@Stable
class Selection {
    var ids by mutableStateOf(emptyList<String>())
        private set

    /** Picking was started with a Select button: it goes on with none picked, until it is stopped. */
    var choosing by mutableStateOf(false)
        private set

    val active: Boolean get() = choosing || ids.isNotEmpty()

    /** Starts picking with none picked yet, every video showing its empty ring. */
    fun begin() {
        choosing = true
    }

    fun toggle(id: String) {
        ids = if (id in ids) ids - id else ids + id
    }

    fun pick(all: List<String>) {
        ids = all
    }

    /** Lets go of every picked video, still picking. */
    fun pickNone() {
        ids = emptyList()
    }

    fun clear() {
        ids = emptyList()
        choosing = false
    }
}

/** The picking going on in the list a video is in, where videos can be picked together; null elsewhere. */
val LocalSelection = compositionLocalOf<Selection?> { null }

/** On a picked video's picture: a filled tick; on the others while picking, an empty ring. */
@Composable
internal fun BoxScope.PickedMark(id: String) {
    val selection = LocalSelection.current ?: return
    if (!selection.active) return
    val picked = id in selection.ids
    if (picked) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
    Box(
        Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp).clip(CircleShape)
            .background(if (picked) Blazix.colors.accent else Color.Black.copy(alpha = 0.35f))
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (picked) Icon(BlazixIcons.Check, "Picked", tint = Blazix.colors.onAccent, modifier = Modifier.size(15.dp))
    }
}

/**
 * The bar over a list while videos are picked: how many, and what to do with them all at once, play,
 * download, add to a playlist or take out of the list, with all picked or none in a tap.
 */
@Composable
fun SelectionBar(
    selection: Selection,
    videos: List<Item.Video>,
    navigator: Navigator,
    modifier: Modifier = Modifier,
    canDownload: Boolean = true,
    removeLabel: String? = null,
    onRemove: ((List<Item.Video>) -> Unit)? = null,
) {
    val services = services
    val prefs = rememberPreferences()
    val picked = videos.filter { it.id.value in selection.ids }
    var adding by remember { mutableStateOf(false) }
    if (adding) AddManySheet(picked.map { SavedVideo.from(it) }, onClose = { adding = false; selection.clear() })
    Row(
        modifier.fillMaxWidth().height(56.dp).background(Blazix.colors.ground).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(BlazixIcons.Close, "Stop picking", { selection.clear() })
        Text("${picked.size} picked", style = Blazix.type.title, modifier = Modifier.weight(1f).padding(start = 4.dp))
        IconButton(BlazixIcons.Check, if (picked.size == videos.size) "Pick none" else "Pick all", {
            if (picked.size == videos.size) selection.pickNone() else selection.pick(videos.map { it.id.value })
        })
        IconButton(BlazixIcons.Play, "Play these", {
            if (picked.isNotEmpty()) navigator.player.playList(PlayingList("Picked videos", picked))
            selection.clear()
        })
        if (canDownload) {
            services.downloads?.let { downloads ->
                IconButton(BlazixIcons.Offline, "Download these", {
                    val have = downloads.items.value.mapTo(HashSet()) { it.id }
                    picked.filter { it.id.value !in have && !it.isLive }.forEach { downloads.add(it, prefs.downloadQuality.maxHeight ?: 0, false) }
                    selection.clear()
                })
            }
        }
        IconButton(BlazixIcons.Plus, "Add these to a playlist", { if (picked.isNotEmpty()) adding = true })
        if (onRemove != null) {
            IconButton(BlazixIcons.Trash, removeLabel ?: "Take these out", {
                if (picked.isNotEmpty()) {
                    onRemove(picked)
                    selection.clear()
                }
            })
        }
    }
}

/**
 * Adds many videos to one of the person's playlists, or to a new one named here, [suggested] when given, such
 * as the album a queue of songs came from. For [songs], it speaks of songs and says how many went in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddManySheet(videos: List<SavedVideo>, onClose: () -> Unit, songs: Boolean = false, suggested: String = "") {
    val services = services
    val library = rememberLibrary()
    var naming by remember { mutableStateOf(false) }
    val many = if (songs) songsText(videos.size) else videosText(videos.size)
    if (naming) {
        NameDialog("New playlist", suggested, "Create", onDone = { name ->
            services.library.makePlaylist(name, videos)
            if (songs) services.say("Saved $many to ${name.trim().ifEmpty { "My playlist" }}")
            naming = false
            onClose()
        }, onDismiss = { naming = false })
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("Add $many to", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            MenuRow(BlazixIcons.Plus, "New playlist") { naming = true }
            library.myPlaylists.forEach { playlist ->
                MenuRow(BlazixIcons.Queue, playlist.name) {
                    // Only the videos not in it already, so none is taken out by being added twice.
                    val added = services.library.addToPlaylist(playlist.id, videos)
                    if (songs) services.say(if (added == 0) "${playlist.name} has them all already" else "Added ${songsText(added)} to ${playlist.name}")
                    onClose()
                }
            }
        }
    }
}
