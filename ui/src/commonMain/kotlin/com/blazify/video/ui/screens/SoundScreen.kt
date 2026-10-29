package com.blazify.video.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.SoundPage
import com.blazify.video.core.library.SavedSound
import com.blazify.video.core.video.Image
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.ShortTile
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.onThisDevice
import com.blazify.video.ui.theme.Blazix
import kotlinx.coroutines.launch

/**
 * A sound of short videos, as the service's app shows it: its picture over a soft wash of itself, its
 * name in full, who made it and how many shorts use it; a preview to listen to, Save, Share and more;
 * then every short made with it, which play one after another from the one tapped.
 */
@Composable
fun SoundScreen(screen: Screen.Sound, navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val playback = services.playback.onThisDevice
    val scope = rememberCoroutineScope()
    var page by rememberKept("page", screen.key) { mutableStateOf<SoundPage?>(null) }
    val shorts = rememberPaged(
        "sound",
        screen.key,
        first = {
            // A saved key that no longer opens is looked up again from the short it was found on.
            val found = services.engine.shorts.sound(screen.key)
                ?: services.engine.shorts.details(screen.fromShort)?.sound?.let { services.engine.shorts.sound(it.pageKey) }
            page = found
            found?.shorts
        },
        more = { services.engine.shorts.moreWithSound(it) },
    )
    val title = page?.title ?: screen.title
    val picture = page?.picture ?: screen.picture
    // The preview is the video the sound comes from; a sound made for a short is that short's own.
    val previewId = page?.sourceId ?: screen.fromShort
    val state by playback.state.collectAsState()
    val previewing = state.id == previewId && state.playing
    val leaving by rememberUpdatedState(previewId)
    DisposableEffect(Unit) {
        // Leaving stops the preview, but never a short video that has already taken the player back:
        // going back to Shorts loads its short before this page is gone.
        onDispose { if (playback.state.value.id == leaving && navigator.shortPlaying == null) playback.pause() }
    }
    val saved = library.isSoundSaved(screen.key)
    val link = "https://youtube.com/source/$previewId/shorts"
    var menu by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        GridCells.Fixed(3),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item("head", span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth()) {
                // The sound's own picture, blurred and darkened, behind its page's top.
                Thumbnail(picture, Modifier.matchParentSize().blur(36.dp), shape = RectangleShape)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Blazix.colors.ground))))
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(BlazixIcons.Back, "Back", { navigator.back() })
                        Spacer(Modifier.weight(1f))
                        IconButton(BlazixIcons.Share, "Share", { services.share(link) })
                        IconButton(BlazixIcons.Dots, "More", { menu = true })
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(picture, Modifier.size(112.dp), shape = RoundedCornerShape(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(title, style = Blazix.type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            page?.artist?.let { artist ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    page?.artistPicture?.let { Thumbnail(it, Modifier.size(20.dp), shape = CircleShape) }
                                    Text(artist, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            page?.countText?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.muted), maxLines = 1) }
                        }
                    }
                    Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionPill(if (previewing) BlazixIcons.Pause else BlazixIcons.Play, if (previewing) "Pause" else "Preview", {
                            if (state.id == previewId) {
                                playback.toggle()
                            } else {
                                playback.load(previewId, 0, loop = true)
                                playback.setMuted(false)
                            }
                        }, on = previewing)
                        ActionPill(if (saved) BlazixIcons.SaveFilled else BlazixIcons.Save, if (saved) "Saved" else "Save", {
                            services.library.toggleSound(SavedSound(screen.key, title, page?.artist, picture, screen.fromShort))
                        }, on = saved)
                    }
                }
            }
        }
        val ids = shorts.items.filterIsInstance<Item.Video>().map { it.id.value }
        items(shorts.items.filterIsInstance<Item.Video>(), key = { it.id.value }) { short ->
            ShortTile(short, { navigator.open(Screen.Shorts(short.id.value, fixed = ids.dropWhile { it != short.id.value })) }, fill = true)
            if (short.id.value == ids.lastOrNull() && shorts.hasMore) LaunchedEffect(Unit) { shorts.loadMore() }
        }
        if (shorts.failed && shorts.items.isEmpty()) {
            item("failed", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("This sound's short videos couldn't load.", style = Blazix.type.body)
                    PrimaryButton("Try again", onClick = { scope.launch { shorts.retry() } })
                }
            }
        }
    }
    if (menu) SoundMenu(title, page?.sourceId, link, navigator, onClose = { menu = false })
}

/** More for a sound: the song it comes from in full, its link, and sharing it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundMenu(title: String, sourceId: String?, link: String, navigator: Navigator, onClose: () -> Unit) {
    val services = services
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            sourceId?.let(VideoId::of)?.let { id ->
                MenuRow(BlazixIcons.Music, "Play the full video") {
                    navigator.player.open(
                        Item.Video(
                            id, title, null, null, null, null, null, listOf(Image("https://i.ytimg.com/vi/${id.value}/hqdefault.jpg", null, null)),
                            isLive = false, isShort = false, badges = emptyList(),
                        ),
                    )
                    onClose()
                }
            }
            MenuRow(BlazixIcons.Link, "Copy link") {
                clipboard.setText(AnnotatedString(link))
                onClose()
            }
            MenuRow(BlazixIcons.Share, "Share") {
                services.share(link)
                onClose()
            }
        }
    }
}

/** The sounds the person saved from short videos, newest first, each opening its page. */
@Composable
fun SavedSoundsScreen(navigator: Navigator) {
    val services = services
    val sounds = rememberLibrary().sounds
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Saved sounds", onBack = { navigator.back() })
        if (sounds.isEmpty()) {
            Text(
                "Sounds you save from short videos show here.",
                style = Blazix.type.body.copy(color = Blazix.colors.muted),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(sounds, key = { it.key }) { sound ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { navigator.open(Screen.Sound(sound.key, sound.title, sound.picture, sound.fromShort)) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Thumbnail(sound.picture, Modifier.size(56.dp), shape = RoundedCornerShape(8.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(sound.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        sound.artist?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.muted), maxLines = 1) }
                    }
                    IconButton(BlazixIcons.Trash, "Remove from saved sounds", { services.library.toggleSound(sound) }, tint = Blazix.colors.muted)
                }
            }
        }
    }
}
