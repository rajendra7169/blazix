package com.blazify.video.ui.play

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedPlaylist
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What plays through, as the panel shows it: the list's videos, or the one playing and the queue after it. */
private class Shown(val title: String, val about: String, val isMix: Boolean, val videos: List<Item.Video>, val at: Int, val isList: Boolean)

private fun shownOf(sheet: PlayerSheet): Shown? {
    val list = sheet.list
    val playing = sheet.video
    val videos = (list?.videos ?: (listOfNotNull(playing) + sheet.queue)).distinctBy { it.id }
    if (videos.size < 2 && list == null) return null
    val at = videos.indexOfFirst { it.id == playing?.id }
    val place = if (at >= 0) "${at + 1} / ${videos.size}" else "${videos.size} videos"
    return Shown(
        title = list?.title ?: "Your queue",
        about = when {
            list?.isMix == true -> "A mix made for you, going on as long as you watch"
            list != null -> listOfNotNull(list.owner, place).joinToString(" · ")
            else -> place
        },
        isMix = list?.isMix == true,
        videos = videos,
        at = at,
        isList = list != null,
    )
}

/**
 * The list playing, folded on the video's page as the service's app shows it: its name, what plays
 * next and where in the list this is, opening into the whole list with a tap. Nothing shows when
 * only one video plays.
 */
