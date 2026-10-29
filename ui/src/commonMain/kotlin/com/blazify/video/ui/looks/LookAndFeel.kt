package com.blazify.video.ui.looks

import com.blazify.video.ui.frame.YOUTUBE_ICON
import com.blazify.video.ui.frame.chosenAppIcon
import com.blazify.video.ui.resources.yt_play
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import com.blazify.video.ui.frame.APP_ICONS
import com.blazify.video.ui.frame.AppIcon
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.icon_glyph
import com.blazify.video.ui.resources.icon_glyph_white
import org.jetbrains.compose.resources.painterResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.look.Accent
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.look.CaptionLook
import com.blazify.video.core.look.CaptionSize
import com.blazify.video.core.look.CaptionColor
import com.blazify.video.core.look.CaptionEdge
import com.blazify.video.core.look.CaptionFont
import com.blazify.video.core.look.CaptionOpacity
import com.blazify.video.core.look.CaptionStyle
import com.blazify.video.core.look.CardLayout
import com.blazify.video.core.look.ColorSource
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.PlayerStyle
import com.blazify.video.core.look.PopupStyle
import com.blazify.video.core.look.SeekBarStyle
import com.blazify.video.core.look.TabLabels
import com.blazify.video.core.look.TextScale
import com.blazify.video.core.look.ThemeMode
import com.blazify.video.core.settings.MiniPlayer
import com.blazify.video.ui.blocks.Choice
import com.blazify.video.ui.blocks.ChoiceCards
import com.blazify.video.ui.blocks.MORE_SAMPLE_VIDEOS
import com.blazify.video.ui.blocks.SAMPLE_VIDEOS
import com.blazify.video.ui.blocks.shownTitle
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.Segments
import com.blazify.video.ui.blocks.Swatch
import com.blazify.video.ui.blocks.ToggleRow
import com.blazify.video.ui.blocks.VideoFeed
import com.blazify.video.ui.blocks.Wordmark
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.BottomBar
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.CaptionText
import com.blazify.video.ui.play.ControlsLayer
import com.blazify.video.ui.play.PlayerActions
import com.blazify.video.ui.play.PlayerState
import com.blazify.video.ui.play.SeekBar
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes
import com.blazify.video.ui.blocks.Chip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.look.PhoneMockup
import com.blazify.video.core.look.phoneMockupFor
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Toggle
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.play.AmbientGlow
import com.blazify.video.ui.play.MiniHeight
import com.blazify.video.ui.screens.Avatar

private enum class Section(val title: String) {
    Theme("Theme"),
    Player("Player"),
    SeekBar("Seek bar"),
    MiniPlayer("Mini player"),
    Layout("Layout"),
    Text("Text"),
    Captions("Captions"),
    Motion("Motion"),
}

/**
 * The customisation hub: a live preview made of the app's real parts, and the
 * choices under it. Each section shows what it changes, on the screen of a
 * phone drawn at the top: the app for the theme, layout, text and motion, a
 * video's page for the player, the seek bar and captions, and the app with its
 * mini player for that. Every change is saved at once and shows in the preview
 * and everywhere else in the same moment.
 *
 * The phone is measured for the room there is: above the choices on a phone
 * held upright or a tablet, small enough that the section tabs and the first
 * choices still show under it; beside them on a wide, low screen.
 */
