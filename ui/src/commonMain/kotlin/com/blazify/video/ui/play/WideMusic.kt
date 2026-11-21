package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedContent
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.SeekBarStyle
import com.blazify.video.core.music.Lyrics
import com.blazify.video.core.music.RepeatMode
import com.blazify.video.ui.blocks.DownloadSheet
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.downloadLabel
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.isActive

/*
 * The music player on a computer, laid out as a desktop music app: a bar across the foot of the window while a song
 * plays, and, opened, the song in the middle as a record turning on a player or as its square picture, with the
 * transport under it and its words and what plays next in panels beside it.
 */

/** How tall the music bar across the foot of a computer's window is. */
val MusicBarHeight = 84.dp

/**
 * The bar across the foot of the window while a song plays: the song with its heart, download and save on the
 * left; shuffle, previous, play, next and repeat over the song's progress in the middle, kept on the window's
 * middle line; the sleep timer, words, queue and sound on the right. A click on the song opens the player.
 */
@Composable
internal fun MusicBar(video: Item.Video, sheet: PlayerSheet, state: PlayerState, modifier: Modifier = Modifier) {
    val services = services
    val colors = Blazix.colors
    val playback = services.playback
    val library = rememberLibrary()
    var saving by remember { mutableStateOf(false) }
    var keeping by remember { mutableStateOf(false) }
    var sleeping by remember { mutableStateOf(false) }
    val liked = library.isLiked(video.id.value)
    Box(
        modifier
            .fillMaxWidth()
            .height(MusicBarHeight)
            .background(colors.surface)
            // A wash of warmth from the left, so the bar belongs to the song without the controls fighting it.
            .background(Brush.horizontalGradient(listOf(colors.accent.copy(alpha = 0.14f), colors.accent.copy(alpha = 0.04f), Color.Transparent))),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            // The song: the whole cell opens the player, the buttons in it take their own clicks first.
            val hover = remember { MutableInteractionSource() }
            Row(
                Modifier.weight(1f).fillMaxHeight().hoverable(hover).clickable(interactionSource = hover, indication = null) { sheet.expand() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    songPicture(video),
                    null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).shadow(6.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(colors.raised),
                )
                Column(Modifier.weight(1f, fill = false).padding(start = 14.dp, end = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(video.title, style = Blazix.type.title.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(video.channelName.orEmpty(), style = Blazix.type.caption.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BarIcon(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", lit = liked) {
                    services.library.toggleLike(SavedVideo.from(video))
                }
                if (services.downloads != null) {
                    val (label, kept) = downloadLabel(video.id.value)
                    BarIcon(if (kept) BlazixIcons.Check else BlazixIcons.Offline, label, lit = kept) { keeping = true }
                }
                BarIcon(BlazixIcons.QueueAdd, "Save to a playlist") { saving = true }
            }
            Column(Modifier.weight(1.6f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Transport(sheet, state, small = true)
                Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(durationText(state.positionMs / 1000), style = Blazix.type.caption.copy(fontSize = 12.sp), modifier = Modifier.width(44.dp))
                    SeekBar(state, playback::seekTo, Modifier.weight(1f), style = SeekBarStyle.Slim, onPage = true)
                    Text(
                        if (state.durationMs > 0) durationText(state.durationMs / 1000) else "",
                        style = Blazix.type.caption.copy(fontSize = 12.sp),
                        modifier = Modifier.width(44.dp).padding(start = 10.dp),
                    )
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                BarIcon(BlazixIcons.Moon, sleepLabel(sheet.sleep), lit = sheet.sleep != SleepTimer.Off) { sleeping = true }
                BarToggle(BlazixIcons.Lyrics, "Lyrics", sheet.lyricsShown && sheet.expanded) {
                    sheet.lyricsShown = true
                    sheet.expand()
                }
                BarToggle(BlazixIcons.Queue, "Queue", sheet.songsShown && sheet.expanded) {
                    sheet.songsShown = true
                    sheet.expand()
                }
                Volume(sheet, Modifier.width(150.dp))
            }
        }
    }
    if (saving) SaveSheet(SavedVideo.from(video), onDismiss = { saving = false })
    if (keeping) DownloadSheet(video, onClose = { keeping = false })
    if (sleeping) SleepTimerSheet(sheet, onClose = { sleeping = false })
}

/**
 * The song opened on a computer: a soft wash of its picture behind everything, the song in the middle as a record or
 * its picture, its name with a heart, the progress, the transport with a large play button, a row of labelled keys
 * and the sound; its words and what plays next open in panels on the right.
 */
@Composable
internal fun WideMusicPage(video: Item.Video, sheet: PlayerSheet, navigator: Navigator, state: PlayerState, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val services = services
    val colors = Blazix.colors
    val playback = services.playback
    val library = rememberLibrary()
    var saving by remember { mutableStateOf(false) }
    var keeping by remember { mutableStateOf(false) }
    var sleeping by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val lyrics by produceState<Lyrics?>(null, video.id) {
        value = offScreen {
            services.engine.music.lyrics(video.id.value, video.title, video.channelName.orEmpty(), video.publishedText, video.lengthSeconds ?: state.durationMs.takeIf { it > 0 }?.div(1000))
        }
    }
    val picture = songPicture(video)

    Box(modifier.fillMaxSize().background(colors.ground)) {
        // The song's own colours, blurred far out of shape, behind a veil of the page's ground.
        AnimatedContent(picture, transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) }, label = "wash") { shown ->
            AsyncImage(shown, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(120.dp).graphicsLayer { alpha = 0.6f })
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.ground.copy(alpha = 0.45f), colors.ground.copy(alpha = 0.78f), colors.ground.copy(alpha = 0.95f)))))
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(BlazixIcons.Down, "Back to the bar", 24.dp) { sheet.minimize() }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Now playing", style = Blazix.type.caption.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp))
                        val count = sheet.songs.ids.size
                        Text(
                            sheet.songsTitle ?: if (count > 1) "${sheet.songs.at + 1} of $count" else "Music",
                            style = Blazix.type.label.copy(color = colors.muted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RoundIcon(if (sheet.record) BlazixIcons.Album else BlazixIcons.Music, if (sheet.record) "Show the picture" else "Show a record", 22.dp) { sheet.record = !sheet.record }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val side = minOf(360.dp, maxHeight - 330.dp, maxWidth - 80.dp).coerceAtLeast(160.dp)
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedContent(sheet.record, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) }, label = "look") { record ->
                            if (record) {
                                RecordPlayer(picture, state.playing, side)
                            } else {
                                AsyncImage(
                                    picture,
                                    null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(side).shadow(28.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(colors.surface),
                                )
                            }
                        }
                        val liked = library.isLiked(video.id.value)
                        Row(Modifier.padding(top = 26.dp).widthIn(max = 560.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(video.title, style = Blazix.type.heading.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    video.channelName.orEmpty(),
                                    style = Blazix.type.body.copy(color = colors.muted, fontSize = 15.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clip(BlazixShapes.small).clickable(enabled = video.channelId != null) {
                                        video.channelId?.let { artist ->
                                            sheet.minimize()
                                            navigator.open(Screen.MusicArtist(artist, video.channelName))
                                        }
                                    },
                                )
                            }
                            RoundIcon(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", 22.dp, lit = liked) {
                                services.library.toggleLike(SavedVideo.from(video))
                            }
                            RoundIcon(BlazixIcons.DotsUpright, "More", 22.dp) { menu = true }
                        }
                        Column(Modifier.padding(top = 18.dp).widthIn(max = 560.dp).fillMaxWidth()) {
                            SeekBar(state, playback::seekTo, style = SeekBarStyle.Bold, onPage = true)
                            Row(Modifier.fillMaxWidth()) {
                                Text(durationText(state.positionMs / 1000), style = Blazix.type.caption)
                                Spacer(Modifier.weight(1f))
                                Text(if (state.durationMs > 0) durationText(state.durationMs / 1000) else "", style = Blazix.type.caption)
                            }
                        }
                        Box(Modifier.padding(top = 18.dp)) { Transport(sheet, state, small = false) }
                        Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Labelled(BlazixIcons.QueueAdd, "Playlist") { saving = true }
                            if (services.downloads != null) {
                                val (label, kept) = downloadLabel(video.id.value)
                                Labelled(if (kept) BlazixIcons.Check else BlazixIcons.Offline, if (kept) "Kept" else "Download", lit = kept, description = label) { keeping = true }
                            }
                            Labelled(BlazixIcons.Moon, if (sheet.sleep == SleepTimer.Off) "Timer" else sleepLabel(sheet.sleep), lit = sheet.sleep != SleepTimer.Off) { sleeping = true }
                            Labelled(BlazixIcons.Queue, "Queue", lit = sheet.songsShown) { sheet.songsShown = !sheet.songsShown }
                            Labelled(BlazixIcons.Lyrics, "Lyrics", lit = sheet.lyricsShown) { sheet.lyricsShown = !sheet.lyricsShown }
                        }
                        Volume(sheet, Modifier.padding(top = 18.dp, bottom = 24.dp).width(340.dp))
                    }
                }
            }
            AnimatedVisibility(sheet.lyricsShown, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                SidePanel(Modifier.width(440.dp)) {
                    PanelHeading("Lyrics", listOfNotNull(video.title, lyrics?.source).joinToString(" · "), onClose = { sheet.lyricsShown = false })
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val words = lyrics
                        if (words == null) {
                            Text("No words found for this song.", style = Blazix.type.body.copy(color = colors.muted), modifier = Modifier.align(Alignment.Center))
                        } else {
                            LyricsView(words, state.positionMs, state.durationMs, onSeek = playback::seekTo, centred = true)
                        }
                    }
                }
            }
            AnimatedVisibility(sheet.songsShown, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                SidePanel(Modifier.width(340.dp)) { QueuePanel(sheet) }
            }
        }
    }
    if (saving) SaveSheet(SavedVideo.from(video), onDismiss = { saving = false })
    if (keeping) DownloadSheet(video, onClose = { keeping = false })
    if (sleeping) SleepTimerSheet(sheet, onClose = { sleeping = false })
    if (menu) MusicMenuSheet(video, sheet, navigator, onSettings = onMore, onClose = { menu = false })
}

