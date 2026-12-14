package com.blazify.video.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.account.Account
import com.blazify.video.core.browse.Item
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.ShelfVideoCard
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.SavedList
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/**
 * The You page on a computer, as the service's site lays it out: who is here, large, with the ways to the account,
 * the look and settings; then a row for each list kept here, History, Playlists, Watch later and Liked videos,
 * each with View all and arrows; then the channels followed and the app's other places under them.
 */
@Composable
internal fun WideYou(
    navigator: Navigator,
    account: Account?,
    list: LazyListState,
    following: @Composable () -> Unit,
    playlists: @Composable () -> Unit,
    places: @Composable () -> Unit,
    yours: @Composable () -> Unit,
) {
    val library = rememberLibrary()
    fun videos(of: SavedList): List<Item.Video> = when (of) {
        SavedList.History -> library.history
        SavedList.Liked -> library.liked
        else -> library.watchLater
    }.mapNotNull { it.toItem() }.filter { !it.isShort }.take(SHELF_MOST)
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = footRoom(40.dp)),
        verticalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        item("head") { YouHead(account, navigator) }
        item("history") { YouShelf("History", videos(SavedList.History), navigator, "Videos you watch show here.") { navigator.open(Screen.Saved(SavedList.History)) } }
        item("playlists") { playlists() }
        item("later") { YouShelf("Watch later", videos(SavedList.WatchLater), navigator, "Save videos to watch later from their menu.") { navigator.open(Screen.Saved(SavedList.WatchLater)) } }
        item("liked") { YouShelf("Liked videos", videos(SavedList.Liked), navigator, "Videos you like show here.") { navigator.open(Screen.Saved(SavedList.Liked)) } }
        if (library.subscriptions.isNotEmpty()) item("following") { following() }
        item("places") { places() }
        item("yours") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Make it yours", style = SHELF_TITLE)
                yours()
            }
        }
    }
}

/** Who is here: their picture, name and handle, large, and pills to the account, the look and settings. */
@Composable
private fun YouHead(account: Account?, navigator: Navigator) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Initial(account?.name ?: "You", Modifier.size(120.dp), picture = account?.picture)
        Spacer(Modifier.width(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(account?.name ?: "You", style = Blazix.type.display.copy(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(
                when {
                    account == null -> "Not signed in · everything you keep stays on this computer"
                    account.handle != null -> account.handle!!
                    else -> "Signed in"
                },
                style = Blazix.type.body.copy(color = Blazix.colors.muted),
                maxLines = 1,
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeadPill(BlazixIcons.Person, if (account == null) "Sign in" else "Account") { navigator.open(Screen.Account) }
                HeadPill(BlazixIcons.Palette, "Look & feel") { navigator.open(Screen.LookAndFeel) }
                HeadPill(BlazixIcons.Settings, "Settings") { navigator.open(Screen.Settings) }
            }
        }
    }
}

@Composable
private fun HeadPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    val press = rememberPress()
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) Blazix.colors.raised else Blazix.colors.surface, tween(120))
    Row(
        Modifier.height(36.dp).pressScale(press).clip(BlazixShapes.pill).background(fill).hoverable(hover)
            .clickable(interactionSource = press, indication = null, onClick = onClick).padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = Blazix.colors.text, modifier = Modifier.size(18.dp))
        Text(label, style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** One list as a row of cards: its name, View all and arrows along the top; a line saying what goes here while it is empty. */
@Composable
private fun YouShelf(title: String, videos: List<Item.Video>, navigator: Navigator, empty: String, onViewAll: () -> Unit) {
    val row = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun move(way: Int) {
        scope.launch { row.animateScrollBy(row.layoutInfo.viewportSize.width * 0.8f * way) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = SHELF_TITLE, modifier = Modifier.weight(1f))
            if (videos.isNotEmpty()) {
                ViewAll(onViewAll)
                Spacer(Modifier.width(8.dp))
                ShelfArrow(BlazixIcons.Back, "Back", row.canScrollBackward) { move(-1) }
                ShelfArrow(BlazixIcons.Forward, "On", row.canScrollForward) { move(1) }
            }
        }
        if (videos.isEmpty()) {
            Text(empty, style = Blazix.type.caption)
        } else {
            LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(videos, key = { it.id.value }) { video -> ShelfVideoCard(video, { navigator.open(video) }, Modifier.width(CARD)) }
            }
        }
    }
}

@Composable
private fun ViewAll(onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit) Blazix.colors.surface else Blazix.colors.ground, tween(120))
    Box(
        Modifier.height(36.dp).clip(BlazixShapes.pill).background(fill).border(1.dp, Blazix.colors.line, BlazixShapes.pill).hoverable(hover)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text("View all", style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold)) }
}

@Composable
private fun ShelfArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    val fill by animateColorAsState(if (lit && enabled) Blazix.colors.raised else Blazix.colors.ground, tween(120))
    Box(
        Modifier.size(36.dp).alpha(if (enabled) 1f else 0.35f).clip(CircleShape).background(fill).hoverable(hover)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) }
}

private val SHELF_TITLE @Composable get() = Blazix.type.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
private val CARD = 240.dp
private const val SHELF_MOST = 24