@Composable
fun LookAndFeel(store: AppearanceStore, wallpaperAvailable: Boolean, onBack: () -> Unit = {}) {
    var section by remember { mutableStateOf(Section.Theme) }
    val screen = when (section) {
        Section.Player, Section.SeekBar -> PreviewScreen.Player
        Section.MiniPlayer -> PreviewScreen.Mini
        Section.Captions -> PreviewScreen.Captions
        else -> PreviewScreen.App
    }

    // On a computer the preview is a laptop, and the choices only for phones are left out: the bottom bar, the
    // player's phone layouts and where the small player docks.
    val wide = LocalWide.current
    val sections = if (wide) Section.entries.filter { it != Section.MiniPlayer } else Section.entries

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Look & feel", onBack)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val phone = remember(maxWidth, maxHeight) { phoneMockupFor((maxWidth - PAGE_EDGE * 2).value, maxHeight.value) }
            val words: @Composable () -> Unit = {
                Text("Every change shows here and across the app at once.", style = Blazix.type.caption, modifier = Modifier.riseIn(0))
            }
            val tabsAndChoices: @Composable () -> Unit = {
                Segments(
                    sections, section, { it.title }, { section = it },
                    Modifier.riseIn(2).horizontalScroll(rememberScrollState()),
                )
                AnimatedContent(
                    targetState = section,
                    transitionSpec = { fadeIn(tween(BlazixMotion.ENTER_MS / 2)).togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS))) },
                    label = "section",
                ) { shown ->
                    when (shown) {
                        Section.Theme -> ThemeChoices(store, wallpaperAvailable)
                        Section.Player -> PlayerChoices(store)
                        Section.SeekBar -> SeekBarChoices(store)
                        Section.MiniPlayer -> MiniPlayerChoices(store)
                        Section.Layout -> LayoutChoices(store)
                        Section.Text -> TextChoices(store)
                        Section.Captions -> CaptionChoices(store)
                        Section.Motion -> MotionChoices(store)
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    LaptopPreview(screen, Modifier.weight(1.35f).fillMaxHeight().padding(start = 40.dp, end = 24.dp, top = 8.dp, bottom = 40.dp).riseIn(1))
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 40.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        words()
                        tabsAndChoices()
                    }
                }
            } else if (phone.beside) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxHeight().padding(start = PAGE_EDGE).width(phone.outerWidth.dp), contentAlignment = Alignment.Center) {
                        PhonePreview(phone, screen, Modifier.riseIn(1))
                    }
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = PAGE_EDGE, end = PAGE_EDGE, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        words()
                        tabsAndChoices()
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = PAGE_EDGE, end = PAGE_EDGE, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    words()
                    Box(Modifier.fillMaxWidth().riseIn(1), contentAlignment = Alignment.Center) { PhonePreview(phone, screen) }
                    tabsAndChoices()
                }
            }
        }
    }
}

/** The margin at each side of the page. */
private val PAGE_EDGE = 20.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeChoices(store: AppearanceStore, wallpaperAvailable: Boolean) {
    val appearance by store.appearance.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Mode")
        Segments(ThemeMode.entries, appearance.mode, { it.name }, { mode -> store.update { it.copy(mode = mode) } })

        Box(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) {
            ToggleRow(
                "Pure black",
                "Black backgrounds in dark mode, easy on screens that light each pixel",
                appearance.pureBlack,
                { on -> store.update { it.copy(pureBlack = on) } },
                icon = BlazixIcons.Moon,
            )
        }

        Heading("Colour comes from")
        val sources = buildList {
            add(Choice(ColorSource.Artwork, "What's playing", "Each video tints the app with its own colour"))
            if (wallpaperAvailable) add(Choice(ColorSource.Wallpaper, "Your wallpaper", "The colours your phone already uses"))
            add(Choice(ColorSource.Accent, "One accent", "Always the colour you pick below"))
        }
        ChoiceCards(sources, appearance.colorSource, { source -> store.update { it.copy(colorSource = source) } })

        Heading("Accent")
        if (appearance.colorSource != ColorSource.Accent) {
            Text("Used whenever nothing else gives a colour.", style = Blazix.type.caption)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Accent.entries.forEach { accent ->
                Swatch(Color(accent.argb), appearance.accent == accent, accent.name, { store.update { it.copy(accent = accent) } })
            }
        }

        services.appIcon?.let { icon -> AppIconChoices(icon) }
    }
}

/** The app's icon on the home screen, as four tiles drawn as the icons look; the chosen one ringed. */
@Composable
private fun AppIconChoices(icon: AppIcon) {
    var chosen by remember { mutableStateOf(icon.current) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("App icon")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            APP_ICONS.forEach { name ->
                val selected = name == chosen
                Column(
                    Modifier.weight(1f).clip(BlazixShapes.small).clickable {
                        icon.use(name)
                        chosen = name
                        chosenAppIcon.value = name
                    }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconTile(
                        name,
                        Modifier.fillMaxWidth().aspectRatio(1f)
                            .border(if (selected) 2.5.dp else 1.dp, if (selected) Blazix.colors.accent else Blazix.colors.line, ICON_SHAPE)
                            .padding(if (selected) 4.dp else 0.dp),
                    )
                    Text(name, style = Blazix.type.caption.copy(color = if (selected) Blazix.colors.text else Blazix.colors.muted))
                }
            }
        }
        Text(
            if (chosen == YOUTUBE_ICON) "The new icon and the name YouTube show on the home screen once you leave the app; the app's header says YouTube too."
            else "The new icon shows on the home screen once you leave the app.",
            style = Blazix.type.caption,
        )
    }
}