@Composable
fun PlaylistBar(sheet: PlayerSheet, modifier: Modifier = Modifier) {
    val shown = shownOf(sheet) ?: return
    val next = shown.videos.getOrNull(shown.at + 1) ?: sheet.next
    Row(
        modifier.fillMaxWidth().clip(BAR_SHAPE).background(Blazix.colors.surface).clickable { sheet.queueOpen = true }.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (shown.isMix) Icon(BlazixIcons.Mix, null, tint = Blazix.colors.text, modifier = Modifier.size(18.dp))
                Text(shown.title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOfNotNull(next?.let { "Next: ${it.title}" }, shown.at.takeIf { it >= 0 }?.let { "${it + 1}/${shown.videos.size}" }).joinToString(" · "),
                style = Blazix.type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(BlazixIcons.Down, "Open the list", tint = Blazix.colors.muted, modifier = Modifier.size(22.dp))
    }
}

/**
 * The whole list over the video's page, as the service's app opens it: its name and where it comes
 * from, loop, shuffle and more along the top, then every video with a handle to drag it to a new
 * place and its own menu; the one playing is lit, with its like and dislike under it.
 */
@Composable
fun PlaylistPanel(sheet: PlayerSheet, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val shown = shownOf(sheet) ?: return onClose()
    val services = services
    val library = rememberLibrary()
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (shown.at - 1).coerceAtLeast(0))
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragged by remember { mutableFloatStateOf(0f) }
    var menuFor by remember { mutableStateOf<Item.Video?>(null) }
    var listMenu by remember { mutableStateOf(false) }
    var word by remember { mutableStateOf<QueueWord?>(null) }

    LaunchedEffect(word) {
        if (word != null) {
            delay(word?.shownMs ?: 0L)
            word = null
        }
    }

    // Taken out with a swipe: gone at once, with Undo along the bottom to put it back where it was.
    fun takeOut(video: Item.Video, index: Int) {
        sheet.removeFromList(video.id.value)
        word = QueueWord(if (shown.isList) "Took “${video.title}” out of the list" else "Took “${video.title}” out of the queue") { sheet.putBackInList(video, index) }
    }

    fun move(from: Int, to: Int): Boolean {
        if (shown.isList) {
            sheet.moveInList(from, to)
            return true
        }
        // In the queue the video playing stays first; the rest move below it.
        if (from == 0 || to == 0) return false
        sheet.moveInQueue(from - 1, to - 1)
        return true
    }

    // The dragged video swaps places with the one its middle passes over.
    fun follow() {
        val items = state.layoutInfo.visibleItemsInfo
        val mine = items.firstOrNull { it.key == dragging } ?: return
        val middle = mine.offset + dragged + mine.size / 2f
        val over = items.firstOrNull { it.key != dragging && middle.toInt() in it.offset..(it.offset + it.size) } ?: return
        if (move(mine.index, over.index)) dragged += (mine.offset - over.offset)
    }

    // Held near the top or bottom, the list scrolls on under the dragged video.
    LaunchedEffect(dragging) {
        while (dragging != null) {
            val items = state.layoutInfo.visibleItemsInfo
            val mine = items.firstOrNull { it.key == dragging }
            if (mine != null) {
                val middle = mine.offset + dragged + mine.size / 2f
                val end = state.layoutInfo.viewportEndOffset
                val step = when {
                    middle > end - EDGE_PX -> SCROLL_STEP
                    middle < EDGE_PX -> -SCROLL_STEP
                    else -> 0f
                }
                if (step != 0f) {
                    val moved = state.scrollBy(step)
                    dragged += moved
                    follow()
                }
            }
            delay(16)
        }
    }

    Column(modifier.fillMaxSize().background(Blazix.colors.ground)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shown.isMix) Icon(BlazixIcons.Mix, null, tint = Blazix.colors.text, modifier = Modifier.size(22.dp))
                    Text(shown.title, style = Blazix.type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(shown.about, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(BlazixIcons.Close, "Close the list", onClose)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shown.isList) IconButton(BlazixIcons.Loop, if (sheet.loopList) "Stop looping the list" else "Loop the list", { sheet.loopList = !sheet.loopList }, tint = if (sheet.loopList) Blazix.colors.accent else Blazix.colors.text)
            if (!shown.isMix) IconButton(BlazixIcons.Shuffle, "Shuffle what comes next", { sheet.shuffleList() })
            Spacer(Modifier.weight(1f))
            IconButton(BlazixIcons.DotsUpright, "More for this list", { listMenu = true })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(shown.videos, key = { _, video -> video.id.value }) { index, video ->
                    val id = video.id.value
                    val lifted = id == dragging
                    val playing = index == shown.at
                    val handle = Modifier.pointerInput(id) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = id
                                dragged = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragged += amount.y
                                follow()
                            },
                            onDragEnd = {
                                dragging = null
                                dragged = 0f
                            },
                            onDragCancel = {
                                dragging = null
                                dragged = 0f
                            },
                        )
                    }
                    ListRow(
                        video,
                        playing = playing,
                        handle = handle,
                        liked = playing && library.isLiked(id),
                        disliked = playing && sheet.disliked,
                        onPlay = { sheet.playInList(id) },
                        onMenu = { menuFor = video },
                        onPlayNext = {
                            sheet.playNextInList(id)
                            word = QueueWord("“${video.title}” plays next")
                        },
                        onTakeOut = { takeOut(video, index) },
                        onLike = {
                            val now = !library.isLiked(id)
                            services.library.toggleLike(SavedVideo.from(video))
                            if (now) sheet.disliked = false
                            if (services.engine.signedIn) scope.launch { if (now) services.engine.actions.like(id) else services.engine.actions.unrate(id) }
                        },
                        onDislike = {
                            sheet.disliked = !sheet.disliked
                            if (sheet.disliked && library.isLiked(id)) services.library.toggleLike(SavedVideo.from(video))
                            if (services.engine.signedIn) scope.launch { if (sheet.disliked) services.engine.actions.dislike(id) else services.engine.actions.unrate(id) }
                        },
                        modifier = Modifier
                            .zIndex(if (lifted) 1f else 0f)
                            .graphicsLayer { translationY = if (lifted) dragged else 0f }
                            .then(if (lifted) Modifier.shadow(8.dp) else Modifier.animateItem()),
                    )
                }
            }
            word?.let { said -> WordBar(said, onUndo = { said.undo?.invoke(); word = null }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) }
        }
    }
    menuFor?.let { video -> RowMenu(video, sheet, playing = video.id == sheet.video?.id, inList = shown.isList, onClose = { menuFor = null }) }
    if (listMenu) ListMenu(sheet, onClose = { listMenu = false })
}

/**
 * One video of the list: its handle, picture, words and menu; the one playing is lit, with like and dislike.
 * Swiped to the right it plays next, swiped to the left it is taken out, the one playing excepted.
 */
