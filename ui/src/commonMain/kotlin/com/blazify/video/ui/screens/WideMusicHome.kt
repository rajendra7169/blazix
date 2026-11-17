package com.blazify.video.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.music.MusicCard
import com.blazify.video.core.music.MusicKind
import com.blazify.video.core.music.MusicShelf
import com.blazify.video.core.music.Song
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.localHour
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.blazify_people
import org.jetbrains.compose.resources.imageResource

/*
 * The music side on a computer, laid out as a desktop music app: a greeting with Play and Shuffle over a fan of
 * covers, then shelves of songs three columns wide that page sideways, and rows of albums and playlists with arrows.
 */

/**
 * The top of the music side: a greeting, who it is for, and Play and Shuffle of the first songs, over Blazify's own
 * picture of people listening across its name, as Blazify's desktop app opens. The picture comes in from the right and
 * fades out under the words, so they are never read against it.
 */
@Composable
internal fun MusicHero(songs: List<Song>, navigator: Navigator, onSearch: () -> Unit) {
    val colors = Blazix.colors
    val name = rememberAccount()?.name
    val people = imageResource(Res.drawable.blazify_people)
    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .background(Brush.linearGradient(listOf(colors.accent.copy(alpha = 0.30f), colors.accent.copy(alpha = 0.06f), Color.Transparent))),
    ) {
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.36f to Color.Transparent, 0.62f to Color.Black), blendMode = BlendMode.DstIn)
                },
        ) {
            // Covering the hero's height, anchored right and lifted a little, so the faces sit across the middle of
            // the name; a wider window shows more of the people, never a bigger or smaller crowd.
            val scale = size.height * PEOPLE_COVER / people.height
            val drawn = IntSize((people.width * scale).toInt(), (people.height * scale).toInt())
            drawImage(
                people,
                dstOffset = IntOffset(size.width.toInt() - drawn.width, -(size.height * 0.08f).toInt()),
                dstSize = drawn,
                alpha = 0.95f,
                filterQuality = FilterQuality.Medium,
            )
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 36.dp).width(440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(greeting(), style = Blazix.type.label.copy(color = colors.accent, fontWeight = FontWeight.Bold))
            Text(
                name?.let { "$it's music" } ?: "Your music",
                style = Blazix.type.heading.copy(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Pick up where you left off, or let it choose for you.", style = Blazix.type.body.copy(color = colors.muted))
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroButton(BlazixIcons.Play, "Play", filled = true, enabled = songs.isNotEmpty()) { navigator.player.playSongs(songs, title = "Your music") }
                HeroButton(BlazixIcons.Shuffle, "Shuffle", filled = false, enabled = songs.isNotEmpty()) { navigator.player.playSongs(songs, shuffle = true, title = "Your music") }
                HeroButton(BlazixIcons.Search, "Search music", filled = false, enabled = true, onClick = onSearch)
            }
        }
    }
}

@Composable
private fun HeroButton(icon: ImageVector, label: String, filled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(
        when {
            filled -> if (over) colors.accent.copy(alpha = 0.88f) else colors.accent
            over -> colors.text.copy(alpha = 0.1f)
            else -> Color.Transparent
        },
        tween(120),
    )
    Row(
        Modifier
            .height(46.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(fill)
            .then(if (filled) Modifier else Modifier.border(1.dp, colors.text.copy(alpha = 0.25f), BlazixShapes.pill))
            .hoverable(hover)
            .clickable(enabled = enabled, interactionSource = press, indication = null, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ink = if (filled) colors.onAccent else colors.text
        Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(label, style = Blazix.type.label.copy(color = ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
    }
}

/** A shelf's heading with Play all and, when there is more than fits, arrows to page through it. */
@Composable
private fun ShelfHeading(title: String, onPlayAll: (() -> Unit)?, canBack: Boolean, canOn: Boolean, onBack: () -> Unit, onOn: () -> Unit, onMore: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = Blazix.type.heading.copy(fontSize = 22.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        onMore?.let { Text("Show all", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = it).padding(horizontal = 12.dp, vertical = 8.dp)) }
        onPlayAll?.let { play ->
            Row(
                Modifier.height(34.dp).clip(BlazixShapes.pill).background(Blazix.colors.accent).clickable(onClick = play).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(BlazixIcons.Play, null, tint = Blazix.colors.onAccent, modifier = Modifier.size(16.dp))
                Text("Play all", style = Blazix.type.label.copy(color = Blazix.colors.onAccent, fontWeight = FontWeight.SemiBold))
            }
        }
        if (canBack || canOn) {
            Arrow(BlazixIcons.Back, "Back", canBack, onBack)
            Arrow(BlazixIcons.Forward, "On", canOn, onOn)
        }
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Blazix.colors.surface).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (enabled) Blazix.colors.text else Blazix.colors.faint, modifier = Modifier.size(18.dp))
    }
}

/** Songs three columns wide and [ROWS] down, a page at a time; the arrows slide to the next page. */
@Composable
internal fun WideSongShelf(shelf: MusicShelf, navigator: Navigator, wholeList: Boolean = false) {
    val songs = shelf.songs
    val perPage = COLUMNS * ROWS
    val pages = if (wholeList) 1 else (songs.size + perPage - 1) / perPage
    var page by remember(shelf) { mutableIntStateOf(0) }
    val play: (Int) -> Unit = { at -> navigator.player.playSongs(songs, from = at, title = shelf.title.ifBlank { null }) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShelfHeading(
            shelf.title,
            onPlayAll = if (songs.size > 1) ({ play(0) }) else null,
            canBack = page > 0,
            canOn = page < pages - 1,
            onBack = { page-- },
            onOn = { page++ },
            onMore = shelf.moreId?.let { more -> { navigator.open(com.blazify.video.ui.frame.Screen.MusicMore(more, shelf.title)) } },
        )
        AnimatedContent(
            page,
            transitionSpec = {
                val on = targetState > initialState
                (slideInHorizontally(tween(300)) { if (on) it / 6 else -it / 6 } + fadeIn(tween(300)))
                    .togetherWith(slideOutHorizontally(tween(250)) { if (on) -it / 6 else it / 6 } + fadeOut(tween(200)))
            },
            label = "songs-page",
        ) { shown ->
            val first = if (wholeList) 0 else shown * perPage
            val onPage = if (wholeList) songs else songs.drop(first).take(perPage)
            val down = if (wholeList) (onPage.size + COLUMNS - 1) / COLUMNS else ROWS
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(COLUMNS) { column ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(down) { row ->
                            // Down each column first, as the service lists its picks.
                            val at = column * down + row
                            onPage.getOrNull(at)?.let { song -> WideSongRow(song) { play(first + at) } } ?: Spacer(Modifier.height(SONG_ROW))
                        }
                    }
                }
            }
        }
    }
}