/** One look of the app's icon, drawn from its ground and the flame. */
@Composable
private fun IconTile(name: String, modifier: Modifier) {
    val ground = when (name) {
        "Midnight" -> Modifier.background(Color(0xFF0E0E12))
        "Ember" -> Modifier.background(Brush.linearGradient(listOf(Color(0xFFFFB74D), Color(0xFFFF5722))))
        "Mono" -> Modifier.background(Color(0xFF111111))
        else -> Modifier.background(Color.White)
    }
    Box(modifier.clip(ICON_SHAPE).then(ground), contentAlignment = Alignment.Center) {
        if (name == YOUTUBE_ICON) {
            Image(painterResource(Res.drawable.yt_play), contentDescription = "$name icon", modifier = Modifier.fillMaxSize(0.62f))
            return@Box
        }
        Image(
            painterResource(if (name == "Ember" || name == "Mono") Res.drawable.icon_glyph_white else Res.drawable.icon_glyph),
            contentDescription = "$name icon",
            modifier = Modifier.fillMaxSize(0.62f),
        )
    }
}

private val ICON_SHAPE = RoundedCornerShape(22)

@Composable
private fun PlayerChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Choice(PlayerStyle.Classic, "Classic", "Big round play, previous and next in the middle"),
        Choice(PlayerStyle.Cinema, "Cinema", "Nothing over the picture: one row of controls along the bottom"),
        Choice(PlayerStyle.Minimal, "Minimal", "Only play and the bar, so the picture stays clear"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A computer's player has one layout, the service's own, so only the glow is chosen there.
        if (!LocalWide.current) {
            Heading("Controls over the video")
            Text("Tap the preview's picture to see the controls the way they appear.", style = Blazix.type.caption)
            ChoiceCards(options, appearance.player, { style -> store.update { it.copy(player = style) } })
        } else {
            Heading("Around the video")
        }
        Box(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) {
            ToggleRow(
                "Ambient mode",
                "The video's colours glow softly around it, as light from a screen would",
                appearance.ambient,
                { on -> store.update { it.copy(ambient = on) } },
                icon = BlazixIcons.Sparkle,
            )
        }
    }
}

@Composable
private fun SeekBarChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        SeekBarStyle.Chapters to ("Chapters" to "The standard bar, with a gap between chapters"),
        SeekBarStyle.Slim to ("Slim" to "A thin line that grows a dot under your finger"),
        SeekBarStyle.Bold to ("Bold" to "A thick rounded bar, easy to grab"),
        SeekBarStyle.Wave to ("Wave" to "The played part rolls like a wave while it plays"),
        SeekBarStyle.Dot to ("Dot" to "Its dot always showing, so you always see where you are"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Seek bar")
        options.forEach { (style, words) ->
            SeekChoice(style, words.first, words.second, appearance.seekBar == style) { store.update { it.copy(seekBar = style) } }
        }
    }
}

