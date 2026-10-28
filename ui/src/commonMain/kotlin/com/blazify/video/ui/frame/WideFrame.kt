package com.blazify.video.ui.frame

import com.blazify.video.core.browse.Topic
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Wordmark
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.screens.AvatarButton
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * True where the app has a computer's room, as in a desktop window or on a large tablet: a bar across the
 * top with the search in its middle, a guide down the left in place of the tabs, and feeds as a grid of
 * cards, as the service's site lays itself out.
 */
val LocalWide = compositionLocalOf { false }

/** From this width the app is laid out as on a computer. */
val WIDE_MIN: Dp = 840.dp

/** From this width the guide down the left shows its words, and the channels followed under them. */
val GUIDE_FULL_MIN: Dp = 1200.dp

/** The guide's width, folded to its icons and open with its words. */
val GUIDE_MINI: Dp = 72.dp
val GUIDE_FULL: Dp = 232.dp

/** The narrowest a card in a wide feed's grid is, which decides how many columns fit. */
val WIDE_CARD_MIN: Dp = 300.dp

/**
 * The bar across the top of a wide window, as the service's site has it: the guide's button and the name on the
 * left; in the middle a search box to type into, its search button joined to its end, and the microphone where
 * there is one; on the right the reminders and the account.
 */
@Composable
fun WideTopBar(navigator: Navigator, onGuide: () -> Unit) {
    val services = services
    val hidden = Blazix.appearance.hiddenTabs
    var typed by remember { mutableStateOf("") }
    fun go() = navigator.search(typed, Tab.Explore.name in hidden)
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR).background(Blazix.colors.ground).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(BlazixIcons.Rows, "Guide", onGuide)
        Box(Modifier.padding(start = 8.dp).clip(BlazixShapes.small).clickable { navigator.select(Tab.Home) }.padding(horizontal = 6.dp, vertical = 4.dp)) { Wordmark() }
        Row(Modifier.weight(1f).padding(horizontal = 40.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.widthIn(max = SEARCH_MAX).weight(1f, fill = false).fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(SEARCH_START)
                        .background(Blazix.colors.ground)
                        .border(1.dp, Blazix.colors.line, SEARCH_START)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (typed.isEmpty()) Text("Search", style = Blazix.type.body.copy(color = Blazix.colors.faint), maxLines = 1)
                    BasicTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        textStyle = Blazix.type.body.copy(color = Blazix.colors.text),
                        cursorBrush = SolidColor(Blazix.colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { go() }),
                        modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) { go(); true } else false
                        },
                    )
                }
                Box(
                    Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .clip(SEARCH_END)
                        .background(Blazix.colors.surface)
                        .border(1.dp, Blazix.colors.line, SEARCH_END)
                        .clickable { go() },
                    contentAlignment = Alignment.Center,
                ) { Icon(BlazixIcons.Search, "Search", tint = Blazix.colors.text, modifier = Modifier.size(22.dp)) }
            }
            services.listen?.let { listen ->
                Box(
                    Modifier.padding(start = 12.dp).size(40.dp).clip(CircleShape).background(Blazix.colors.surface).clickable {
                        listen { heard -> typed = heard; navigator.search(heard, Tab.Explore.name in hidden) }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(BlazixIcons.Mic, "Search by voice", tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) }
            }
        }
        IconButton(BlazixIcons.Bell, "Reminders", { navigator.open(Screen.Reminders) })
        Spacer(Modifier.width(8.dp))
        AvatarButton { navigator.open(Screen.Account) }
    }
}

/**
 * The guide down the left of a wide window, in place of the tabs, as the service's site has it. Folded: Home,
 * Shorts, Subscriptions, Explore and You, each an icon over its word. Open: Home, Shorts and Subscriptions; You,
 * with history, playlists, Watch later, liked videos, downloads and moments; the channels followed; Explore,
 * with music and the topics; then Settings and Look & feel.
 */
