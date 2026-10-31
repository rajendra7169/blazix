package com.blazify.video.ui.blocks

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.ui.frame.rememberLibrary
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalWindowInfo
import com.blazify.video.ui.play.HOVER_PREVIEW_MS
import com.blazify.video.ui.play.hoverPreview
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import com.blazify.video.ui.play.onThisDevice
import com.blazify.video.ui.frame.services
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Item
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.LocalPreview
import com.blazify.video.ui.play.PreviewLayer
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * A video given the whole width: big picture, then its title and details.
 * [edgeToEdge] runs the picture from one side of the screen to the other, for
 * feeds; the words keep the page's margin.
 */
@Composable
fun VideoCard(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier, why: String? = null, edgeToEdge: Boolean = false) {
    val press = rememberPress()
    FindOnPress(press, video)
    Column(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .combinedClickable(interactionSource = press, indication = null, onClick = picking(video, onClick), onLongClick = holding(video)),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val previewing = LocalPreview.current == video.id.value
        val shown = shownPicture(video.id.value, video.picture)
        Thumbnail(
            video.pictureAcross(LocalWindowInfo.current.containerSize.width, shown),
            Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            fallback = shown,
            shape = if (edgeToEdge) RectangleShape else BlazixShapes.card,
            corner = video.cornerLabel().takeIf { !previewing },
            progress = watchedPart(video.id.value).takeIf { !previewing },
            badge = video.badges.firstOrNull { it in HIGHLIGHT_BADGES },
        ) {
            if (previewing) PreviewLayer(video.id.value)
            PickedMark(video.id.value)
        }
        // As in the service's app: the channel's picture close to the edge, and the title running right up
        // to the dots, so most titles fit on one line.
        Row(Modifier.padding(start = if (edgeToEdge) CARD_EDGE else 0.dp, end = if (edgeToEdge) CARD_EDGE else 0.dp)) {
            // A channel's own page lists its videos without saying whose they are, so no picture for them.
            if (video.channelName != null) {
                // The channel's picture opens the channel, as in the service's app, rather than playing the video.
                val openChannel = LocalOpenChannel.current
                val channel = video.channelId
                val toChannel = if (openChannel != null && channel != null) Modifier.clip(CircleShape).clickable { openChannel(channel, video.channelName) } else Modifier
                Initial(video.channelName, Modifier.size(36.dp).then(toChannel), picture = video.channelPicture)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(shownTitle(video.id.value, video.title), style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.metaLine(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                why?.let {
                    Text(
                        "Why this? $it",
                        style = Blazix.type.caption.copy(color = Blazix.colors.text.copy(alpha = 0.85f)),
                        modifier = Modifier.padding(top = 4.dp)
                            .background(Blazix.colors.raised, BlazixShapes.pill)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            MenuDots(video, Modifier.offset(x = if (edgeToEdge) 0.dp else 10.dp, y = (-10).dp))
        }
        LocalChapterPeek.current?.let { peek -> Box(Modifier.padding(horizontal = if (edgeToEdge) CARD_EDGE else 0.dp)) { peek(video) } }
    }
}

/** A video's tap: while videos are being picked, it picks or lets go of this one; otherwise [onClick]. */
@Composable
private fun picking(video: Item.Video, onClick: () -> Unit): () -> Unit {
    val selection = LocalSelection.current
    return if (selection?.active == true) { { selection.toggle(video.id.value) } } else onClick
}

/** A video's hold: in a list where videos can be picked together it starts picking; elsewhere it opens the menu. */
@Composable
private fun holding(video: Item.Video): (() -> Unit)? {
    val selection = LocalSelection.current
    if (selection != null) return { selection.toggle(video.id.value) }
    return LocalItemMenu.current?.let { menu -> { menu(video) } }
}

/** The three dots that open a video's menu, as a long press does. */
@Composable
private fun MenuDots(video: Item.Video, modifier: Modifier = Modifier) {
    val menu = LocalItemMenu.current ?: return
    IconButton(BlazixIcons.Dots, "More for this video", { menu(video) }, modifier = modifier, tint = Blazix.colors.muted)
}

/**
 * The width of a list row's picture: [widest] on a roomy phone, but never more than [share] of the row,
 * so on a narrow phone the words beside it still have room for a few to a line. It also leaves [leaves]
 * of the row for those words, as a small laptop's narrow column otherwise split them in the middle of a word.
 */
fun Modifier.listPicture(share: Float = 0.44f, narrowest: Dp = 112.dp, widest: Dp = 160.dp, leaves: Dp = 0.dp): Modifier = layout { measurable, constraints ->
    val most = widest.roundToPx()
    val least = narrowest.roundToPx()
    val width = if (constraints.hasBoundedWidth) {
        minOf((constraints.maxWidth * share).roundToInt(), constraints.maxWidth - leaves.roundToPx()).coerceIn(least, most)
    } else {
        most
    }
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(width, placeable.height) { placeable.place(0, 0) }
}

/** Lets a row's last button reach [by] into the page's margin, so the words before it keep that much more room. */
fun Modifier.intoMargin(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0))
    layout((placeable.width - by.roundToPx()).coerceAtLeast(0), placeable.height) { placeable.place(0, 0) }
}

/**
 * On a computer, the share of a list's width its pictures take where a list asks for its own, as the videos to
 * watch next beside a video do: the service's site gives them five eighths of the column.
 */
val LocalRowPictureShare = compositionLocalOf<Float?> { null }

/**
 * A video in a list: picture on the left, words on the right. A list it can be taken out of, such as
 * History, has [onRemove], whose cross sits under the menu rather than beside it, to keep the words room.
 */
@Composable
fun VideoRow(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier, onRemove: (() -> Unit)? = null, removeLabel: String = "Take out") {
    val press = rememberPress()
    FindOnPress(press, video)
    val wide = LocalWide.current
    val hovered by press.collectIsHoveredAsState()
    if (wide) HoverToPreview(video, hovered)
    val previewing = wide && hoverPreview.value == video.id.value
    // On a computer the picture may grow to the size the service's site lists results at, with the title larger.
    val share = LocalRowPictureShare.current
    val inOwnList = wide && share != null
    Row(
        modifier
            .fillMaxWidth()
            .then(if (wide) Modifier.hoverable(press) else Modifier)
            .pressScale(press, 0.98f)
            .combinedClickable(interactionSource = press, indication = null, onClick = picking(video, onClick), onLongClick = holding(video)),
        horizontalArrangement = Arrangement.spacedBy(if (inOwnList) 16.dp else 12.dp),
    ) {
        Thumbnail(
            shownPicture(video.id.value, video.picture),
            (if (wide) Modifier.listPicture(share = share ?: 0.4f, narrowest = 120.dp, widest = if (share != null) RESULT_PICTURE_MOST else 360.dp, leaves = ROOM_FOR_WORDS) else Modifier.listPicture()).aspectRatio(16f / 9f),
            shape = BlazixShapes.small,
            corner = video.cornerLabel().takeIf { !previewing },
            progress = watchedPart(video.id.value).takeIf { !previewing },
        ) {
            if (previewing) PreviewLayer(video.id.value)
            PickedMark(video.id.value)
        }
        BoxWithConstraints(Modifier.weight(1f).padding(top = if (wide) 0.dp else 2.dp)) {
            // Room for it, the row reads as a search result there: the title larger, the views and age under it,
            // then the channel with its picture.
            val roomy = wide && maxWidth >= 360.dp
            // Narrower, as beside a video's page, the words stay the size the service's site gives them there and
            // the title takes three lines, rather than shrinking to fit.
            val beside = wide && !roomy
            val small = if (wide) Blazix.type.caption.copy(fontSize = 14.sp, lineHeight = 20.sp) else Blazix.type.caption
            Column(verticalArrangement = Arrangement.spacedBy(if (roomy) 0.dp else if (beside) 4.dp else 5.dp)) {
                Text(
                    shownTitle(video.id.value, video.title),
                    style = if (roomy) ResultTitle() else Blazix.type.title.copy(
                        fontSize = if (beside) 16.sp else Blazix.type.body.fontSize,
                        lineHeight = if (beside) 22.sp else Blazix.type.title.lineHeight,
                    ),
                    maxLines = if (beside) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (roomy) {
                    val fine = ResultFine()
                    Text(video.metaLine(withChannel = false), style = fine, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    video.channelName?.let { name ->
                        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Initial(name, Modifier.size(24.dp), picture = video.channelPicture)
                            Text(name, style = fine, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // The lines of its description a search shows, as the service's site has them under a result.
                    video.snippet?.takeIf { it.isNotBlank() }?.let { Text(it, style = fine, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    video.badges.filter { it.length <= RESULT_BADGE_MOST }.takeIf { it.isNotEmpty() }?.let { badges ->
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            badges.forEach { badge ->
                                Text(badge, style = fine.copy(fontWeight = FontWeight.Medium), modifier = Modifier.clip(BlazixShapes.tiny).background(Blazix.colors.surface).padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        }
                    }
                    // Its chapters, in the words beside the picture, where the service's site lists them.
                    LocalChapterPeek.current?.let { peek -> Box(Modifier.padding(top = 8.dp)) { peek(video) } }
                } else {
                    video.channelName?.let { Text(it, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(video.metaLine(withChannel = false), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // In a list of its own on a computer, the menu shows only over the row the pointer is on, as on the service's site.
        Column(Modifier.offset(x = 10.dp, y = (-10).dp).graphicsLayer { alpha = if (!inOwnList || hovered) 1f else 0f }) {
            MenuDots(video)
            onRemove?.let { IconButton(BlazixIcons.Close, removeLabel, it, tint = Blazix.colors.muted) }
        }
    }
}

/** A label longer than this, such as "14 products", isn't one of the small ones under a result: 4K, New, CC. */
private const val RESULT_BADGE_MOST = 6

/** How many cards a computer's grid has across, near enough, to tell how large each picture shows. */
private const val WIDE_TILES = 3

/** The most a result's picture is across, so a row stays a row on the widest window. */
private val RESULT_PICTURE_MOST = 640.dp

/** A result's title, regular and large, as the service's site sets them. */
@Composable
private fun ResultTitle() = Blazix.type.body.copy(fontSize = 18.sp, lineHeight = 26.sp)

/** The small words of a result: views and age, its channel, its description. */
@Composable
private fun ResultFine() = Blazix.type.caption.copy(fontSize = 12.sp, lineHeight = 18.sp)

/**
 * A video in a short list, as the service's own app lists its notifications: the channel's
 * round picture on the left, the title and the channel, views and age beside it, a small
 * picture of the video on the right, and its menu.
 */
@Composable
fun CompactVideoRow(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    val menu = LocalItemMenu.current
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClick = menu?.let { open -> { open(video) } }),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp)) {
            Initial(video.channelName ?: video.title, Modifier.size(32.dp))
            AsyncImage(video.channelPicture, null, Modifier.size(32.dp).clip(CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(shownTitle(video.id.value, video.title), style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.metaLine(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Thumbnail(
            shownPicture(video.id.value, video.picture),
            Modifier.listPicture(share = 0.3f, narrowest = 80.dp, widest = 96.dp).aspectRatio(16f / 9f),
            shape = BlazixShapes.small,
            corner = video.cornerLabel(),
            progress = watchedPart(video.id.value),
        )
        menu?.let { open -> IconButton(BlazixIcons.Dots, "More for this video", { open(video) }, Modifier.intoMargin(14.dp), tint = Blazix.colors.muted) }
    }
}

/** A channel in a list, with its picture, handle and size. */
@Composable
fun ChannelRow(channel: Item.Channel, onClick: () -> Unit, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val press = rememberPress()
    val share = LocalRowPictureShare.current
    if (LocalWide.current && share != null) return ChannelResult(channel, share, onClick, modifier)
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp)) {
            Initial(channel.name, Modifier.size(56.dp))
            AsyncImage(channel.thumbnails.firstOrNull()?.url, null, Modifier.size(56.dp).clip(CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(channel.name, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(channel.handle, channel.subscribersText).joinToString(" · "), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

/**
 * A channel among a search's results on a computer, as the service's site lists one: its large round picture in the
 * middle of the room a video's picture takes, the name, handle, size and description beside it, and Subscribe at the end.
 */
@Composable
private fun ChannelResult(channel: Item.Channel, share: Float, onClick: () -> Unit, modifier: Modifier) {
    val services = services
    val scope = rememberCoroutineScope()
    val followed = rememberLibrary().isSubscribed(channel.id)
    val fine = ResultFine()
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.listPicture(share = share, narrowest = 136.dp, widest = RESULT_PICTURE_MOST), contentAlignment = Alignment.Center) {
            Initial(channel.name, Modifier.size(136.dp), picture = channel.thumbnails.lastOrNull()?.url)
        }
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = ResultTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(channel.handle, channel.subscribersText).joinToString(" · "), style = fine, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            channel.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = fine, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        }
        Text(
            if (followed) "Subscribed" else "Subscribe",
            style = Blazix.type.label.copy(color = if (followed) Blazix.colors.text else Blazix.colors.ground),
            modifier = Modifier
                .clip(BlazixShapes.pill)
                .background(if (followed) Blazix.colors.surface else Blazix.colors.text)
                .clickable {
                    services.library.toggleSubscription(SavedChannel.from(channel))
                    if (services.engine.signedIn) {
                        scope.launch { if (followed) services.engine.actions.unsubscribe(channel.id) else services.engine.actions.subscribe(channel.id) }
                    }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            maxLines = 1,
        )
    }
}

/** A playlist in a list: its picture with the number of videos on it. */
@Composable
fun PlaylistRow(playlist: Item.Playlist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    val wide = LocalWide.current
    // Among a search's results on a computer, as large as the videos around it, as the service's site has it.
    val share = LocalRowPictureShare.current?.takeIf { wide }
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(if (share != null) 16.dp else 12.dp),
    ) {
        StackedThumbnail(
            playlist.thumbnails.firstOrNull()?.url,
            when {
                share != null -> Modifier.listPicture(share = share, narrowest = 120.dp, widest = RESULT_PICTURE_MOST)
                wide -> Modifier.listPicture(share = 0.4f, narrowest = 120.dp, widest = 360.dp)
                else -> Modifier.listPicture()
            },
            count = playlist.sizeText,
        )
        Column(Modifier.padding(top = if (share != null) 0.dp else 2.dp), verticalArrangement = Arrangement.spacedBy(if (share != null) 0.dp else 5.dp)) {
            Text(playlist.title, style = if (share != null) ResultTitle() else Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Some lists name no channel but say "Playlist" in its place, which isn't said twice.
            Text(listOfNotNull(playlist.channelName, "Playlist").distinct().joinToString(" · "), style = if (share != null) ResultFine() else Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (share != null) Text("View full playlist", style = ResultFine().copy(fontWeight = FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** A circle with the first letter of a name, standing in until a picture arrives. */
@Composable
fun Initial(name: String?, modifier: Modifier = Modifier, picture: String? = null) {
    Box(modifier.clip(CircleShape).background(nameColor(name)), contentAlignment = Alignment.Center) {
        Text(
            name?.trim()?.firstOrNull()?.uppercase() ?: "",
            // The circle is a pale colour in light and dark mode alike, so its
            // letter is always dark ink.
            style = Blazix.type.heading.copy(color = INITIAL_INK, fontSize = Blazix.type.title.fontSize),
        )
        // The channel's own picture covers the letter once it has loaded.
        picture?.let { AsyncImage(it, null, Modifier.matchParentSize().clip(CircleShape), contentScale = ContentScale.Crop) }
    }
}

private val INITIAL_INK = Color(0xFF1A1A1C)

private val HIGHLIGHT_BADGES = setOf("4K", "8K", "HDR", "LIVE", "New")

internal fun Item.Video.cornerLabel(): String? = when {
    isLive -> "LIVE"
    upcomingSeconds != null -> "UPCOMING"
    lengthSeconds != null -> durationText(lengthSeconds!!)
    else -> null
}

/** A video in a grid: picture on top, two lines of title under it. */
@Composable
fun VideoTile(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    FindOnPress(press, video)
    val wide = LocalWide.current
    val menu = LocalItemMenu.current
    // On a computer, the pointer over a card lights it softly and a right click opens its menu, as on the service's site.
    val hovered by press.collectIsHoveredAsState()
    // Resting on a card, its streams start being found, so a click on it starts at once, then it previews.
    if (wide) HoverToPreview(video, hovered)
    val previewing = wide && hoverPreview.value == video.id.value
    Column(
        modifier
            .then(if (wide) Modifier.hoverable(press).clip(HOVER_SHAPE).background(if (hovered) Blazix.colors.surface.copy(alpha = 0.6f) else Color.Transparent) else Modifier)
            .then(if (wide && menu != null) Modifier.rightClick { menu(video) } else Modifier)
            .pressScale(press, 0.97f)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClick = menu?.let { open -> { open(video) } })
            .then(if (wide) Modifier.padding(bottom = 20.dp) else Modifier),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shown = shownPicture(video.id.value, video.picture)
        Thumbnail(
            video.pictureAcross(LocalWindowInfo.current.containerSize.width / (if (wide) WIDE_TILES else 2), shown),
            fallback = shown,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = BlazixShapes.small,
            corner = video.cornerLabel().takeIf { !previewing },
            progress = watchedPart(video.id.value).takeIf { !previewing },
        ) { if (previewing) PreviewLayer(video.id.value) }
        if (LocalWide.current) {
            // On a computer, as the service's site: the channel's picture beside the title, the channel and the
            // views and age under it, and the menu at the end.
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Initial(video.channelName ?: video.title, Modifier.size(36.dp), picture = video.channelPicture)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = 16.sp, lineHeight = 22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = Blazix.type.caption.copy(fontSize = 14.sp, lineHeight = 20.sp)
                    video.channelName?.let { Text(it, style = meta, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(video.metaLine(withChannel = false), style = meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                MenuDots(video, Modifier.offset(x = 10.dp, y = (-10).dp))
            }
        } else {
            Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = Blazix.type.label.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.metaLine(withChannel = false), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A playlist or mix in a grid, as the service's site places them among its videos: its picture with the pile peeking
 * above it, as tall in all as a video's picture so the row lines up, then its name and whose it is.
 */
@Composable
fun PlaylistTile(playlist: Item.Playlist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    val wide = LocalWide.current
    val hovered by press.collectIsHoveredAsState()
    Column(
        modifier
            .then(if (wide) Modifier.hoverable(press).clip(HOVER_SHAPE).background(if (hovered) Blazix.colors.surface.copy(alpha = 0.6f) else Color.Transparent) else Modifier)
            .pressScale(press, 0.97f)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .then(if (wide) Modifier.padding(bottom = 20.dp) else Modifier),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // The pile takes room above the picture, so the picture is a little wider for its height to end level.
            val aspect = (maxWidth / (maxWidth * 9f / 16f - STACK_ROOM).coerceAtLeast(1.dp)).coerceAtLeast(1f)
            StackedThumbnail(playlist.thumbnails.firstOrNull()?.url, Modifier.fillMaxWidth(), aspect = aspect, count = playlist.sizeText)
        }
        val kind = if (playlist.isMix) "Mix" else "Playlist"
        Column(Modifier.padding(top = if (wide) 4.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                playlist.title,
                style = if (wide) Blazix.type.title.copy(fontSize = 16.sp, lineHeight = 22.sp) else Blazix.type.title.copy(fontSize = Blazix.type.label.fontSize),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(playlist.channelName, kind).distinct().joinToString(" · "),
                style = if (wide) Blazix.type.caption.copy(fontSize = 14.sp, lineHeight = 20.sp) else Blazix.type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The room the pile behind a playlist's picture takes above it: two layers and the gaps after them. */
private val STACK_ROOM = 12.dp

/**
 * A video in a shelf's row on a computer, as the service's site fills its You page: the picture, then the title,
 * the channel, and the views and age, without the channel's picture, and its menu at the end.
 */
@Composable
fun ShelfVideoCard(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    FindOnPress(press, video)
    val menu = LocalItemMenu.current
    val hovered by press.collectIsHoveredAsState()
    Column(
        modifier
            .hoverable(press)
            .clip(HOVER_SHAPE)
            .background(if (hovered) Blazix.colors.surface.copy(alpha = 0.6f) else Color.Transparent)
            .then(if (menu != null) Modifier.rightClick { menu(video) } else Modifier)
            .pressScale(press, 0.97f)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClick = menu?.let { open -> { open(video) } })
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Thumbnail(shownPicture(video.id.value, video.picture), Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = video.cornerLabel(), progress = watchedPart(video.id.value))
        Row {
            Column(Modifier.weight(1f).padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = 14.sp, lineHeight = 20.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                video.channelName?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                video.metaLine(withChannel = false).takeIf { it.isNotBlank() }?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            MenuDots(video, Modifier.offset(x = 10.dp, y = (-10).dp))
        }
    }
}

private val HOVER_SHAPE = RoundedCornerShape(14.dp)

/**
 * On a computer, the pointer resting on a video: its streams are looked for a moment on, so a click starts at once,
 * and a moment later it previews in its picture. The preview goes on after the pointer leaves, until another card
 * takes over or this one goes off the screen.
 */
@Composable
private fun HoverToPreview(video: Item.Video, hovered: Boolean) {
    if (video.isShort || video.isLive || video.upcomingSeconds != null) return
    val services = services
    val id = video.id.value
    LaunchedEffect(hovered) {
        if (!hovered) return@LaunchedEffect
        delay(HOVER_FIND_MS)
        services.playback.onThisDevice.prefetch(id)
        delay(HOVER_PREVIEW_MS - HOVER_FIND_MS)
        hoverPreview.value = id
    }
    DisposableEffect(id) { onDispose { if (hoverPreview.value == id) hoverPreview.value = null } }
}

/** How long the pointer rests on a card before its streams are looked for. */
private const val HOVER_FIND_MS = 300L

/** Calls [onClick] on a right click, as a computer's mouse opens a menu. */
fun Modifier.rightClick(onClick: () -> Unit): Modifier = pointerInput(onClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onClick()
            }
        }
    }
}

/**
 * Items laid out the way the person chose in Look & Feel, in a plain column
 * for places that don't scroll by themselves, such as the Look & Feel preview.
 * Scrolling screens use [feed], which cuts lists into the same rows.
 */
@Composable
fun VideoFeed(items: List<Item>, onOpen: (Item) -> Unit, modifier: Modifier = Modifier, startIndex: Int = 0) {
    val layout = Blazix.appearance.cards
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (layout == CardLayout.Large) 22.dp else 14.dp)) {
        feedRows(items, layout).forEachIndexed { i, row -> FeedRowView(row, onOpen, Modifier.riseIn(startIndex + i), layout) }
    }
}

/**
 * As a finger comes down on a video, its streams start being found, so by the time the finger lifts
 * and the player opens, part of the wait is already over. Only finding: nothing plays or downloads.
 */
@Composable
internal fun FindOnPress(press: MutableInteractionSource, video: Item.Video) {
    if (video.isShort || video.isLive || video.upcomingSeconds != null) return
    val services = services
    LaunchedEffect(press, video.id) {
        press.interactions.collect { if (it is PressInteraction.Press) services.playback.onThisDevice.prefetch(video.id.value) }
    }
}

/** How far a feed card's words sit from the screen's edges, closer than the page's margin as in the service's app. */
private val CARD_EDGE = 12.dp

/** What a row in a computer's list leaves beside its picture, for about twenty letters to a line. */
private val ROOM_FOR_WORDS = 190.dp