/** One seek bar style as a card with that very bar playing inside it. */
@Composable
private fun SeekChoice(style: SeekBarStyle, title: String, help: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Blazix.colors
    val edge = if (selected) colors.accent else colors.line
    Column(
        Modifier
            .fillMaxWidth()
            .clip(BlazixShapes.card)
            .background(colors.surface)
            .border(if (selected) 2.dp else 1.dp, edge, BlazixShapes.card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
        Text(help, style = Blazix.type.caption)
        Box(Modifier.fillMaxWidth().clip(BlazixShapes.small).background(Color.Black).padding(vertical = 6.dp)) {
            SeekBar(sampleState(), onSeek = {}, chapters = SAMPLE_CHAPTERS, replays = SAMPLE_REPLAYS, style = style)
        }
    }
}

@Composable
private fun MiniPlayerChoices(store: AppearanceStore) {
    val prefs = rememberPreferences()
    val appearance by store.appearance.collectAsState()
    val services = services
    val options = listOf(
        Choice(MiniPlayer.Floating, "Floating", "A small window you can move anywhere; drop it on the tabs to close it"),
        Choice(MiniPlayer.Docked, "Above the tabs", "A bar with the title, play and close"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("When a video is put away")
        ChoiceCards(options, prefs.miniPlayer, { style -> services.preferences.update { it.copy(miniPlayer = style) } })
        // Only where a player can float over other apps.
        if (services.popupAllowed != null) {
            Heading("The popup over other apps")
            ChoiceCards(POPUP_SHAPES, appearance.popup, { shape -> store.update { it.copy(popup = shape) } })
        }
    }
}

private val POPUP_SHAPES = listOf(
    Choice(PopupStyle.Card, "Card", "The whole picture, with small corners"),
    Choice(PopupStyle.Rounded, "Rounded", "The whole picture, with soft round corners"),
    Choice(PopupStyle.Circle, "Circle", "A round bubble, the video filling it, with its progress around the edge"),
)

@Composable
private fun LayoutChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Choice(CardLayout.Large, "Large cards", "One video across the width, picture first"),
        Choice(CardLayout.List, "List", "Picture on the left, more videos on screen"),
        Choice(CardLayout.Grid, "Grid", "Videos side by side, for browsing quickly"),
    )
    val labels = listOf(
        Choice(TabLabels.Always, "Always", "Every tab shows its name under its icon"),
        Choice(TabLabels.Selected, "Only the open tab", "Quieter: the other tabs are icons only"),
        Choice(TabLabels.Never, "Never", "Icons only, for the cleanest bar"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Lists of videos")
        ChoiceCards(options, appearance.cards, { layout -> store.update { it.copy(cards = layout) } })
        if (appearance.cards == CardLayout.Grid) {
            Heading("Columns")
            Segments(listOf(0, 2, 3, 4), appearance.gridColumns.takeIf { it in 2..4 } ?: 0, { if (it == 0) "Auto" else "$it" }, { n ->
                store.update { it.copy(gridColumns = n) }
            })
        }
        // A computer has the guide down the side rather than a bar of tabs.
        if (!LocalWide.current) {
            Heading("Names in the bottom bar")
            ChoiceCards(labels, appearance.tabLabels, { shown -> store.update { it.copy(tabLabels = shown) } })
            Heading("Tabs in the bottom bar")
            Text("Drag the handles to change their order. Home and the Library always stay.", style = Blazix.type.caption)
            TabOrder(store)
            if (appearance.tabOrder.isNotEmpty()) {
                Text(
                    "Reset order",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { store.update { it.copy(tabOrder = emptyList()) } }.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
        }
        // The tab the app opens on, of those in the bar.
        Heading("Opens on")
        val services = services
        val start = rememberPreferences().startTab
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            appearance.tabsInOrder(Tab.entries.map { it.name }).filter { it !in appearance.hiddenTabs }.forEach { name ->
                Chip(name, start == name, { services.preferences.update { it.copy(startTab = name) } })
            }
        }
    }
}

/**
 * The bottom bar's tabs as rows to drag by their handles into the person's order, each with
 * its switch, except Home and the Library, which always stay. The order is kept as the drag ends.
 */
@Composable
private fun TabOrder(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val all = Tab.entries.map { it.name }
    var order by remember(appearance.tabOrder) { mutableStateOf(appearance.tabsInOrder(all)) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    val heights = remember { mutableMapOf<String, Int>() }
    Column(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) {
        order.forEach { name ->
            key(name) {
                val (title, help) = TAB_ROWS.getValue(name)
                val lifted = dragging == name
                Row(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { heights[name] = it.height }
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else 0f }
                        .background(if (lifted) Blazix.colors.raised else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        BlazixIcons.Grip,
                        "Move $title",
                        Modifier.padding(start = 10.dp).size(22.dp).pointerInput(name) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = name
                                    offset = 0f
                                },
                                onDragEnd = {
                                    dragging = null
                                    offset = 0f
                                    store.update { it.copy(tabOrder = order) }
                                },
                                onDragCancel = {
                                    dragging = null
                                    offset = 0f
                                },
                            ) { change, drag ->
                                change.consume()
                                offset += drag.y
                                val at = order.indexOf(name)
                                // Past half of the next row, the two swap places and the lifted row keeps under the finger.
                                val below = order.getOrNull(at + 1)
                                val above = order.getOrNull(at - 1)
                                if (below != null && offset > (heights[below] ?: 0) / 2f) {
                                    order = order.toMutableList().apply { add(at + 1, removeAt(at)) }
                                    offset -= heights[below] ?: 0
                                } else if (above != null && offset < -(heights[above] ?: 0) / 2f) {
                                    order = order.toMutableList().apply { add(at - 1, removeAt(at)) }
                                    offset += heights[above] ?: 0
                                }
                            }
                        },
                        tint = Blazix.colors.muted,
                    )
                    if (name == Tab.Home.name || name == Tab.Library.name) {
                        Row(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
                                Text(help, style = Blazix.type.caption)
                            }
                            Text("Always", style = Blazix.type.caption)
                        }
                    } else {
                        ToggleRow(title, help, name !in appearance.hiddenTabs, { shown ->
                            store.update { it.copy(hiddenTabs = if (shown) it.hiddenTabs - name else (it.hiddenTabs + name).distinct()) }
                        }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Each tab's name and what it holds, for the rows that order them. */
private val TAB_ROWS = mapOf(
    "Home" to ("Home" to "Your feed, opened first unless you choose another"),
    "Shorts" to ("Shorts" to "Short videos in a feed of their own; they still show in Home"),
    "Explore" to ("Explore" to "Topics, music and what you may like"),
    "Offline" to ("Offline" to "Your downloads; they also open from the Library"),
    "Library" to ("Library" to "History, playlists, settings and more"),
)

@Composable
private fun TextChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Choice(TextScale.Small, "Small", "More on screen at once"),
        Choice(TextScale.Standard, "Standard", "The size the app was drawn for"),
        Choice(TextScale.Large, "Large", "Easier to read at arm's length"),
        Choice(TextScale.Largest, "Largest", "The biggest words, for comfortable reading"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Size of the words")
        ChoiceCards(options, appearance.text, { scale -> store.update { it.copy(text = scale) } })
    }
}

@Composable
private fun CaptionChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val sizes = listOf(
        Choice(CaptionSize.Small, "Small", "Covers less of the picture"),
        Choice(CaptionSize.Standard, "Standard", "The usual size"),
        Choice(CaptionSize.Large, "Large", "Easier to read from the sofa"),
        Choice(CaptionSize.Largest, "Largest", "The biggest captions"),
    )
    val looks = listOf(
        Choice(CaptionLook.Box, "Dark box", "White words on a soft dark box"),
        Choice(CaptionLook.Shadow, "Shadow", "White words with a shadow, no box"),
        Choice(CaptionLook.Yellow, "Yellow", "Yellow words on a dark box, the easiest to read"),
        Choice(CaptionLook.Custom, "Custom", "Your own letters, colours and edges, chosen below"),
    )
    val style = appearance.captionStyle
    val change = { next: CaptionStyle -> store.update { it.withCaptionStyle(next) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Size of captions")
        ChoiceCards(sizes, appearance.captionSize, { size -> store.update { it.copy(captionSize = size) } })
        Heading("How captions look")
        ChoiceCards(looks, appearance.captionLook, { look -> store.update { it.withCaptionLook(look) } })
        Heading("Your own look")
        Text("Change any of these and the look becomes Custom.", style = Blazix.type.caption)
        CaptionSample()
        CaptionRow("Font") {
            CAPTION_FONTS.forEach { (font, name) -> Chip(name, style.font == font, { change(style.copy(font = font)) }) }
        }
        CaptionRow("Text colour") {
            CaptionColor.entries.forEach { color ->
                Swatch(Color(color.argb), style.color == color, color.name, { change(style.copy(color = color)) }, edged = true)
            }
        }
        CaptionRow("Text opacity") {
            CaptionOpacity.entries.reversed().filter { it != CaptionOpacity.Clear }.forEach { opacity ->
                Chip("${opacity.percent}%", style.opacity == opacity, { change(style.copy(opacity = opacity)) })
            }
        }
        CaptionRow("Background colour") {
            (listOf(CaptionColor.Black) + CaptionColor.entries.filter { it != CaptionColor.Black }).forEach { color ->
                Swatch(Color(color.argb), style.background == color, color.name, { change(style.copy(background = color)) }, edged = true)
            }
        }
        CaptionRow("Background opacity") {
            CaptionOpacity.entries.forEach { opacity ->
                Chip("${opacity.percent}%", style.backgroundOpacity == opacity, { change(style.copy(backgroundOpacity = opacity)) })
            }
        }
        CaptionRow("Character edge") {
            CAPTION_EDGES.forEach { (edge, name) -> Chip(name, style.edge == edge, { change(style.copy(edge = edge)) }) }
        }
    }
}

/** A strip of video with a caption on it, beside the rows that change it, so each change shows where it is made. */
@Composable
private fun CaptionSample() {
    Box(Modifier.fillMaxWidth().aspectRatio(3.2f).clip(BlazixShapes.card).background(Color.Black)) {
        AsyncImage(SAMPLE_VIDEOS[0].picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        CaptionText(
            "This is how captions will look on your videos.",
            fullscreen = false,
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
        )
    }
}

/** One of the caption look's own choices: its name, and its options in as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptionRow(title: String, options: @Composable () -> Unit) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options() }
    }
}

private val CAPTION_FONTS = listOf(
    CaptionFont.Sans to "Standard",
    CaptionFont.Serif to "Serif",
    CaptionFont.Mono to "Monospace",
    CaptionFont.Casual to "Casual",
    CaptionFont.SmallCaps to "Small capitals",
)

private val CAPTION_EDGES = listOf(
    CaptionEdge.Plain to "None",
    CaptionEdge.Outline to "Outline",
    CaptionEdge.Shadow to "Drop shadow",
    CaptionEdge.Raised to "Raised",
    CaptionEdge.Depressed to "Depressed",
)

@Composable
private fun MotionChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Choice(MotionLevel.Full, "Full", "Everything glides, rises and responds to touch"),
        Choice(MotionLevel.Reduced, "Reduced", "Soft fades only, nothing slides or grows"),
        Choice(MotionLevel.Off, "Off", "Changes happen at once"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Movement")
        ChoiceCards(options, appearance.motion, { level -> store.update { it.copy(motion = level) } })
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = Blazix.type.heading)

/** What the phone's screen shows: the app, the app with its mini player, or a video's page with its controls or a caption. */
internal enum class PreviewScreen { App, Mini, Player, Captions }

/**
 * The phone at the top of the page, drawn to [phone]'s measure, with the app on its screen as the
 * section shows it. The phone stays still while its screen fades from one to the next. Tapping the
 * video on the player's page hides and shows its controls, as in the player.
 */
@Composable
private fun PhonePreview(phone: PhoneMockup, screen: PreviewScreen, modifier: Modifier = Modifier) {
    var controls by remember { mutableStateOf(true) }
    val prefs = rememberPreferences()
    PhoneFrame(
        phone,
        modifier.clearAndSetSemantics {
            contentDescription = "Preview of the app with these choices"
            if (screen == PreviewScreen.Player) {
                onClick(if (controls) "Hide the controls" else "Show the controls") {
                    controls = !controls
                    true
                }
            }
        },
    ) {
        AnimatedContent(
            targetState = screen,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(tween(BlazixMotion.ENTER_MS / 2)).togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS))) },
            label = "screen",
        ) { shown ->
            when (shown) {
                PreviewScreen.App -> HomeMock()
                PreviewScreen.Mini -> HomeMock { MiniPlayerMock(prefs.miniPlayer) }
                PreviewScreen.Player -> WatchMock(phone.canvasWidth.dp, controls, onTap = { controls = !controls })
                PreviewScreen.Captions -> WatchMock(phone.canvasWidth.dp, controls = false, onTap = null, caption = true)
            }
        }
    }
}

/**
 * A modern phone drawn to [phone]'s measure: a slightly lighter rim round a thin black bezel, large
 * corners that follow the screen's, the power button and the volume rocker on its right, and a soft
 * shadow under it. [screen] is laid out on a usual phone's screen, [PhoneMockup.canvasWidth] wide, at
 * a density scaled down to fit, so the app inside keeps every proportion and nothing in it is cut off.
 */
@Composable
private fun PhoneFrame(phone: PhoneMockup, modifier: Modifier = Modifier, screen: @Composable () -> Unit) {
    val body = RoundedCornerShape(phone.bodyCorner.dp)
    Box(modifier.size(phone.outerWidth.dp, phone.bodyHeight.dp)) {
        SideButton(phone, top = 0.2f, length = 0.075f)
        SideButton(phone, top = 0.3f, length = 0.13f)
        Box(
            Modifier
                .align(Alignment.Center)
                .size(phone.bodyWidth.dp, phone.bodyHeight.dp)
                .shadow((phone.bodyWidth * 0.07f).dp, body, ambientColor = Color.Black, spotColor = Color.Black)
                .background(RIM, body)
                .padding(phone.rim.dp)
                .background(BEZEL, RoundedCornerShape((phone.bodyCorner - phone.rim).dp))
                .padding(phone.bezel.dp)
                .clip(RoundedCornerShape(phone.screenCorner.dp))
                .background(Blazix.colors.ground),
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * phone.scale, density.fontScale)) {
                // The phone draws its own bars, so the real screen's are not left for the app inside to make room for.
                Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.systemBars)) { screen() }
            }
        }
    }
}

