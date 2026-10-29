package com.blazify.video.ui.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.music.RepeatMode
import com.blazify.video.ui.blocks.AddManySheet
import com.blazify.video.ui.blocks.DownloadManySheet
import com.blazify.video.ui.blocks.DownloadSheet
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.Selection
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.songsText
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A word along the bottom of the queue for a moment, such as a song taken out, with [undo] to put it back where there is one. */
private class QueueWord(val text: String, val undo: (() -> Unit)? = null)

/**
 * The music player's queue, as a music app shows it, in Blazix's own look: where the songs come from, how many
 * there are and how long they last together, and a lock; then every song, those played above the one playing,
 * which is lit. A tap plays a song, or pauses and plays on the one playing; a swipe to the right plays it next, a
 * swipe to the left takes it out, with a word to put it back; a hold starts picking many, to play, save, like,
 * download or take out together; with the lock open, a song's handle drags it to a new place. Under the queue,
 * the songs like these that play on after it; along the bottom, shuffle, close and repeat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicQueueSheet(sheet: PlayerSheet, navigator: Navigator, onClose: () -> Unit) {
    val services = services
    val colors = Blazix.colors
    val playback = services.playback
    val state by playback.state.collectAsState()
    val library = rememberLibrary()
    val songs = sheet.songList
    val at = sheet.songs.at
    val held = remember(sheet.songs.ids) { sheet.songs.ids.toSet() }
    val radio = sheet.upNext.filter { it.id.value !in held }.distinctBy { it.id }
    val locked = sheet.songsLocked
    val selection = remember { Selection() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (at - 1).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    var word by remember { mutableStateOf<QueueWord?>(null) }
    var menuFor by remember { mutableStateOf<Item.Video?>(null) }
    var queueMenu by remember { mutableStateOf(false) }
    var pickedMenu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<List<Item.Video>?>(null) }
    var downloading by remember { mutableStateOf<List<Item.Video>?>(null) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragged by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(word) {
        if (word != null) {
            delay(WORD_MS)
            word = null
        }
    }
    // A song gone from the queue is no longer picked.
    LaunchedEffect(held) {
        if (selection.ids.any { it !in held }) selection.pick(selection.ids.filter { it in held })
    }

    fun takeOut(song: Item.Video, index: Int) {
        sheet.takeOutSongs(listOf(song.id.value))
        word = QueueWord("Took out “${song.title}”") { sheet.putBackSong(song, index) }
    }

    // The dragged song swaps places with the one its middle passes over.
    fun follow() {
        val items = list.layoutInfo.visibleItemsInfo
        val mine = items.firstOrNull { it.key == dragging } ?: return
        val middle = mine.offset + dragged + mine.size / 2f
        val over = items.firstOrNull { it.key != dragging && (it.key as? String)?.startsWith(SONG_KEY) == true && middle.toInt() in it.offset..(it.offset + it.size) } ?: return
        sheet.moveSong(mine.index, over.index)
        dragged += (mine.offset - over.offset)
    }

    // Held near the top or bottom, the list scrolls on under the dragged song.
    LaunchedEffect(dragging) {
        while (dragging != null) {
            val mine = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == dragging }
            if (mine != null) {
                val middle = mine.offset + dragged + mine.size / 2f
                val end = list.layoutInfo.viewportEndOffset
                val step = when {
                    middle > end - EDGE_PX -> SCROLL_STEP
                    middle < EDGE_PX -> -SCROLL_STEP
                    else -> 0f
                }
                if (step != 0f) {
                    dragged += list.scrollBy(step)
                    follow()
                }
            }
            delay(16)
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding()) {
            if (selection.active) {
                val picked = songs.filter { it.id.value in selection.ids }
                PickedBar(
                    count = picked.size,
                    all = picked.size == songs.size,
                    onStop = { selection.clear() },
                    onAll = { if (picked.size == songs.size) selection.clear() else selection.pick(songs.map { it.id.value }) },
                    onTakeOut = {
                        sheet.takeOutSongs(picked.map { it.id.value })
                        // The one playing stays, so it may be one fewer than were picked.
                        val gone = picked.count { it.id.value != sheet.video?.id?.value }
                        if (gone > 0) word = QueueWord("Took out ${songsText(gone)}")
                        selection.clear()
                    },
                    onMore = { pickedMenu = true },
                )
            } else {
                val length = songs.sumOf { it.lengthSeconds ?: 0 }
                QueueHeading(
                    title = sheet.songsTitle ?: "Your queue",
                    about = listOfNotNull(songsText(songs.size), length.takeIf { it > 0 }?.let(::durationText)).joinToString(" · "),
                    locked = locked,
                    onLock = { sheet.songsLocked = !locked },
                    onMore = { queueMenu = true },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
                    itemsIndexed(songs, key = { _, song -> SONG_KEY + song.id.value }) { index, song ->
                        val key = SONG_KEY + song.id.value
                        val lifted = key == dragging
                        val playing = index == at
                        val handle = Modifier.pointerInput(key) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = key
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
                        QueueRow(
                            song = song,
                            playing = playing,
                            sounding = playing && state.playing,
                            picking = selection.active,
                            picked = song.id.value in selection.ids,
                            locked = locked,
                            handle = handle,
                            onTap = {
                                when {
                                    selection.active -> selection.toggle(song.id.value)
                                    playing -> playback.toggle()
                                    else -> sheet.playSongAt(index)
                                }
                            },
                            onHold = { if (!selection.active) selection.toggle(song.id.value) },
                            onMenu = { menuFor = song },
                            onPlayNext = {
                                sheet.playSongNext(index)
                                word = QueueWord("“${song.title}” plays next")
                            },
                            onTakeOut = { takeOut(song, index) },
                            modifier = Modifier
                                .zIndex(if (lifted) 1f else 0f)
                                .graphicsLayer { translationY = if (lifted) dragged else 0f }
                                .then(if (lifted) Modifier.shadow(8.dp) else Modifier.animateItem()),
                        )
                    }
                    if (radio.isNotEmpty()) {
                        item("radio-heading") {
                            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Songs like these", style = Blazix.type.title)
                                Text(
                                    if (sheet.songs.repeatMode == RepeatMode.All) "They wait while the queue repeats" else "They play on once the queue ends",
                                    style = Blazix.type.caption,
                                )
                            }
                        }
                        items(radio, key = { RADIO_KEY + it.id.value }) { song ->
                            RadioRow(
                                song = song,
                                onPlay = { sheet.open(song) },
                                onNext = {
                                    sheet.playSongsNext(listOf(song))
                                    word = QueueWord("“${song.title}” plays next")
                                },
                                onAdd = {
                                    sheet.addToQueue(song)
                                    word = QueueWord("Added “${song.title}” to the queue")
                                },
                                onMenu = { menuFor = song },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
                // Songs fade into the keys along the bottom rather than being cut off.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(Color.Transparent, colors.surface))))
                word?.let { said -> WordBar(said, onUndo = { said.undo?.invoke(); word = null }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) }
            }
            // The same keys as the player's own row, each lit while what it does is on.
            val mode = sheet.songs.repeatMode
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                PageLabelButton(BlazixIcons.Shuffle, "Shuffle", lit = sheet.shuffled) {
                    sheet.shuffleUpNext(!sheet.shuffled)
                    scope.launch { list.animateScrollToItem((sheet.songs.at - 1).coerceAtLeast(0)) }
                }
                PageLabelButton(BlazixIcons.Down, "Close", onClick = onClose)
                PageLabelButton(
                    if (mode == RepeatMode.One) BlazixIcons.LoopOne else BlazixIcons.Loop,
                    "Repeat",
                    lit = mode != RepeatMode.Off,
                    description = repeatWords(mode),
                ) {
                    sheet.repeatNext()
                    playback.setLooping(sheet.looping)
                }
            }
        }
    }

    menuFor?.let { song ->
        val index = sheet.songs.ids.indexOf(song.id.value)
        QueueSongMenu(
            song = song,
            sheet = sheet,
            navigator = navigator,
            index = index,
            playing = song.id == sheet.video?.id,
            liked = library.isLiked(song.id.value),
            onSaid = { word = QueueWord(it) },
            onTakeOut = { takeOut(song, index) },
            onLeave = onClose,
            onClose = { menuFor = null },
        )
    }
    if (queueMenu) {
        QueueMenu(
            canClear = songs.size > 1,
            onSave = { saving = songs },
            onDownload = { downloading = songs },
            onClear = {
                sheet.clearSongs()
                word = QueueWord("Cleared the queue")
            },
            onClose = { queueMenu = false },
        )
    }
    if (pickedMenu) {
        val picked = songs.filter { it.id.value in selection.ids }
        val allLiked = picked.isNotEmpty() && picked.all { library.isLiked(it.id.value) }
        PickedMenu(
            count = picked.size,
            allLiked = allLiked,
            onPlay = { shuffle ->
                sheet.playQueue(picked, shuffle = shuffle, title = "Picked songs")
                selection.clear()
            },
            onNext = {
                sheet.playSongsNext(picked)
                word = QueueWord("${songsText(picked.size)} play next")
                selection.clear()
            },
            onSave = { saving = picked },
            onLike = {
                // All liked, a tap takes them all out of Liked; else it likes those not liked yet.
                picked.filter { library.isLiked(it.id.value) == allLiked }.forEach { services.library.toggleLike(SavedVideo.from(it)) }
                word = QueueWord(if (allLiked) "Took ${songsText(picked.size)} out of Liked" else "Liked ${songsText(picked.size)}")
            },
            onDownload = { downloading = picked },
            onClose = { pickedMenu = false },
        )
    }
    saving?.let { chosen ->
        AddManySheet(chosen.map { SavedVideo.from(it) }, onClose = {
            saving = null
            selection.clear()
        }, songs = true, suggested = sheet.songsTitle.orEmpty())
    }
    downloading?.let { chosen ->
        DownloadManySheet(if (chosen.size == songs.size) "the queue" else songsText(chosen.size), load = { chosen }, counts = null, onClose = {
            downloading = null
            selection.clear()
        }, songs = true)
    }
}

/** What the repeat key says it does, for those who can't see it lit. */
internal fun repeatWords(mode: RepeatMode): String = when (mode) {
    RepeatMode.Off -> "Repeat off"
    RepeatMode.All -> "Repeating the queue"
    RepeatMode.One -> "Repeating this song"
}

