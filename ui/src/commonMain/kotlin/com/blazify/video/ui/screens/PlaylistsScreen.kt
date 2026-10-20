package com.blazify.video.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.core.library.LibraryState
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.NewPlaylistAsk
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.rememberAccount
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.videosText
import com.blazify.video.ui.blocks.StackedThumbnail
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix

/** A playlist in the Library's shelf or on the Playlists page: one the person made, or one they saved. */
internal class ShelfPlaylist(
    val key: String,
    val title: String,
    val about: String,
    val picture: String?,
    val count: String?,
    val at: Long,
    val mine: Boolean,
    val music: Boolean,
    val open: (Navigator) -> Unit,
)

/**
 * The person's own playlists and the ones they saved, newest first. [own] says which of the saved ones
 * are the person's own on their account, which count among theirs.
 */
internal fun shelfPlaylists(library: LibraryState, own: (String) -> Boolean = { false }): List<ShelfPlaylist> =
    (library.myPlaylists.map { playlist ->
        ShelfPlaylist(
            "mine:" + playlist.id, playlist.name, "Playlist · ${videosText(playlist.videos.size)}", playlist.picture,
            playlist.videos.size.toString(), playlist.at, mine = true, music = false,
        ) { it.open(Screen.MyPlaylist(playlist.id)) }
    } + library.playlists.map { saved ->
        // Albums and music mixes from the service's music side keep these marks in their ids.
        val music = saved.id.startsWith("OLAK5uy") || saved.id.startsWith("RDCLAK") || saved.id.startsWith("MPRE")
        ShelfPlaylist(
            "saved:" + saved.id, saved.title, listOfNotNull(saved.channelName ?: "Playlist", saved.sizeText).joinToString(" · "), saved.picture,
            saved.sizeText?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() }, saved.at, mine = own(saved.id), music = music,
        ) { it.open(Screen.Playlist(saved.id, saved.title)) }
    }).sortedByDescending { it.at }

/** The Library's playlists, as the service's app shows them: stacked cards in a row, with the way to all of them. */
@Composable
internal fun PlaylistsShelf(playlists: List<ShelfPlaylist>, navigator: Navigator, onNew: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Playlists", style = Blazix.type.heading, modifier = Modifier.weight(1f))
            IconButton(BlazixIcons.Plus, "New playlist", onNew)
            if (playlists.isNotEmpty()) {
                Text("See all", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clickable { navigator.open(Screen.Playlists) }.padding(8.dp))
            }
        }
        if (playlists.isEmpty()) {
            Text("Make playlists of your own: tap Save under any video and pick New playlist, or save one you like.", style = Blazix.type.caption)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(playlists, key = { it.key }) { playlist -> StackCard(playlist, navigator, Modifier.width(156.dp)) }
            }
        }
    }
}

/** A playlist as a stacked picture with its name and what it is, for the shelf and the Playlists page's stacks. */
@Composable
private fun StackCard(playlist: ShelfPlaylist, navigator: Navigator, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Column(
        modifier.pressScale(press, 0.97f).clickable(interactionSource = press, indication = null) { playlist.open(navigator) },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StackedThumbnail(playlist.picture, Modifier.fillMaxWidth(), count = playlist.count)
        Text(playlist.title, style = Blazix.type.title.copy(fontSize = Blazix.type.label.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Text(playlist.about, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A playlist as a row, a small stacked picture beside its words, for the Playlists page's list. */
@Composable
private fun ListRow(playlist: ShelfPlaylist, navigator: Navigator) {
    val press = rememberPress()
    Row(
        Modifier.fillMaxWidth().pressScale(press, 0.98f).clickable(interactionSource = press, indication = null) { playlist.open(navigator) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StackedThumbnail(playlist.picture, Modifier.width(120.dp), count = playlist.count)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(playlist.title, style = Blazix.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(playlist.about, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The orders and kinds the Playlists page shows. */
private enum class PlaylistOrder(val title: String) { Recent("Recent"), AtoZ("A–Z"), ZtoA("Z–A") }
private enum class PlaylistKind(val title: String) { All("All"), Yours("Yours"), Saved("Saved"), Music("Music") }

/**
 * Every playlist, as the service's app shows them: in the order picked, recent, A to Z or Z to A, of the
 * kind picked, and as stacked cards or a list, switched at the top right.
 */
@Composable
fun PlaylistsScreen(navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    var order by rememberKept("order") { mutableStateOf(PlaylistOrder.Recent) }
    var kind by rememberKept("kind") { mutableStateOf(PlaylistKind.All) }
    var stacks by rememberKept("stacks") { mutableStateOf(true) }
    val account = rememberAccount()
    val scope = rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    if (naming) NewPlaylistAsk(navigator, scope, onClose = { naming = false }, onProblem = { problem = it })
    // Signed in, which saved playlists are the person's own is asked of the account once, so Yours holds them.
    var ownRead by remember { mutableStateOf(false) }
    LaunchedEffect(account != null) {
        if (account == null) return@LaunchedEffect
        val probe = library.history.firstOrNull()?.id ?: library.liked.firstOrNull()?.id ?: return@LaunchedEffect
        offScreen { services.engine.accountPlaylists.forVideo(probe) }
        ownRead = true
    }
    val own: (String) -> Boolean = if (account != null && ownRead) services.engine.accountPlaylists::isOwn else { _ -> false }
    val shown = shelfPlaylists(library, own)
        .filter {
            when (kind) {
                PlaylistKind.All -> true
                PlaylistKind.Yours -> it.mine
                PlaylistKind.Saved -> !it.mine
                PlaylistKind.Music -> it.music
            }
        }
        .let { all ->
            when (order) {
                PlaylistOrder.Recent -> all
                PlaylistOrder.AtoZ -> all.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                PlaylistOrder.ZtoA -> all.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
            }
        }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Playlists", { navigator.back() }) {
            IconButton(BlazixIcons.Plus, "New playlist", { naming = true })
            IconButton(if (stacks) BlazixIcons.Rows else BlazixIcons.Grid, if (stacks) "Show as a list" else "Show as stacks", { stacks = !stacks })
        }
        LazyVerticalGrid(
            GridCells.Fixed(if (stacks) 2 else 1),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(if (stacks) 18.dp else 14.dp),
        ) {
            item("chips", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistOrder.entries.forEach { way -> Chip(way.title, order == way, { order = way }) }
                        Spacer(Modifier.width(6.dp))
                        PlaylistKind.entries.forEach { each -> Chip(each.title, kind == each, { kind = each }) }
                    }
                    problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
                }
            }
            if (shown.isEmpty()) {
                item("empty", span = { GridItemSpan(maxLineSpan) }) { Text("No playlists of this kind yet.", style = Blazix.type.caption) }
            }
            items(shown, key = { it.key }) { playlist ->
                if (stacks) StackCard(playlist, navigator) else ListRow(playlist, navigator)
            }
        }
    }
}