/** One of the phone's side buttons, on its right, from [top] down [length], each a share of its height; tucked behind the body. */
@Composable
private fun BoxScope.SideButton(phone: PhoneMockup, top: Float, length: Float) {
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset(y = (phone.bodyHeight * top).dp)
            .size(width = (phone.buttonDepth + phone.rim * 2).dp, height = (phone.bodyHeight * length).dp)
            .background(SIDE_BUTTON, RoundedCornerShape(phone.buttonDepth.dp)),
    )
}

/** The phone's metal rim, lighter where the light catches it; the bezel inside it; and the side buttons. */
private val RIM = Brush.linearGradient(listOf(Color(0xFF7A7A82), Color(0xFF34343A), Color(0xFF26262B), Color(0xFF5C5C64)))
private val BEZEL = Color(0xFF09090B)
private val SIDE_BUTTON = Brush.verticalGradient(listOf(Color(0xFF6A6A72), Color(0xFF3A3A40), Color(0xFF5A5A62)))

/** The status bar's height and the gesture bar's at the foot, on the phone's screen. */
private val STATUS_BAR = 32.dp
private val GESTURE_BAR = 18.dp

/** The time, the camera's punch hole and the signal, Wi-Fi and battery, in the theme's colours. */
@Composable
private fun StatusBar() {
    val ink = Blazix.colors.text
    Box(Modifier.fillMaxWidth().height(STATUS_BAR)) {
        Text(
            "9:41",
            style = TextStyle(fontFamily = Blazix.type.sansFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ink),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 22.dp),
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .size(12.dp)
                .background(Color(0xFF050507), CircleShape)
                .border(1.dp, Color(0xFF1E1E26), CircleShape),
        )
        StatusIcons(ink, Modifier.align(Alignment.CenterEnd).padding(end = 20.dp))
    }
}

