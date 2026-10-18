package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.look.SeekBarStyle
import com.blazify.video.core.music.Lyrics
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * A song in the player, laid out as a music player: its square picture, its name
 * with a heart, its artists, a bold seek bar, then shuffle, previous, play, next
 * and repeat, and under them the queue, the words and more. The song's own radio
 * plays on after it. The words show in place of the picture, lighting up in time
 * when they are timed.
 */
@Composable
internal fun MusicPage(video: Item.Video, sheet: PlayerSheet, navigator: Navigator, state: PlayerState, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val services = services
    val colors = Blazix.colors
    val playback = services.playback
    val library = rememberLibrary()
    var words by remember(video.id) { mutableStateOf(false) }
    var queue by remember { mutableStateOf(false) }

    // After the songs asked for, the song's radio plays on, endlessly.
    LaunchedEffect(video.id) {
        if (sheet.upNext.isNotEmpty()) return@LaunchedEffect
        val radio = offScreen { services.engine.music.radio(video.id.value) } ?: return@LaunchedEffect
        val after = radio.songs.filter { it.id != video.id }.map { it.toVideo() }
        sheet.upNext = if (sheet.shuffled) after.shuffled() else after
    }
    val lyrics by produceState<Lyrics?>(null, video.id) {
        value = offScreen {
            services.engine.music.lyrics(video.id.value, video.title, video.channelName.orEmpty(), video.publishedText, video.lengthSeconds ?: state.durationMs.takeIf { it > 0 }?.div(1000))
        }
    }

    Column(
        modifier
            .fillMaxSize()
            // Solid first, so the video playing underneath never shows through the warm top.
            .background(colors.ground)
            .background(Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.32f), colors.ground, colors.ground)))
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PageButton(BlazixIcons.Down, "Minimise") { sheet.minimize() }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PLAYING", style = Blazix.type.caption.copy(letterSpacing = 1.5.sp))
                Text(video.publishedText ?: "Music", style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val menu = LocalItemMenu.current
            PageButton(BlazixIcons.Dots, "More") { menu?.invoke(video) ?: onMore() }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            AnimatedContent(
                targetState = words && lyrics != null,
                transitionSpec = { fadeIn(tween(250)).togetherWith(fadeOut(tween(200))) },
                label = "art-or-words",
            ) { showWords ->
                if (showWords) {
                    LyricsView(lyrics!!, state.positionMs) { ms -> playback.seekTo(ms) }
                } else {
                    AsyncImage(
                        video.picture,
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(side)
                            .aspectRatio(1f)
                            .shadow(24.dp, ART_SHAPE)
                            .clip(ART_SHAPE)
                            .background(colors.surface)
                            .clickable(enabled = lyrics != null) { words = true },
                    )
                }
            }
        }
        val liked = library.isLiked(video.id.value)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(video.title, style = Blazix.type.heading.copy(fontSize = 22.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    video.channelName.orEmpty(),
                    style = Blazix.type.body.copy(color = colors.text.copy(alpha = 0.7f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(enabled = video.channelId != null) {
                        video.channelId?.let { artist ->
                            sheet.minimize()
                            navigator.open(Screen.MusicArtist(artist, video.channelName))
                        }
                    },
                )
            }
            PageButton(if (liked) BlazixIcons.HeartFilled else BlazixIcons.Heart, if (liked) "Liked" else "Like", tint = if (liked) colors.accent else colors.text) {
                services.library.toggleLike(SavedVideo.from(video))
            }
        }
        Spacer(Modifier.height(10.dp))
        SeekBar(state, playback::seekTo, style = SeekBarStyle.Bold, onPage = true)
        Row(Modifier.fillMaxWidth()) {
            Text(durationText(state.positionMs / 1000), style = Blazix.type.caption)
            Spacer(Modifier.weight(1f))
            Text(if (state.durationMs > 0) durationText(state.durationMs / 1000) else "", style = Blazix.type.caption)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PageButton(BlazixIcons.Shuffle, if (sheet.shuffled) "Shuffle off" else "Shuffle", tint = if (sheet.shuffled) colors.accent else colors.text) {
                sheet.shuffleUpNext(!sheet.shuffled)
            }
            PageButton(BlazixIcons.Previous, "Previous", size = 30) {
                if (playback.state.value.positionMs > 3_000 || !sheet.hasPrevious) playback.seekTo(0) else sheet.previous()
            }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(colors.accent).clickable { playback.toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (state.playing) BlazixIcons.Pause else BlazixIcons.Play, if (state.playing) "Pause" else "Play", tint = colors.onAccent, modifier = Modifier.size(32.dp))
            }
            PageButton(BlazixIcons.Next, "Next", size = 30) { sheet.advance() }
            PageButton(BlazixIcons.Loop, if (sheet.looping) "Repeat off" else "Repeat this song", tint = if (sheet.looping) colors.accent else colors.text) {
                sheet.looping = !sheet.looping
                playback.setLooping(sheet.looping)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            PageLabelButton(BlazixIcons.Queue, "Up next") { queue = true }
            PageLabelButton(BlazixIcons.Lyrics, if (lyrics == null) "No words" else if (words) "Picture" else "Words", enabled = lyrics != null) { words = !words }
            PageLabelButton(BlazixIcons.Moon, sheet.sleep.label.takeIf { it != "Off" } ?: "Sleep") { onMore() }
        }
    }
    if (queue) QueueSheet(sheet, onClose = { queue = false })
}