/** Shuffle, previous, play, next and repeat; small in the bar, with a large warm play button on the open player. */
@Composable
private fun Transport(sheet: PlayerSheet, state: PlayerState, small: Boolean) {
    val colors = Blazix.colors
    val playback = services.playback
    val mode = sheet.songs.repeatMode
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 10.dp else 14.dp)) {
        RoundIcon(BlazixIcons.Shuffle, if (sheet.shuffled) "Shuffle off" else "Shuffle", if (small) 18.dp else 26.dp, lit = sheet.shuffled) { sheet.shuffleUpNext(!sheet.shuffled) }
        RoundIcon(BlazixIcons.Previous, "Previous", if (small) 22.dp else 40.dp) {
            if (playback.state.value.positionMs > 3_000 || !sheet.hasPrevious) playback.seekTo(0) else sheet.previous()
        }
        val press = rememberPress()
        val play = if (small) 40.dp else 82.dp
        Box(
            Modifier
                .size(play)
                .pressScale(press, pressed = 0.92f)
                .shadow(if (small) 0.dp else 18.dp, CircleShape)
                .clip(CircleShape)
                .background(if (small) colors.text else colors.accent)
                .clickable(interactionSource = press, indication = null) { playback.toggle() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.playing) BlazixIcons.Pause else BlazixIcons.Play,
                if (state.playing) "Pause" else "Play",
                tint = if (small) colors.ground else colors.onAccent,
                modifier = Modifier.size(if (small) 20.dp else 40.dp),
            )
        }
        RoundIcon(BlazixIcons.Next, "Next", if (small) 22.dp else 40.dp) { sheet.advance() }
        // Off, then the whole queue, then this song, as in a music player; lit while it repeats.
        RoundIcon(if (mode == RepeatMode.One) BlazixIcons.LoopOne else BlazixIcons.Loop, repeatWords(mode), if (small) 18.dp else 26.dp, lit = mode != RepeatMode.Off) {
            sheet.repeatNext()
            playback.setLooping(sheet.looping)
        }
    }
}