/** The signal, Wi-Fi and battery, drawn as Android's status bar shows them. */
@Composable
private fun StatusIcons(ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 44.dp, height = 12.dp)) {
        val unit = size.height / 12f
        // The signal: a triangle rising to the right.
        drawPath(
            Path().apply {
                moveTo(0f, 12 * unit)
                lineTo(11 * unit, 12 * unit)
                lineTo(11 * unit, 0f)
                close()
            },
            ink,
        )
        // Wi-Fi: a fan opening upwards.
        val reach = 12 * unit
        drawArc(ink, 225f, 90f, useCenter = true, topLeft = Offset(23.5f * unit - reach, 12 * unit - reach), size = Size(reach * 2, reach * 2))
        // The battery, upright and nearly full.
        drawRect(ink, topLeft = Offset(38 * unit, 0f), size = Size(3 * unit, 1.5f * unit))
        drawRoundRect(ink, topLeft = Offset(36 * unit, 1.5f * unit), size = Size(7 * unit, 10.5f * unit), cornerRadius = CornerRadius(1.5f * unit))
    }
}

/** The strip at the foot of the screen with the gesture handle, over [ground]. */
@Composable
private fun GestureBar(ground: Color) {
    Box(Modifier.fillMaxWidth().height(GESTURE_BAR).background(ground), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 108.dp, height = 4.dp).clip(BlazixShapes.pill).background(Blazix.colors.text.copy(alpha = 0.55f)))
    }
}