/** The queue's top: where its songs come from, how many and how long, the lock, and more for the whole queue. */
@Composable
private fun QueueHeading(title: String, about: String, locked: Boolean, onLock: () -> Unit, onMore: () -> Unit) {
    val colors = Blazix.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // The lock as a key whose state shows: lit while open, when songs can be dragged and swiped out.
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (locked) colors.raised else colors.accent.copy(alpha = 0.18f)).clickable(onClick = onLock),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (locked) BlazixIcons.Lock else BlazixIcons.Unlock,
                if (locked) "Unlock the queue, to move and take out songs" else "Lock the queue",
                tint = if (locked) colors.muted else colors.accent,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(BlazixIcons.DotsUpright, "More for the queue", onMore)
    }
}

/** In place of the queue's top while songs are picked: how many, all or none, take them out, and more for them. */
@Composable
private fun PickedBar(count: Int, all: Boolean, onStop: () -> Unit, onAll: () -> Unit, onTakeOut: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(BlazixIcons.Close, "Stop picking", onStop)
        Text("$count picked", style = Blazix.type.title, modifier = Modifier.weight(1f).padding(start = 4.dp))
        IconButton(BlazixIcons.Check, if (all) "Pick none" else "Pick all", onAll, tint = if (all) Blazix.colors.accent else Blazix.colors.text)
        IconButton(BlazixIcons.Trash, "Take these out of the queue", onTakeOut)
        IconButton(BlazixIcons.DotsUpright, "More for these", onMore)
    }
}

