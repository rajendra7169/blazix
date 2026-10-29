package com.blazify.video.ui.looks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.FeedRowView
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.MORE_SAMPLE_VIDEOS
import com.blazify.video.ui.blocks.SAMPLE_MIX
import com.blazify.video.ui.blocks.SAMPLE_VIDEOS
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.blocks.Wordmark
import com.blazify.video.ui.blocks.feedRows
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.shownTitle
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.AmbientGlow
import com.blazify.video.ui.play.CaptionText
import com.blazify.video.ui.play.DesktopControls
import com.blazify.video.ui.play.PlayerActions
import com.blazify.video.ui.screens.Avatar
import com.blazify.video.core.browse.Topic
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes

/**
 * The Look & feel preview on a computer: a laptop as it stands on a desk, its lid in brushed aluminium, space grey in
 * dark mode and silver in light, round a black glass bezel with the camera at its top; the screen with a faint
 * reflection across the glass; the hinge; the keyboard deck seen edge-on with the notch for lifting the lid; and a
 * soft shadow on the desk. The app on its screen is the computer's own layout, made of its real parts, laid out on a
 * 1280 by 800 screen and scaled down to fit, so every proportion keeps. It only shows: nothing in it can be clicked.
 */
@Composable
internal fun LaptopPreview(screen: PreviewScreen, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = "Preview of the app on a computer with these choices" }, contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, maxHeight / LAPTOP_TALL)
        LaptopFrame(width) {
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(BlazixMotion.ENTER_MS / 2)).togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS))) },
                label = "laptop screen",
            ) { shown ->
                when (shown) {
                    PreviewScreen.App, PreviewScreen.Mini -> DesktopHomeMock()
                    PreviewScreen.Player -> DesktopWatchMock(caption = false)
                    PreviewScreen.Captions -> DesktopWatchMock(caption = true)
                }
            }
        }
    }
}

/** The laptop [width] wide at its deck, with [screen] on its display. */
@Composable
private fun LaptopFrame(width: Dp, screen: @Composable () -> Unit) {
    val metal = if (Blazix.colors.isDark) SPACE_GREY else SILVER
    val lidWidth = width * LID_SHARE
    val rim = lidWidth * RIM
    val side = lidWidth * BEZEL_SIDE
    val top = lidWidth * BEZEL_TOP
    val bottom = lidWidth * BEZEL_BOTTOM
    val screenWidth = lidWidth - rim * 2 - side * 2
    val lidCorner = lidWidth * LID_CORNER
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        // The lid: the metal edge, then the glass with the screen set into it.
        Box(
            Modifier
                .width(lidWidth)
                .clip(RoundedCornerShape(topStart = lidCorner, topEnd = lidCorner, bottomStart = lidCorner / 4, bottomEnd = lidCorner / 4))
                .background(Brush.verticalGradient(listOf(metal.edgeLight, metal.edgeDark)))
                .padding(rim),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = lidCorner - rim, topEnd = lidCorner - rim, bottomStart = lidCorner / 6, bottomEnd = lidCorner / 6))
                    .background(GLASS)
                    .padding(start = side, end = side, top = top, bottom = bottom),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(CANVAS_WIDTH / CANVAS_HEIGHT)
                        .clip(RoundedCornerShape(lidCorner * 0.18f))
                        .background(Blazix.colors.ground),
                ) {
                    val density = LocalDensity.current
                    val scale = screenWidth.value / CANVAS_WIDTH
                    CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) { screen() }
                    // Light catching the glass from the top left.
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), start = Offset.Zero, end = Offset(900f, 700f))))
                    // Only to look at: clicks and the pointer stop here.
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
                }
            }
            // The camera, centred in the bezel above the screen.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (top - top * 0.36f) / 2)
                    .size(top * 0.36f)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1C1E22)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(top * 0.16f).clip(RoundedCornerShape(50)).background(Color(0xFF2E3846)))
            }
        }
        // The hinge, a darker band where the lid meets the deck.
        Box(Modifier.width(lidWidth * 0.97f).height(width * HINGE).background(Brush.verticalGradient(listOf(metal.hingeDark, metal.hingeLight))))
        // The deck's top face, seen a little from above: as wide as the lid at the back, the whole deck at the front.
        Box(Modifier.width(width).height(width * DECK_TOP).clip(DeckTop).background(Brush.verticalGradient(listOf(metal.deckMid, metal.deckLight))))
        // Its front edge, catching a line of light along the top, the notch for lifting the lid in the middle.
        Box(Modifier.width(width).height(width * DECK_FRONT).clip(DeckFront).background(Brush.verticalGradient(listOf(metal.deckMid, metal.deckDark)))) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(metal.deckLight))
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .width(width * NOTCH_WIDTH)
                    .height(width * DECK_FRONT * 0.42f)
                    .clip(RoundedCornerShape(bottomStart = width * 0.012f, bottomEnd = width * 0.012f))
                    .background(Brush.verticalGradient(listOf(metal.notch, metal.deckMid))),
            )
        }
        // Its shadow on the desk, an oval fading out from under the middle.
        val shade = Color.Black.copy(alpha = if (Blazix.colors.isDark) 0.6f else 0.3f)
        Canvas(Modifier.width(width * 0.96f).height(width * SHADOW)) {
            val radius = size.height / 2
            scale(scaleX = size.width / size.height, scaleY = 1f, pivot = center) {
                drawCircle(Brush.radialGradient(listOf(shade, Color.Transparent), center = center, radius = radius), radius = radius, center = center)
            }
        }
    }
}

