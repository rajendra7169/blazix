package com.blazify.video.ui.blocks

import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.theme.BlazixShapes
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberDownloads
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.FeedRules
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/** Opens the menu for a video, from a long press on it anywhere in the app. */
val LocalItemMenu = compositionLocalOf<((Item.Video) -> Unit)?> { null }

/** Opens a channel's page, by its id and name, from a card's channel picture; null where cards can't. */
val LocalOpenChannel = compositionLocalOf<((String, String?) -> Unit)?> { null }

/** Videos and channels the person hid, for feeds to leave out. Kept in step with the library by the app frame. */
internal val hiddenVideos = mutableStateOf(emptySet<String>())
internal val hiddenChannels = mutableStateOf(emptySet<String>())

/** What the settings leave out of feeds: blocked words and members-only videos. Kept in step by the app frame. */
internal val feedRules = mutableStateOf(FeedRules())

/**
 * How far each video in the history has been watched, from 0 to 1 to the nearest hundredth, for the bar under its
 * picture. Kept in step by the app frame.
 */
internal val watchedProgress = mutableStateOf(emptyMap<String, Float>())

/** The videos in the history watched far enough to count as seen, for feeds that leave them out. Kept in step by the app frame. */
internal val watchedThrough = mutableStateOf(emptySet<String>())

/** [watchedProgress] and [watchedThrough] for [history]. */
internal fun watchedParts(history: List<SavedVideo>): Pair<Map<String, Float>, Set<String>> {
    val parts = HashMap<String, Float>(history.size * 2)
    val through = HashSet<String>()
    for (saved in history) {
        val progress = saved.progress ?: continue
        parts[saved.id] = (kotlin.math.round(progress * 100) / 100).toFloat()
        if (progress >= WATCHED) through += saved.id
    }
    return parts to through
}

/** Leave videos watched to the end out of feeds. Kept in step with the settings by the app frame. */
internal val hideWatched = mutableStateOf(false)

/** How far [id] has been watched, or null when it hasn't been started. */
internal fun watchedPart(id: String): Float? = watchedProgress.value[id]?.takeIf { it >= 0.02f }

/** Whether a feed should leave [item] out. */
internal fun isHidden(item: Item): Boolean =
    (item is Item.Video && (item.id.value in hiddenVideos.value || item.channelId?.let { it in hiddenChannels.value } == true)) ||
        (item is Item.Video && hideWatched.value && item.id.value in watchedThrough.value) ||
        !feedRules.value.allows(item)

/** Watched this far, a video counts as seen. */
private const val WATCHED = 0.9f