private val ART_SHAPE = RoundedCornerShape(20.dp)

@Composable
private fun PageButton(icon: ImageVector, label: String, size: Int = 24, tint: androidx.compose.ui.graphics.Color = Blazix.colors.text, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(size.dp))
    }
}

@Composable
private fun PageLabelButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (enabled) Blazix.colors.text else Blazix.colors.faint
    Column(
        Modifier.clip(BlazixShapes.small).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))
        Text(label, style = Blazix.type.caption.copy(color = ink))
    }
}

/**
 * The words of the song. Timed lines light up as they are sung and keep the one
 * being sung in view; a tap on a line jumps the song there. Untimed words scroll
 * as they are.
 */
@Composable
private fun LyricsView(lyrics: Lyrics, positionMs: Long, onSeek: (Long) -> Unit) {
    val colors = Blazix.colors
    val list = rememberLazyListState()
    if (lyrics.synced) {
        val now = lyrics.lines.indexOfLast { it.atMs <= positionMs + LEAD_MS }.coerceAtLeast(0)
        LaunchedEffect(now) { list.animateScrollToItem((now - 2).coerceAtLeast(0)) }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(lyrics.lines) { index, line ->
                val sung = index == now
                Text(
                    line.text.ifBlank { "♪" },
                    style = Blazix.type.heading.copy(
                        fontSize = 22.sp,
                        fontWeight = if (sung) FontWeight.Bold else FontWeight.Medium,
                        color = if (sung) colors.text else colors.text.copy(alpha = if (index < now) 0.35f else 0.5f),
                    ),
                    modifier = Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { onSeek(line.atMs) }.padding(vertical = 2.dp),
                )
            }
            lyrics.source?.let { from -> item { Text("Words from $from", style = Blazix.type.caption, modifier = Modifier.padding(top = 16.dp)) } }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
            item {
                Text(lyrics.text.orEmpty(), style = Blazix.type.body.copy(fontSize = 17.sp, lineHeight = 26.sp))
                lyrics.source?.let { from -> Text(from, style = Blazix.type.caption, modifier = Modifier.padding(top = 16.dp)) }
            }
        }
    }
}

/** Lines light up a moment early, so the eye is there as the word is sung. */
private const val LEAD_MS = 300L

/** What plays next: the songs asked for, then the radio; a tap plays one now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(sheet: PlayerSheet, onClose: () -> Unit) {
    val coming = (sheet.queue + sheet.upNext).distinctBy { it.id }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false), containerColor = Blazix.colors.surface) {
        Text("Up next", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        Text(
            if (sheet.queue.isEmpty()) "Songs like this one, without end" else "${sheet.queue.size} asked for, then songs like these",
            style = Blazix.type.caption,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().widthIn(max = 640.dp), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(coming, key = { _, video -> video.id.value }) { _, video ->
                Row(
                    Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable {
                        sheet.open(video)
                        onClose()
                    }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(video.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(BlazixShapes.small).background(Blazix.colors.raised))
                    Column(Modifier.weight(1f)) {
                        Text(video.title, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(video.channelName.orEmpty(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    video.lengthSeconds?.let { Text(durationText(it), style = Blazix.type.caption, textAlign = TextAlign.End) }
                }
            }
        }
    }
}