@Composable
private fun ListRow(
    video: Item.Video,
    playing: Boolean,
    handle: Modifier,
    liked: Boolean,
    disliked: Boolean,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onPlayNext: () -> Unit,
    onTakeOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Blazix.colors
    QueueSwipe(key = video.id, canPlayNext = !playing, canTakeOut = !playing, onPlayNext = onPlayNext, onTakeOut = onTakeOut, modifier = modifier) { swipe ->
        Row(
            swipe
                .fillMaxWidth()
                .background(if (playing) colors.surface else colors.ground)
                .clickable(onClick = onPlay)
                .padding(top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(handle.size(width = 40.dp, height = 64.dp), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Grip, "Drag to move", tint = colors.muted, modifier = Modifier.size(20.dp))
            }
            Thumbnail(
                video.picture,
                Modifier.width(ROW_PICTURE).aspectRatio(16f / 9f),
                shape = BlazixShapes.small,
                corner = if (playing) null else video.lengthSeconds?.let(::durationText),
            ) {
                if (playing) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Blazix.colors.scrim).padding(4.dp),
                    ) {
                        Icon(BlazixIcons.Playing, "Playing", tint = Blazix.colors.accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(video.title, style = Blazix.type.label.copy(color = if (playing) colors.accent else colors.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                video.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                listOfNotNull(video.viewsText, video.publishedText).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (playing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(if (liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (liked) "Liked" else "Like", onLike, tint = if (liked) colors.accent else colors.text)
                        IconButton(if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (disliked) "Disliked" else "Dislike", onDislike, tint = if (disliked) colors.accent else colors.text)
                    }
                }
            }
            IconButton(BlazixIcons.DotsUpright, "More for this video", onMenu, tint = colors.muted)
        }
    }
}

/** More for one video of the list: play it now, take it out, save it or share it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowMenu(video: Item.Video, sheet: PlayerSheet, playing: Boolean, inList: Boolean, onClose: () -> Unit) {
    val services = services
    var saving by remember { mutableStateOf(false) }
    if (saving) return SaveSheet(SavedVideo.from(video), onDismiss = onClose)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(video.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            if (!playing) {
                MenuRow(BlazixIcons.Play, "Play now") {
                    sheet.playInList(video.id.value)
                    onClose()
                }
                MenuRow(BlazixIcons.Trash, if (inList) "Take out of this list" else "Take out of the queue") {
                    sheet.removeFromList(video.id.value)
                    onClose()
                }
            }
            MenuRow(BlazixIcons.Save, "Save to a playlist") { saving = true }
            MenuRow(BlazixIcons.Share, "Share") {
                services.share("https://youtu.be/${video.id.value}")
                onClose()
            }
        }
    }
}

/** More for the list itself: keep it in the library and share it, when it is one of the service's lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListMenu(sheet: PlayerSheet, onClose: () -> Unit) {
    val services = services
    val list = sheet.list
    val kept = list?.id?.let { rememberLibrary().isSaved(it) } == true
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(list?.title ?: "Your queue", style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            val id = list?.id
            if (id != null && list.isMix.not()) {
                MenuRow(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Remove from your library" else "Save to your library") {
                    services.library.togglePlaylist(SavedPlaylist(id, list.title, list.owner, list.videos.firstOrNull()?.picture, "${list.videos.size} videos"))
                    onClose()
                }
            }
            if (id != null) {
                MenuRow(BlazixIcons.Share, "Share the list") {
                    services.share("https://youtube.com/playlist?list=$id")
                    onClose()
                }
            }
            MenuRow(BlazixIcons.Shuffle, "Shuffle what comes next") {
                sheet.shuffleList()
                onClose()
            }
        }
    }
}

private val BAR_SHAPE = RoundedCornerShape(14.dp)
private val ROW_PICTURE = 150.dp

/** How near the top or bottom a dragged video scrolls the list, and how far each step goes, in pixels. */
private const val EDGE_PX = 140f
private const val SCROLL_STEP = 18f