/** The deck's top face: as wide as the lid at the back, widening to the deck's full width at the front. */
private val DeckTop = GenericShape { size, _ ->
    val back = size.width * (1 - LID_SHARE) / 2
    moveTo(back, 0f)
    lineTo(size.width - back, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

/** The deck's front edge: straight along the top, its ends rounding in towards the desk. */
private val DeckFront = GenericShape { size, _ ->
    val inset = size.width * 0.018f
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    cubicTo(size.width, size.height * 0.6f, size.width - inset * 0.4f, size.height, size.width - inset, size.height)
    lineTo(inset, size.height)
    cubicTo(inset * 0.4f, size.height, 0f, size.height * 0.6f, 0f, 0f)
    close()
}

/** The app's Home as a computer shows it: the bar along the top, the guide's rail down the side, chips, and the feed. */
@Composable
private fun DesktopHomeMock() {
    val appearance = Blazix.appearance
    val columns = appearance.gridColumns.takeIf { it in 2..4 } ?: 3
    Column(Modifier.fillMaxSize().background(Blazix.colors.ground)) {
        MockTopBar()
        Row(Modifier.weight(1f).fillMaxWidth()) {
            MockGuideRail()
            Column(
                Modifier.weight(1f).fillMaxHeight().clipToBounds().verticalScroll(rememberScrollState(), enabled = false).padding(end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(if (appearance.cards == CardLayout.Large) 22.dp else 14.dp),
            ) {
                Row(Modifier.padding(top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Chip("All", true, {})
                    Topic.entries.take(5).forEach { Chip(it.title, false, {}) }
                }
                feedRows(SAMPLE_VIDEOS + SAMPLE_MIX + MORE_SAMPLE_VIDEOS + SAMPLE_VIDEOS, appearance.cards, columns).forEach { row ->
                    FeedRowView(row, {}, Modifier, appearance.cards)
                }
            }
        }
    }
}

/**
 * A video's page as a computer shows it: the player with its own controls and seek bar, or a caption in the chosen
 * look; the glow round it when that is on; the title and channel under it; and the videos to watch next beside it.
 */
@Composable
private fun DesktopWatchMock(caption: Boolean) {
    val colors = Blazix.colors
    val video = SAMPLE_VIDEOS[0]
    val state = sampleState()
    Column(Modifier.fillMaxSize().background(colors.ground)) {
        MockTopBar()
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (Blazix.appearance.ambient) {
                AmbientGlow(video.id.value, null, { state }, PLAYER_TOP, PLAYER_HEIGHT, Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = PLAYER_TOP), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
                        AsyncImage(video.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (caption) {
                            CaptionText(
                                "This is how captions will look on your videos.",
                                fullscreen = false,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = 28.dp),
                            )
                        } else {
                            DesktopControls(
                                state,
                                PlayerActions(onMinimize = {}, onPrevious = {}, onFullscreen = {}, onSettings = {}, onNext = {}, onCaptions = {}, onTheater = {}, onPopOut = {}, onVolume = {}),
                                fullscreen = false,
                                chapters = SAMPLE_CHAPTERS,
                                segments = emptyList(),
                                replays = SAMPLE_REPLAYS,
                                onToggle = {},
                                onSeek = {},
                                onLive = {},
                                storyboard = null,
                                extras = null,
                            )
                        }
                    }
                    Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Initial(video.channelName, Modifier.size(40.dp))
                        Column {
                            Text(video.channelName.orEmpty(), style = Blazix.type.title.copy(fontSize = 16.sp), maxLines = 1)
                            Text("577K subscribers", style = Blazix.type.caption, maxLines = 1)
                        }
                        Box(Modifier.height(36.dp).clip(BlazixShapes.pill).background(colors.text).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text("Subscribe", style = Blazix.type.label.copy(color = colors.ground), maxLines = 1)
                        }
                        Spacer(Modifier.weight(1f))
                        listOf(BlazixIcons.ThumbUp, BlazixIcons.Share, BlazixIcons.Offline, BlazixIcons.Dots).forEach { icon ->
                            Box(Modifier.size(36.dp).clip(BlazixShapes.pill).background(colors.surface), contentAlignment = Alignment.Center) {
                                Icon(icon, null, tint = colors.text, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("2.4M views  2 years ago", style = Blazix.type.title.copy(fontSize = 14.sp), maxLines = 1)
                        Text(
                            "An open film made by artists from around the world, free for anyone to watch, share and build on. A big rabbit's quiet day in the meadow ends when three troublemakers go too far.",
                            style = Blazix.type.body.copy(fontSize = 14.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text("1,052 Comments", style = Blazix.type.heading.copy(fontSize = 20.sp), modifier = Modifier.padding(top = 8.dp))
                }
                Column(Modifier.width(NEXT_WIDTH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("All", true, {})
                        Chip("Related", false, {})
                        Chip("For you", false, {})
                    }
                    (SAMPLE_VIDEOS.drop(1) + MORE_SAMPLE_VIDEOS).forEach { next -> VideoRow(next, {}) }
                }
            }
        }
    }
}

/** The bar along the top of the window: the guide's button and the name, the search in the middle, the bell and the account. */
@Composable
private fun MockTopBar() {
    val colors = Blazix.colors
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(BlazixIcons.Rows, null, tint = colors.text, modifier = Modifier.size(24.dp))
        Box(Modifier.padding(start = 18.dp)) { Wordmark() }
        Spacer(Modifier.weight(1f))
        Row(Modifier.width(520.dp).height(40.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)).border(1.dp, colors.line, RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)).padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("Search", style = Blazix.type.body.copy(color = colors.muted))
            }
            Box(Modifier.width(64.dp).fillMaxHeight().clip(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Search, null, tint = colors.text, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Icon(BlazixIcons.Bell, null, tint = colors.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Avatar(rememberAccount(), 32)
    }
}

/** The guide folded to its rail down the left: an icon over a word for each place, Home lit. */
@Composable
private fun MockGuideRail() {
    val colors = Blazix.colors
    Column(Modifier.width(76.dp).padding(top = 4.dp, start = 4.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
            BlazixIcons.Home to "Home",
            BlazixIcons.Shorts to "Shorts",
            BlazixIcons.Queue to "Subscriptions",
            BlazixIcons.Person to "You",
        ).forEachIndexed { at, (icon, name) -> RailPlace(icon, name, at == 0, colors.surface) }
    }
}

@Composable
private fun RailPlace(icon: ImageVector, name: String, lit: Boolean, ground: Color) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (lit) ground else Color.Transparent).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (lit) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
        Text(name, style = Blazix.type.caption.copy(fontSize = 10.sp, color = Blazix.colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The aluminium of one finish: the lid's edge, the hinge, the deck's faces and its notch. */
private class Metal(
    val edgeLight: Color,
    val edgeDark: Color,
    val hingeDark: Color,
    val hingeLight: Color,
    val deckLight: Color,
    val deckMid: Color,
    val deckDark: Color,
    val notch: Color,
)

private val SPACE_GREY = Metal(
    edgeLight = Color(0xFF4A4E56), edgeDark = Color(0xFF2B2E34),
    hingeDark = Color(0xFF15161A), hingeLight = Color(0xFF2A2C31),
    deckLight = Color(0xFF6B6F78), deckMid = Color(0xFF41444B), deckDark = Color(0xFF26282D),
    notch = Color(0xFF1E2024),
)

private val SILVER = Metal(
    edgeLight = Color(0xFFE4E6EA), edgeDark = Color(0xFFB9BDC4),
    hingeDark = Color(0xFF6E727A), hingeLight = Color(0xFF9DA1A9),
    deckLight = Color(0xFFF1F2F5), deckMid = Color(0xFFCDD0D6), deckDark = Color(0xFFA4A8B0),
    notch = Color(0xFF9296A0),
)

/** The glass round the screen, black in either finish. */
private val GLASS = Color(0xFF0A0A0C)

/** The screen the app inside is laid out on, in its own units. */
private const val CANVAS_WIDTH = 1280f
private const val CANVAS_HEIGHT = 800f

/** Where the player sits on the video's page, and its height, for the glow round it. */
private val PLAYER_TOP = 16.dp
private val PLAYER_HEIGHT = 477.dp

/** How wide the videos to watch next are beside the player. */
private val NEXT_WIDTH = 360.dp

// The laptop's parts, each as a share of the deck's width or, for the bezel, of the lid's.
private const val LID_SHARE = 0.86f
private const val RIM = 0.006f
private const val BEZEL_SIDE = 0.018f
private const val BEZEL_TOP = 0.03f
private const val BEZEL_BOTTOM = 0.024f
private const val LID_CORNER = 0.024f
private const val HINGE = 0.006f
private const val DECK_TOP = 0.011f
private const val DECK_FRONT = 0.016f
private const val NOTCH_WIDTH = 0.13f
private const val SHADOW = 0.035f

/** How tall the whole laptop is for its width, its shadow with it. */
private val LAPTOP_TALL: Float = run {
    val lid = LID_SHARE * (1 - 2 * RIM - 2 * BEZEL_SIDE) * CANVAS_HEIGHT / CANVAS_WIDTH + LID_SHARE * (2 * RIM + BEZEL_TOP + BEZEL_BOTTOM)
    lid + HINGE + DECK_TOP + DECK_FRONT + SHADOW
}