/** A song in a shelf: its picture, which shows a play button under the pointer, its name and artists, and its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideSongRow(song: Song, onPlay: () -> Unit) {
    val colors = Blazix.colors
    val menu = LocalItemMenu.current
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (over) colors.surface else Color.Transparent, tween(120))
    Row(
        Modifier
            .fillMaxWidth()
            .height(SONG_ROW)
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .hoverable(hover)
            .combinedClickable(onClick = onPlay, onLongClick = menu?.let { open -> { open(song.toVideo()) } })
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
            AsyncImage(song.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            val shown by animateFloatAsState(if (over) 1f else 0f, tween(120))
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }.background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Play, "Play", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(song.title, style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artistNames, style = Blazix.type.caption.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (menu != null) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable { menu(song.toVideo()) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(BlazixIcons.DotsUpright, "More", tint = if (over) colors.text else colors.faint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Albums, playlists and artists in a row, with arrows that move it a window's width at a time. */
@Composable
internal fun WideCardShelf(shelf: MusicShelf, navigator: Navigator, showTitle: Boolean) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val step = constraints.maxWidth * 0.8f
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showTitle) {
                ShelfHeading(
                    shelf.title,
                    onPlayAll = null,
                    canBack = list.canScrollBackward,
                    canOn = list.canScrollForward,
                    onBack = { scope.launch { list.animateScrollBy(-step) } },
                    onOn = { scope.launch { list.animateScrollBy(step) } },
                    onMore = shelf.moreId?.let { more -> { navigator.open(com.blazify.video.ui.frame.Screen.MusicMore(more, shelf.title)) } },
                )
            }
            LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(shelf.cards.distinctBy { "${it.kind}:${it.id}" }, key = { "${it.kind}:${it.id}" }) { card -> WideMusicTile(card) { navigator.open(card, shelf.cards, shelf.title.ifBlank { null }) } }
            }
        }
    }
}

/** A tile on a computer: larger, lifting a little under the pointer, with a play button on its picture. */
@Composable
private fun WideMusicTile(card: MusicCard, onClick: () -> Unit) {
    val colors = Blazix.colors
    val round = card.kind == MusicKind.Artist
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val press = rememberPress()
    Column(
        Modifier
            .width(WIDE_TILE)
            .pressScale(press)
            .clip(RoundedCornerShape(12.dp))
            .hoverable(hover)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(Modifier.size(WIDE_TILE)) {
            AsyncImage(
                card.picture,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(if (round) CircleShape else RoundedCornerShape(12.dp)).background(colors.surface),
            )
            if (!round) {
                // A play button rises into the corner of the picture under the pointer.
                val shown by animateFloatAsState(if (over) 1f else 0f, tween(150))
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .graphicsLayer { alpha = shown; scaleX = 0.7f + 0.3f * shown; scaleY = 0.7f + 0.3f * shown; translationY = (1f - shown) * 12f }
                        .size(44.dp)
                        .shadow(10.dp, CircleShape)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BlazixIcons.Play, "Open", tint = colors.onAccent, modifier = Modifier.size(22.dp))
                }
            }
        }
        Text(
            card.title,
            style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start,
        )
        card.subtitle?.let { Text(it, style = Blazix.type.caption.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** "Good morning" and so on, by the hour here. */
private fun greeting(): String = when (localHour()) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Good night"
}

private const val COLUMNS = 3
private const val ROWS = 4
/** How much taller than the hero the picture is drawn, so its lifted top and its foot both stay out of sight. */
private const val PEOPLE_COVER = 1.12f
private val SONG_ROW = 64.dp
private val WIDE_TILE = 184.dp