/**
 * One song of the queue: its picture, lit with the playing mark when it is the one playing, its name and artist
 * and length, and its menu, with the handle to drag it while the queue is unlocked, or, while picking, a tick.
 * Swiped to the right it plays next, the one playing excepted; swiped to the left, unlocked, it is taken out.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    song: Item.Video,
    playing: Boolean,
    sounding: Boolean,
    picking: Boolean,
    picked: Boolean,
    locked: Boolean,
    handle: Modifier,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onMenu: () -> Unit,
    onPlayNext: () -> Unit,
    onTakeOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Blazix.colors
    val scope = rememberCoroutineScope()
    // The swipe outlives a move of the row in the list, so it reaches for what the row says now.
    val playNext by rememberUpdatedState(onPlayNext)
    val takeOut by rememberUpdatedState(onTakeOut)
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    val canPlayNext = !playing && !picking
    val canTakeOut = !playing && !picking && !locked
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        // What the swipe does shows under the row as it moves: play next from the left, take out from the right.
        if (offset.value != 0f) {
            val next = offset.value > 0f
            val ink = if (next) colors.accent else colors.text
            Row(
                Modifier.matchParentSize().background(if (next) colors.accent.copy(alpha = 0.16f) else colors.raised).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (next) Arrangement.Start else Arrangement.End,
            ) {
                Icon(if (next) BlazixIcons.Queue else BlazixIcons.Trash, null, tint = ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (next) "Play next" else "Take out", style = Blazix.type.label.copy(color = ink))
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offset.value }
                .background(colors.surface)
                .background(if (playing) colors.accent.copy(alpha = 0.10f) else Color.Transparent)
                .pointerInput(song.id, canPlayNext, canTakeOut) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val moved = offset.value
                            scope.launch {
                                when {
                                    moved > width * SWIPE_SHARE && canPlayNext -> {
                                        playNext()
                                        offset.animateTo(0f)
                                    }
                                    moved < -width * SWIPE_SHARE && canTakeOut -> {
                                        offset.animateTo(-width.toFloat(), tween(160))
                                        takeOut()
                                        offset.snapTo(0f)
                                    }
                                    else -> offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                        onHorizontalDrag = { change, amount ->
                            val target = (offset.value + amount).coerceIn(if (canTakeOut) -width.toFloat() else 0f, if (canPlayNext) width.toFloat() else 0f)
                            if (target != offset.value) {
                                change.consume()
                                scope.launch { offset.snapTo(target) }
                            }
                        },
                    )
                }
                .combinedClickable(onClick = onTap, onLongClick = onHold)
                .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(48.dp).clip(BlazixShapes.small).background(colors.raised)) {
                AsyncImage(song.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (playing) {
                    Box(Modifier.matchParentSize().background(colors.scrim.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Icon(if (sounding) BlazixIcons.Playing else BlazixIcons.Pause, if (sounding) "Playing" else "Paused", tint = colors.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(song.title, style = Blazix.type.label.copy(color = if (playing) colors.accent else colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(song.channelName, song.lengthSeconds?.let(::durationText)).joinToString(" · "),
                    style = Blazix.type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (picking) {
                Box(
                    Modifier.padding(end = 12.dp).size(24.dp).clip(CircleShape)
                        .background(if (picked) colors.accent else Color.Transparent)
                        .border(2.dp, if (picked) colors.accent else colors.muted, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (picked) Icon(BlazixIcons.Check, "Picked", tint = colors.onAccent, modifier = Modifier.size(15.dp))
                }
            } else {
                IconButton(BlazixIcons.DotsUpright, "More for this song", onMenu, tint = colors.muted)
                if (!locked) {
                    Box(handle.size(width = 36.dp, height = 48.dp), contentAlignment = Alignment.Center) {
                        Icon(BlazixIcons.Grip, "Drag to move", tint = colors.muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** A song of the radio after the queue: a tap plays it now, and its keys play it next or put it at the end of the queue. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RadioRow(song: Item.Video, onPlay: () -> Unit, onNext: () -> Unit, onAdd: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onPlay, onLongClick = onMenu).padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(song.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(BlazixShapes.small).background(colors.raised))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(song.title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(song.channelName, song.lengthSeconds?.let(::durationText)).joinToString(" · "), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(BlazixIcons.Queue, "Play next", onNext, tint = colors.muted)
        IconButton(BlazixIcons.QueueAdd, "Add to queue", onAdd, tint = colors.muted)
    }
}

/** For a moment along the bottom of the queue: what was just done, with Undo where it can be put back. */
@Composable
private fun WordBar(word: QueueWord, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    Row(
        modifier.padding(horizontal = 20.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(colors.raised).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(word.text, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (word.undo != null) {
            Text("Undo", style = Blazix.type.label.copy(color = colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onUndo).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/**
 * More for one song of the queue, or of the songs like these after it: like it, start its radio, play it next or
 * put it in the queue, save it to a playlist, download it, go to its artist, share it, or take it out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSongMenu(
    song: Item.Video,
    sheet: PlayerSheet,
    navigator: Navigator,
    index: Int,
    playing: Boolean,
    liked: Boolean,
    onSaid: (String) -> Unit,
    onTakeOut: () -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit,
) {
    val services = services
    var saving by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    if (saving) return SaveSheet(SavedVideo.from(song), onDismiss = onClose)
    if (downloading) return DownloadSheet(song, onClose = onClose)
    val inQueue = index >= 0
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AsyncImage(song.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(BlazixShapes.small).background(Blazix.colors.raised))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    song.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            MenuRow(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Take out of Liked" else "Like") {
                services.library.toggleLike(SavedVideo.from(song))
                onClose()
            }
            MenuRow(BlazixIcons.Mix, "Start radio") {
                sheet.startRadio(song)
                onClose()
            }
            if (!playing) {
                MenuRow(BlazixIcons.Queue, "Play next") {
                    if (inQueue) sheet.playSongNext(index) else sheet.playSongsNext(listOf(song))
                    onSaid("“${song.title}” plays next")
                    onClose()
                }
            }
            if (!inQueue) {
                MenuRow(BlazixIcons.QueueAdd, "Add to queue") {
                    sheet.addToQueue(song)
                    onSaid("Added “${song.title}” to the queue")
                    onClose()
                }
            }
            MenuRow(BlazixIcons.Save, "Save to a playlist") { saving = true }
            if (services.downloads != null) MenuRow(BlazixIcons.Offline, "Download") { downloading = true }
            song.channelId?.let { artist ->
                MenuRow(BlazixIcons.Person, "Go to the artist") {
                    onClose()
                    onLeave()
                    sheet.minimize()
                    navigator.open(Screen.MusicArtist(artist, song.channelName))
                }
            }
            MenuRow(BlazixIcons.Share, "Share") {
                services.share("https://music.youtube.com/watch?v=${song.id.value}")
                onClose()
            }
            if (inQueue && !playing) {
                MenuRow(BlazixIcons.Trash, "Take out of the queue") {
                    onTakeOut()
                    onClose()
                }
            }
        }
    }
}

/** More for the whole queue: save it to a playlist, download it, or clear it. A hold on a song picks songs from it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueMenu(canClear: Boolean, onSave: () -> Unit, onDownload: () -> Unit, onClear: () -> Unit, onClose: () -> Unit) {
    val services = services
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("The queue", style = Blazix.type.title, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            MenuEntry(BlazixIcons.Save, "Save the queue to a playlist", onClose, onSave)
            if (services.downloads != null) MenuEntry(BlazixIcons.Offline, "Download the queue", onClose, onDownload)
            if (canClear) MenuEntry(BlazixIcons.Trash, "Clear the queue", onClose, onClear)
        }
    }
}

/** More for the songs picked: play or shuffle them, play them next, save them, like them, or download them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickedMenu(
    count: Int,
    allLiked: Boolean,
    onPlay: (shuffle: Boolean) -> Unit,
    onNext: () -> Unit,
    onSave: () -> Unit,
    onLike: () -> Unit,
    onDownload: () -> Unit,
    onClose: () -> Unit,
) {
    val services = services
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(songsText(count), style = Blazix.type.title, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            if (count > 0) {
                MenuEntry(BlazixIcons.Play, "Play these", onClose) { onPlay(false) }
                MenuEntry(BlazixIcons.Shuffle, "Shuffle these", onClose) { onPlay(true) }
                MenuEntry(BlazixIcons.Queue, "Play next", onClose, onNext)
                MenuEntry(BlazixIcons.Plus, "Save to a playlist", onClose, onSave)
                MenuEntry(if (allLiked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (allLiked) "Take all out of Liked" else "Like all", onClose, onLike)
                if (services.downloads != null) MenuEntry(BlazixIcons.Offline, "Download these", onClose, onDownload)
            }
        }
    }
}

/** A menu row that closes its menu and then does what it says. */
@Composable
private fun MenuEntry(icon: ImageVector, title: String, close: () -> Unit, action: () -> Unit) {
    MenuRow(icon, title) {
        close()
        action()
    }
}

/** How long a word along the bottom of the queue stays. */
private const val WORD_MS = 4000L

/** How far across a swipe goes, as a share of the row, before it plays the song next or takes it out. */
private const val SWIPE_SHARE = 0.4f

/** Keys of the queue's own songs and of the radio's, apart, so a song is only dragged among the queue's. */
private const val SONG_KEY = "song:"
private const val RADIO_KEY = "radio:"

/** How near the top or bottom a dragged song scrolls the list, and how far each step goes, in pixels. */
private const val EDGE_PX = 140f
private const val SCROLL_STEP = 18f
