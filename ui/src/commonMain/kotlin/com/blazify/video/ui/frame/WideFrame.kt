package com.blazify.video.ui.frame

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

/** The bar across the top of a wide window: the guide's button and the name, the search in the middle, the account. */
@Composable
fun WideTopBar(navigator: Navigator, onGuide: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR).background(Blazix.colors.ground).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(BlazixIcons.Rows, "Guide", onGuide)
        Box(Modifier.padding(start = 6.dp).clip(BlazixShapes.small).clickable { navigator.select(Tab.Home) }.padding(6.dp)) { Wordmark() }
        Box(Modifier.weight(1f).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            val hidden = Blazix.appearance.hiddenTabs
            Row(
                Modifier
                    .widthIn(max = SEARCH_MAX)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(BlazixShapes.pill)
                    .background(Blazix.colors.surface)
                    .clickable { navigator.openSearch(Tab.Explore.name in hidden) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(BlazixIcons.Search, null, tint = Blazix.colors.muted, modifier = Modifier.size(20.dp))
                Text("Search", style = Blazix.type.body.copy(color = Blazix.colors.faint), maxLines = 1)
            }
        }
        AvatarButton { navigator.open(Screen.Account) }
    }
}

/**
 * The guide down the left of a wide window, in place of the tabs: folded, an icon with its word under it for
 * each tab; open, each tab on its own line, then the channels followed and Settings, as the service's site has.
 */
@Composable
fun SideGuide(navigator: Navigator, open: Boolean) {
    val hidden = Blazix.appearance.hiddenTabs
    val order = Blazix.appearance.tabsInOrder(TAB_ITEMS.map { it.tab.name })
    val tabs = TAB_ITEMS.sortedBy { order.indexOf(it.tab.name) }.filter { it.tab.name !in hidden || it.tab in ALWAYS_SHOWN }
    if (!open) {
        Column(Modifier.width(GUIDE_MINI).fillMaxHeight().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            tabs.forEach { item ->
                val chosen = item.tab == navigator.tab
                Column(
                    Modifier
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .fillMaxWidth()
                        .clip(BlazixShapes.small)
                        .background(if (chosen) Blazix.colors.surface else Blazix.colors.ground)
                        .clickable { navigator.select(item.tab) }
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(item.icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
                    Text(item.label, style = Blazix.type.caption.copy(fontSize = 10.sp, color = Blazix.colors.text), maxLines = 1)
                }
            }
        }
        return
    }
    val library = rememberLibrary()
    Column(Modifier.width(GUIDE_FULL).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        tabs.forEach { item -> GuideLine(item.icon, item.label, item.tab == navigator.tab) { navigator.select(item.tab) } }
        if (library.subscriptions.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Blazix.colors.raised)
            Text("Subscriptions", style = Blazix.type.title.copy(fontSize = 15.sp), modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
            library.subscriptions.take(GUIDE_CHANNELS).forEach { channel ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(BlazixShapes.small)
                        .clickable { navigator.open(Screen.Channel(channel.id, channel.name)) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Initial(channel.name, Modifier.size(24.dp), picture = channel.picture)
                    Text(channel.name, style = Blazix.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (library.subscriptions.size > GUIDE_CHANNELS) {
                GuideLine(BlazixIcons.Down, "Show all") { navigator.open(Screen.Saved(SavedList.Subscriptions)) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Blazix.colors.raised)
        GuideLine(BlazixIcons.Settings, "Settings", false) { navigator.open(Screen.Settings) }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun GuideLine(icon: ImageVector, label: String, chosen: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(BlazixShapes.small)
            .background(if (chosen) Blazix.colors.surface else Blazix.colors.ground)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Icon(icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
        Text(label, style = Blazix.type.body.copy(color = Blazix.colors.text), maxLines = 1)
    }
}

/** How many columns of cards a wide feed of [width] holds. */
fun wideColumns(width: Dp): Int = (width / WIDE_CARD_MIN).toInt().coerceIn(2, WIDE_MAX_COLUMNS)

private val TOP_BAR = 56.dp
private val SEARCH_MAX = 640.dp
private const val GUIDE_CHANNELS = 12
private const val WIDE_MAX_COLUMNS = 6