/**
 * Home as the app draws it: the header with the name or the service's logo, search and the account,
 * the topic chips, the feed in the chosen layout, and the bottom bar with the tabs kept, in their order.
 * [overlay] draws over the feed, above the tabs, as the mini player does.
 */
@Composable
private fun HomeMock(overlay: @Composable BoxScope.() -> Unit = {}) {
    val colors = Blazix.colors
    Column(Modifier.fillMaxSize().background(colors.ground)) {
        StatusBar()
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = false)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Wordmark()
                    Spacer(Modifier.weight(1f))
                    IconButton(BlazixIcons.Search, "Search", {})
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Avatar(rememberAccount(), 32) }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = false).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Chip("All", true, {})
                    Topic.entries.take(4).forEach { Chip(it.title, false, {}) }
                }
                VideoFeed(SAMPLE_VIDEOS + MORE_SAMPLE_VIDEOS, onOpen = {}, modifier = Modifier.padding(horizontal = 20.dp))
            }
            overlay()
        }
        BottomBar(selected = Tab.Home, onSelect = {})
        GestureBar(colors.bar)
    }
}

/** The mini player in the chosen style, placed and sized as the player puts a video away, over the feed and above the tabs. */
@Composable
private fun BoxScope.MiniPlayerMock(style: MiniPlayer) {
    val colors = Blazix.colors
    val video = SAMPLE_VIDEOS[1]
    val state = sampleState()
    val played = state.positionMs.toFloat() / state.durationMs
    if (style == MiniPlayer.Floating) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 12.dp)
                .width(166.dp)
                .aspectRatio(16f / 9f)
                .shadow(10.dp, shape)
                .clip(shape)
                .background(Color.Black),
        ) {
            AsyncImage(video.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            FloatingButton(BlazixIcons.Close, 15, Modifier.align(Alignment.TopEnd))
            FloatingButton(BlazixIcons.Pause, 14, Modifier.align(Alignment.BottomStart))
            PlayedLine(played, Color.White.copy(alpha = 0.3f))
        }
    } else {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
                .fillMaxWidth()
                .height(MiniHeight)
                .clip(BlazixShapes.card)
                .background(colors.raised),
        ) {
            Row(Modifier.fillMaxSize().padding(start = MiniHeight * 16f / 9f), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(shownTitle(video.id.value, video.title), style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(video.channelName.orEmpty(), style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(BlazixIcons.Pause, "Pause", {})
                IconButton(BlazixIcons.Close, "Close", {}, tint = colors.muted)
            }
            AsyncImage(
                video.picture,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(MiniHeight * 16f / 9f).height(MiniHeight).clip(RoundedCornerShape(8.dp)).background(Color.Black),
            )
            PlayedLine(played, colors.line)
        }
    }
}