/**
 * What can be done with a video without opening it: play it next, save it,
 * download it, share it, or say it isn't wanted, which leaves it, or its whole
 * channel, out of feeds on this device. In a playlist of the person's own,
 * [onRemove] takes it out of the playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemMenu(video: Item.Video, navigator: Navigator, onClose: () -> Unit, onRemove: (() -> Unit)? = null) {
    val services = services
    var saving by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val kept = rememberDownloads().firstOrNull { it.id == video.id.value }
    if (deleting && kept != null) {
        return ConfirmDialog(
            if (kept.isDone) "Delete this download?" else "Cancel this download?",
            "\"${video.title}\" goes from this device. You can download it again any time.",
            "Delete",
            onConfirm = {
                services.downloads?.remove(kept.id)
                onClose()
            },
            onDismiss = onClose,
        )
    }
    if (saving) return SaveSheet(SavedVideo.from(video), onDismiss = onClose)
    if (downloading) return DownloadSheet(video, onClose = onClose)
    val rows: @Composable () -> Unit = {
        MenuRow(BlazixIcons.Next, if (navigator.player.video != null) "Play next" else "Play") {
            navigator.player.playNext(video)
            onClose()
        }
        if (navigator.player.video != null) {
            MenuRow(BlazixIcons.Queue, "Add to queue") {
                navigator.player.addToQueue(video)
                onClose()
            }
        }
        val later = rememberLibrary().isInWatchLater(video.id.value)
        MenuRow(BlazixIcons.Later, if (later) "Remove from Watch later" else "Save to Watch later") {
            services.library.toggleWatchLater(SavedVideo.from(video))
            onClose()
        }
        MenuRow(BlazixIcons.Save, "Save to playlist") { saving = true }
        onRemove?.let { remove ->
            MenuRow(BlazixIcons.Trash, "Remove from playlist") {
                remove()
                onClose()
            }
        }
        if (services.downloads != null) {
            if (kept != null) {
                // A finished download can be kept as a copy outside the app too, to play or send anywhere.
                if (kept.isDone) {
                    services.saveToPhone?.let { save ->
                        MenuRow(BlazixIcons.ExportFile, "Save to phone") {
                            save(kept.id)
                            onClose()
                        }
                    }
                }
                MenuRow(BlazixIcons.Trash, if (kept.isDone) "Delete from this device" else "Cancel download") { deleting = true }
            } else {
                MenuRow(BlazixIcons.Offline, "Download") { downloading = true }
            }
        }
        video.channelId?.let { channel ->
            MenuRow(BlazixIcons.Person, "Go to ${video.channelName ?: "the channel"}") {
                navigator.open(Screen.Channel(channel, video.channelName))
                onClose()
            }
        }
        // Watched or not, by hand, for the bar under its picture, Continue watching and Hide watched.
        video.lengthSeconds?.takeIf { it > 0 }?.let { length ->
            if ((watchedPart(video.id.value) ?: 0f) >= WATCHED_SHARE) {
                MenuRow(BlazixIcons.Refresh, "Mark as not watched") {
                    services.library.progress(video.id.value, 0, length)
                    onClose()
                }
            } else {
                MenuRow(BlazixIcons.Check, "Mark as watched") {
                    services.library.watched(SavedVideo.from(video), positionSeconds = length)
                    services.library.progress(video.id.value, length, length)
                    onClose()
                }
            }
        }
        MenuRow(BlazixIcons.Share, "Share") {
            services.share("https://youtu.be/${video.id.value}")
            onClose()
        }
        MenuRow(BlazixIcons.Close, "Not interested") {
            services.library.notInterested(video.id.value)
            onClose()
        }
        video.channelId?.let { channel ->
            MenuRow(BlazixIcons.Close, "Don't recommend ${video.channelName ?: "this channel"}") {
                services.library.dontRecommend(channel)
                onClose()
            }
        }
    }
    if (LocalWide.current) {
        // On a computer, as the service's site has it: a small menu beside where it was asked for, not a sheet.
        Popup(popupPositionProvider = remember { BesidePointer() }, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
            Column(
                Modifier
                    .width(WIDE_MENU)
                    .shadow(12.dp, BlazixShapes.small)
                    .clip(BlazixShapes.small)
                    .background(Blazix.colors.surface)
                    .padding(vertical = 8.dp),
            ) { rows() }
        }
        return
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(video.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            rows()
        }
    }
}

/**
 * Where the pointer last went down in the window, for a computer's menus to open beside: the dots of a card, or
 * wherever it was right-clicked. Written as it goes down, before anything acts on the press.
 */
internal var lastPress: Offset = Offset.Zero

/** Places a menu below and to the left of [lastPress], turned up or in where the window's edge would cut it. */
internal class BesidePointer : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val edge = 8
        val x = (lastPress.x.toInt() - popupContentSize.width).coerceIn(edge, (windowSize.width - popupContentSize.width - edge).coerceAtLeast(edge))
        val below = lastPress.y.toInt() + edge
        val y = if (below + popupContentSize.height <= windowSize.height - edge) below else (lastPress.y.toInt() - popupContentSize.height - edge).coerceAtLeast(edge)
        return IntOffset(x, y)
    }
}

private val WIDE_MENU = 280.dp

@Composable
internal fun MenuRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    val wide = LocalWide.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = if (wide) 16.dp else 20.dp, vertical = if (wide) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = Blazix.colors.text, modifier = Modifier.size(20.dp))
        Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Watched this far, a video counts as watched, as History has it. */
private const val WATCHED_SHARE = 0.95f