/** The sound: a click on the speaker mutes and unmutes it, the slider sets its level. */
@Composable
private fun Volume(sheet: PlayerSheet, modifier: Modifier) {
    val playback = services.playback
    val state by playback.state.collectAsState()
    val colors = Blazix.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(if (state.muted || sheet.volume == 0f) BlazixIcons.VolumeOff else BlazixIcons.Volume, if (state.muted) "Unmute" else "Mute", 20.dp) {
            playback.setMuted(!state.muted)
        }
        SlimSlider(
            value = if (state.muted) 0f else sheet.volume,
            onChange = { level ->
                sheet.volume = level
                if (state.muted && level > 0f) playback.setMuted(false)
                playback.setFade(level)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** A thin slider: its track thickens and its knob shows under the pointer or while dragged, warm as it moves. */
@Composable
private fun SlimSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier) {
    val colors = Blazix.colors
    val change by rememberUpdatedState(onChange)
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val active = over || dragging
    val thick by animateFloatAsState(if (active) 6f else 4f, tween(120))
    val ink by animateColorAsState(if (active) colors.accent else colors.text, tween(120))
    Box(
        modifier
            .height(28.dp)
            .hoverable(hover)
            .pointingHand()
            .pointerInput(Unit) { detectTapGestures { at -> change((at.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { at -> dragging = true; change((at.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { pointer, _ ->
                    pointer.consume()
                    change((pointer.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .drawBehind {
                val height = thick.dp.toPx()
                val top = (size.height - height) / 2
                val corner = androidx.compose.ui.geometry.CornerRadius(height / 2)
                drawRoundRect(colors.text.copy(alpha = 0.2f), Offset(0f, top), Size(size.width, height), corner)
                drawRoundRect(ink, Offset(0f, top), Size(size.width * value.coerceIn(0f, 1f), height), corner)
                if (active) drawCircle(colors.text, 7.dp.toPx(), Offset(size.width * value.coerceIn(0f, 1f), size.height / 2))
            },
    )
}

/** The songs lined up: where they come from, then each with its picture, the one playing lit; a click plays one. */
@Composable
private fun QueuePanel(sheet: PlayerSheet) {
    val colors = Blazix.colors
    val songs = sheet.songList
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (sheet.songs.at > 2) list.scrollToItem(sheet.songs.at - 1) }
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Playing from", style = Blazix.type.caption)
            Text(sheet.songsTitle ?: "Your queue", style = Blazix.type.title.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RoundIcon(BlazixIcons.Close, "Close the queue", 20.dp) { sheet.songsShown = false }
    }
    if (songs.isEmpty()) {
        Text("Songs you line up show here.", style = Blazix.type.body.copy(color = colors.muted), modifier = Modifier.padding(18.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(songs, key = { index, song -> "${song.id.value}:$index" }) { index, song ->
            val now = index == sheet.songs.at
            val hover = remember { MutableInteractionSource() }
            val lit by hover.collectIsHoveredAsState()
            val fill by animateColorAsState(
                when {
                    now -> colors.raised
                    lit -> colors.surface
                    else -> Color.Transparent
                },
                tween(120),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(fill)
                    .hoverable(hover)
                    .clickable { if (!now) sheet.playSongAt(index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
                    AsyncImage(songPicture(song), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    if (now) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                        Icon(BlazixIcons.Playing, "Playing", tint = colors.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        song.title,
                        style = Blazix.type.label.copy(color = if (now) colors.accent else colors.text, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(song.channelName.orEmpty(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                song.lengthSeconds?.let { Text(durationText(it), style = Blazix.type.caption) }
            }
        }
    }
}

/**
 * The song as a record on a player: a black disc with fine grooves and a sheen, the song's picture as its label,
 * turning while it plays and coming to rest when paused, under a tone arm that lowers onto it as it plays.
 */
@Composable
private fun RecordPlayer(picture: String?, playing: Boolean, side: Dp) {
    val moving = Blazix.appearance.motion != MotionLevel.Off
    val turn = remember { Animatable(0f) }
    LaunchedEffect(playing, moving) {
        if (!playing || !moving) return@LaunchedEffect
        while (isActive) {
            turn.animateTo(turn.value + 360f, tween(TURN_MS, easing = LinearEasing))
            turn.snapTo(turn.value % 360f)
        }
    }
    val arm by animateFloatAsState(if (playing) 0f else -22f, tween(700))
    Box(Modifier.size(side * 1.12f, side), contentAlignment = Alignment.CenterStart) {
        // The turn is read as the disc is drawn, not while composing, so it spins without building the player again each frame.
        Box(Modifier.size(side).shadow(30.dp, CircleShape).clip(CircleShape).graphicsLayer { rotationZ = turn.value }) {
            Canvas(Modifier.fillMaxSize()) {
                val centre = Offset(size.width / 2, size.height / 2)
                val radius = size.minDimension / 2
                drawCircle(Color(0xFF0C0C0C), radius, centre)
                // The grooves, fine rings a little lighter than the disc.
                var ring = radius * 0.96f
                while (ring > radius * 0.42f) {
                    drawCircle(Color.White.copy(alpha = 0.035f), ring, centre, style = Stroke(1f))
                    ring -= radius * 0.028f
                }
                // A sheen across the disc that turns with it, as light catches a record.
                rotate(35f, centre) {
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.12f to Color.White.copy(alpha = 0.10f),
                            0.25f to Color.Transparent,
                            0.5f to Color.Transparent,
                            0.62f to Color.White.copy(alpha = 0.08f),
                            0.75f to Color.Transparent,
                            1f to Color.Transparent,
                            center = centre,
                        ),
                        radius,
                        centre,
                    )
                }
            }
            AsyncImage(
                picture,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).size(side * 0.4f).clip(CircleShape).background(Blazix.colors.surface),
            )
            Box(Modifier.align(Alignment.Center).size(10.dp).clip(CircleShape).background(Color(0xFFD9D9D9)))
        }
        // The tone arm, from its pivot up and to the right of the disc, lowered onto the grooves while it plays.
        Canvas(Modifier.size(side * 1.12f, side)) {
            val pivot = Offset(size.width * 0.93f, size.height * 0.08f)
            rotate(arm, pivot) {
                val elbow = Offset(size.width * 0.9f, size.height * 0.62f)
                val head = Offset(size.width * 0.74f, size.height * 0.78f)
                drawLine(Color(0xFFBDBDBD), pivot, elbow, strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFBDBDBD), elbow, head, strokeWidth = 5f, cap = StrokeCap.Round)
                rotate(-30f, head) {
                    drawRoundRect(Color(0xFF8E8E8E), Offset(head.x - 9f, head.y - 4f), Size(26f, 14f), androidx.compose.ui.geometry.CornerRadius(3f))
                }
            }
            drawCircle(Color(0xFF2A2A2A), 22f, pivot)
            drawCircle(Color(0xFFCFCFCF), 14f, pivot)
            drawCircle(Color(0xFF5A5A5A), 5f, pivot)
        }
    }
}

/** A panel down the right of the open player, a little darker than it. */
@Composable
private fun SidePanel(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Row(modifier.fillMaxHeight()) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(Blazix.colors.line))
        Column(Modifier.fillMaxSize().background(Blazix.colors.ground.copy(alpha = 0.55f)), content = content)
    }
}

@Composable
private fun PanelHeading(title: String, about: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.heading.copy(fontSize = 20.sp))
            Text(about, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RoundIcon(BlazixIcons.Close, "Close", 20.dp, onClick = onClose)
    }
}

/** A round icon button whose circle lightens under the pointer and gives a little when pressed; warm when [lit]. */
@Composable
private fun RoundIcon(icon: ImageVector, label: String, size: Dp, lit: Boolean = false, onClick: () -> Unit) {
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (over) Blazix.colors.text.copy(alpha = 0.08f) else Color.Transparent, tween(120))
    Box(
        Modifier
            .size(size + 18.dp)
            .pressScale(press, pressed = 0.9f)
            .clip(CircleShape)
            .background(fill)
            .hoverable(hover)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (lit) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(size))
    }
}

/** A small icon in the bar. */
@Composable
private fun BarIcon(icon: ImageVector, label: String, lit: Boolean = false, onClick: () -> Unit) = RoundIcon(icon, label, 20.dp, lit, onClick)

/** A key in the bar with its word beside it, warm while what it opens is open. */
@Composable
private fun BarToggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val ink = if (on) Blazix.colors.accent else Blazix.colors.text
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (over) Blazix.colors.text.copy(alpha = 0.08f) else Color.Transparent, tween(120))
    Row(
        Modifier.height(36.dp).clip(BlazixShapes.pill).background(fill).hoverable(hover).clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(label, style = Blazix.type.label.copy(color = ink))
    }
}

/** A key under the transport with its word under it, warm while what it does is on. */
@Composable
private fun Labelled(icon: ImageVector, label: String, lit: Boolean = false, description: String? = null, onClick: () -> Unit) {
    val ink = if (lit) Blazix.colors.accent else Blazix.colors.muted
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (over) Blazix.colors.text.copy(alpha = 0.07f) else Color.Transparent, tween(120))
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(12.dp)).background(fill).hoverable(hover).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, description ?: label, tint = ink, modifier = Modifier.size(24.dp))
        Text(label, style = Blazix.type.caption.copy(color = ink, fontSize = 11.sp), maxLines = 1)
    }
}

/** The song's largest picture: songs come with square ones, and the largest is sharp at the player's size. */
private fun songPicture(video: Item.Video): String? = video.thumbnails.maxByOrNull { it.width ?: 0 }?.url ?: video.picture

/** One turn of the record, a little slower than a real one, which reads better on a screen. */
private const val TURN_MS = 4_000