/** Play or close on the floating window: white on a dark round. */
@Composable
private fun FloatingButton(icon: ImageVector, size: Int, modifier: Modifier) {
    Box(modifier.padding(6.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size.dp))
    }
}

/** How far the video has got, along the mini player's foot. */
@Composable
private fun BoxScope.PlayedLine(played: Float, track: Color) {
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(track)) {
        Box(Modifier.fillMaxWidth(played.coerceIn(0f, 1f)).fillMaxHeight().background(Blazix.colors.accent))
    }
}

/**
 * A video's page as the app draws it: the video under the status bar with the real controls over it in
 * the chosen layout and seek bar, or a caption in the chosen size and look; the ambient glow when it is
 * on; and under it the title, the channel with its actions and Up next. [canvasWidth] is the screen's
 * width it is laid out at; [onTap] on the picture hides and shows the controls.
 */
@Composable
private fun WatchMock(canvasWidth: Dp, controls: Boolean, onTap: (() -> Unit)?, caption: Boolean = false) {
    val colors = Blazix.colors
    val video = SAMPLE_VIDEOS[0]
    val state = sampleState()
    Box(Modifier.fillMaxSize().background(colors.ground)) {
        if (Blazix.appearance.ambient) {
            AmbientGlow(video.id.value, null, { state }, STATUS_BAR, canvasWidth * 9f / 16f, Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxSize()) {
            StatusBar()
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
                    .then(if (onTap != null) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onTap) else Modifier),
            ) {
                AsyncImage(video.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (caption) {
                    CaptionText(
                        "This is how captions will look on your videos.",
                        fullscreen = false,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                    )
                } else if (controls) {
                    ControlsLayer(
                        state,
                        PlayerActions(onMinimize = {}, onPrevious = {}, onFullscreen = {}, onSettings = {}, onNext = {}, onCaptions = {}),
                        fullscreen = false,
                        chapters = SAMPLE_CHAPTERS,
                        segments = emptyList(),
                        replays = SAMPLE_REPLAYS,
                        mostReplayedMs = emptyList(),
                        onToggle = {},
                        onSeek = {},
                    )
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState(), enabled = false).padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = Blazix.type.heading.fontSize * 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = colors.text)) { append(video.channelName.orEmpty()) }
                            append("   ${video.viewsText}   ${video.publishedText}")
                            withStyle(SpanStyle(color = colors.text)) { append("   more") }
                        },
                        style = Blazix.type.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Initial(video.channelName, Modifier.size(38.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.height(36.dp).clip(BlazixShapes.pill).background(colors.text).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Subscribe", style = Blazix.type.label.copy(color = colors.ground), maxLines = 1)
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        listOf(BlazixIcons.ThumbUp, BlazixIcons.ThumbDown, BlazixIcons.Share, BlazixIcons.Offline, BlazixIcons.Dots).forEach { icon ->
                            Box(Modifier.weight(1f, fill = false).widthIn(max = 40.dp).fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                                Icon(icon, null, tint = colors.text, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Up next", style = Blazix.type.heading, modifier = Modifier.weight(1f))
                    Text("Autoplay", style = Blazix.type.caption, modifier = Modifier.padding(end = 8.dp))
                    Toggle(true)
                }
                VideoFeed(SAMPLE_VIDEOS.drop(1) + MORE_SAMPLE_VIDEOS, onOpen = {})
            }
            GestureBar(colors.ground)
        }
    }
}

/** A sample video a third of the way in and moving, so the bar shows how it plays. */
@Composable
internal fun sampleState(): PlayerState {
    val moving = rememberInfiniteTransition(label = "sample")
    val at by moving.animateFloat(0.28f, 0.48f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "at")
    return PlayerState(id = "sample", playing = true, positionMs = (SAMPLE_LENGTH_MS * at).toLong(), durationMs = SAMPLE_LENGTH_MS, bufferedMs = (SAMPLE_LENGTH_MS * 0.66f).toLong())
}

private const val SAMPLE_LENGTH_MS = 635_000L

internal val SAMPLE_CHAPTERS = listOf(
    Chapter("Opening", 0, null),
    Chapter("The meadow", 150_000, null),
    Chapter("Troublemakers", 330_000, null),
    Chapter("The plan", 480_000, null),
)

internal val SAMPLE_REPLAYS = listOf(0.2f, 0.35f, 0.3f, 0.5f, 0.9f, 0.6f, 0.4f, 0.3f, 0.7f, 0.45f, 0.3f, 0.2f)