@Composable
fun SideGuide(navigator: Navigator, open: Boolean) {
    val screen = navigator.current.screen
    val atRoot = screen is Screen.Root
    if (!open) {
        Column(Modifier.width(GUIDE_MINI).fillMaxHeight().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MiniLine(BlazixIcons.Home, "Home", atRoot && navigator.tab == Tab.Home) { navigator.select(Tab.Home) }
            MiniLine(BlazixIcons.Shorts, "Shorts", atRoot && navigator.tab == Tab.Shorts) { navigator.select(Tab.Shorts) }
            MiniLine(BlazixIcons.Queue, "Subscriptions", false) { navigator.openSubscriptions() }
            MiniLine(BlazixIcons.Explore, "Explore", atRoot && navigator.tab == Tab.Explore) { navigator.select(Tab.Explore) }
            MiniLine(BlazixIcons.Library, "You", atRoot && navigator.tab == Tab.Library) { navigator.select(Tab.Library) }
        }
        return
    }
    val library = rememberLibrary()
    Column(Modifier.width(GUIDE_FULL).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        GuideLine(BlazixIcons.Home, "Home", atRoot && navigator.tab == Tab.Home) { navigator.select(Tab.Home) }
        GuideLine(BlazixIcons.Shorts, "Shorts", atRoot && navigator.tab == Tab.Shorts) { navigator.select(Tab.Shorts) }
        GuideLine(BlazixIcons.Queue, "Subscriptions") { navigator.openSubscriptions() }
        GuideDivider()
        GuideHeading("You", onClick = { navigator.select(Tab.Library) })
        GuideLine(BlazixIcons.History, "History", screen == Screen.Saved(SavedList.History)) { navigator.open(Screen.Saved(SavedList.History)) }
        GuideLine(BlazixIcons.Save, "Playlists", screen == Screen.Playlists) { navigator.open(Screen.Playlists) }
        GuideLine(BlazixIcons.Later, "Watch later", screen == Screen.Saved(SavedList.WatchLater)) { navigator.open(Screen.Saved(SavedList.WatchLater)) }
        GuideLine(BlazixIcons.ThumbUp, "Liked videos", screen == Screen.Saved(SavedList.Liked)) { navigator.open(Screen.Saved(SavedList.Liked)) }
        GuideLine(BlazixIcons.Offline, "Downloads", atRoot && navigator.tab == Tab.Offline) { navigator.select(Tab.Offline) }
        GuideLine(BlazixIcons.Star, "Moments", screen == Screen.Moments) { navigator.open(Screen.Moments) }
        if (library.subscriptions.isNotEmpty()) {
            GuideDivider()
            GuideHeading("Subscriptions", onClick = { navigator.open(Screen.Saved(SavedList.Subscriptions)) })
            library.subscriptions.take(GUIDE_CHANNELS).forEach { channel ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(BlazixShapes.small)
                        .clickable { navigator.open(Screen.Channel(channel.id, channel.name)) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Initial(channel.name, Modifier.size(24.dp), picture = channel.picture)
                    Text(channel.name, style = Blazix.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (library.subscriptions.size > GUIDE_CHANNELS) {
                GuideLine(BlazixIcons.Down, "Show more") { navigator.open(Screen.Saved(SavedList.Subscriptions)) }
            }
        }
        GuideDivider()
        GuideHeading("Explore", onClick = { navigator.select(Tab.Explore) })
        GuideLine(BlazixIcons.Music, "Music", screen == Screen.Music) { navigator.open(Screen.Music) }
        Topic.entries.filter { it != Topic.Music }.forEach { topic ->
            GuideLine(topicIcon(topic), topic.title, screen == Screen.TopicPage(topic)) { navigator.open(Screen.TopicPage(topic)) }
        }
        GuideDivider()
        GuideLine(BlazixIcons.Settings, "Settings", screen == Screen.Settings) { navigator.open(Screen.Settings) }
        GuideLine(BlazixIcons.Palette, "Look & feel", screen == Screen.LookAndFeel) { navigator.open(Screen.LookAndFeel) }
        Spacer(Modifier.height(16.dp))
    }
}

/** A topic's icon in the guide. */
private fun topicIcon(topic: Topic): ImageVector = when (topic) {
    Topic.Music -> BlazixIcons.Music
    Topic.News -> BlazixIcons.Globe
    Topic.Sports -> BlazixIcons.Bolt
    Topic.Live -> BlazixIcons.Signal
    Topic.Learning -> BlazixIcons.Sparkle
    Topic.Gaming -> BlazixIcons.Tv
    Topic.Fashion -> BlazixIcons.Palette
    Topic.Vr -> BlazixIcons.Eye
}

@Composable
private fun MiniLine(icon: ImageVector, label: String, chosen: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .fillMaxWidth()
            .clip(BlazixShapes.small)
            .background(if (chosen) Blazix.colors.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(top = 16.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(24.dp))
        Text(label, style = Blazix.type.caption.copy(fontSize = 10.sp, color = Blazix.colors.text), maxLines = 1)
    }
}

@Composable
private fun GuideHeading(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(BlazixShapes.small).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = Blazix.type.title.copy(fontSize = 16.sp))
        Icon(BlazixIcons.Forward, null, tint = Blazix.colors.text, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun GuideDivider() = HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Blazix.colors.raised)

@Composable
private fun GuideLine(icon: ImageVector, label: String, chosen: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(BlazixShapes.small)
            .background(if (chosen) Blazix.colors.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
        Text(label, style = Blazix.type.body.copy(color = Blazix.colors.text, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
    }
}

/** How many columns of cards a wide feed of [width] holds. */
fun wideColumns(width: Dp): Int = (width / WIDE_CARD_MIN).toInt().coerceIn(2, WIDE_MAX_COLUMNS)

private val TOP_BAR = 56.dp
private val SEARCH_MAX = 640.dp
private val SEARCH_START = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
private val SEARCH_END = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
private const val GUIDE_CHANNELS = 12
private const val WIDE_MAX_COLUMNS = 6
