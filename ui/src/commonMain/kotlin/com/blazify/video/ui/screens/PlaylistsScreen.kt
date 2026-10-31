package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.keepsTypedKeys
import com.blazify.video.ui.blocks.clickable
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
import com.blazify.video.ui.frame.LocalWide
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import com.blazify.video.core.library.LibraryState
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch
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
internal fun PlaylistsShelf(playlists: List<ShelfPlaylist>, navigator: Navigator, onNew: () -> Unit, onLinks: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Playlists", style = Blazix.type.heading, modifier = Modifier.weight(1f))
            IconButton(BlazixIcons.Plus, "New playlist", onNew)
            IconButton(BlazixIcons.Link, "Make from links", onLinks)
            if (playlists.isNotEmpty()) {
                Text("See all", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clickable { navigator.open(Screen.Playlists) }.padding(8.dp))
            }
        }
        if (playlists.isEmpty()) {
            Text("Make playlists of your own: tap Save under any video and pick New playlist, make one from links, or save one you like.", style = Blazix.type.caption)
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
/** The narrowest a playlist's stack or row gets on a computer before the grid takes a column away. */
private val WIDE_STACK = 300.dp
private val WIDE_ROW = 520.dp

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
    var linking by remember { mutableStateOf(false) }
    if (linking) MakeFromLinksSheet(navigator, onClose = { linking = false })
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
            IconButton(BlazixIcons.Link, "Make from links", { linking = true })
            IconButton(if (stacks) BlazixIcons.Rows else BlazixIcons.Grid, if (stacks) "Show as a list" else "Show as stacks", { stacks = !stacks })
        }
        // On a computer the page runs the window's width, and the stacks take as many columns as it holds.
        val wide = LocalWide.current
        LazyVerticalGrid(
            when {
                wide && stacks -> GridCells.Adaptive(WIDE_STACK)
                wide -> GridCells.Adaptive(WIDE_ROW)
                stacks -> GridCells.Fixed(2)
                else -> GridCells.Fixed(1)
            },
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

/**
 * Makes a playlist from links: pasted, or in a text file opened here. Every video in them goes in, in
 * order and each once; one playlist's link brings that playlist's videos. Its name is the one typed, else
 * the one the links give, as a playlist shared as links has on its first line. The new playlist opens,
 * with a word saying how many videos it holds, and its titles fill in as the videos are found.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MakeFromLinksSheet(navigator: Navigator, onClose: () -> Unit) {
    val services = services
    val colors = Blazix.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var making by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun make() {
        if (making || text.isBlank()) return
        making = true
        problem = null
        scope.launch {
            val found = offScreen { services.engine.videosFrom(text) }
            making = false
            when {
                found == null -> problem = "No video links found there."
                found.videos.isEmpty() -> problem = "That playlist couldn't be opened."
                else -> {
                    val title = name.trim().ifEmpty { found.name ?: "From links" }
                    val id = services.library.makePlaylist(title, found.videos)
                    services.say("Made $title with ${videosText(found.videos.size)}")
                    onClose()
                    navigator.open(Screen.MyPlaylist(id))
                }
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Make from links", style = Blazix.type.heading)
            Text("Paste links to videos, or one playlist's link, or open a text file. Every video in them goes in, in order, each once.", style = Blazix.type.caption)
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth().height(48.dp).clip(BlazixShapes.small).background(colors.raised).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                        if (name.isEmpty()) Text("Name, or the one the links give", style = Blazix.type.body.copy(color = colors.faint))
                        field()
                    }
                },
            )
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it
                    problem = null
                },
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth().height(168.dp).clip(BlazixShapes.small).background(colors.raised).padding(14.dp)) {
                        if (text.isEmpty()) Text("Paste links here, one or many", style = Blazix.type.body.copy(color = colors.faint))
                        field()
                    }
                },
            )
            problem?.let { Text(it, style = Blazix.type.caption.copy(color = colors.accent)) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                services.openFile?.let { open ->
                    Text(
                        "Open a text file",
                        style = Blazix.type.label.copy(color = colors.accent),
                        modifier = Modifier.clip(BlazixShapes.pill).clickable {
                            open { read ->
                                if (read != null) {
                                    text = read
                                    problem = null
                                }
                            }
                        }.padding(vertical = 10.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                PrimaryButton(if (making) "Making\u2026" else "Make", onClick = ::make)
            }
        }
    }
}
