package com.blazify.video.ui.screens

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import com.blazify.video.ui.blocks.StackedThumbnail
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.music.Mood
import com.blazify.video.core.music.MusicCard
import com.blazify.video.core.music.MusicFilter
import com.blazify.video.core.music.MusicKind
import com.blazify.video.core.music.MusicPage
import com.blazify.video.core.music.MusicPlaylistPage
import com.blazify.video.core.music.MusicSongs
import com.blazify.video.core.music.MusicShelf
import com.blazify.video.core.music.Song
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.DownloadManySheet
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.RowsSkeleton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/** Music shelves loaded a page at a time, kept with the screen. */
@Stable
internal class MusicPager(private val first: suspend () -> MusicPage?, private val more: suspend (String) -> MusicPage?) {
    var shelves by mutableStateOf(emptyList<MusicShelf>())
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var started = false
    val hasMore: Boolean get() = next != null

    suspend fun start() {
        if (started) return
        started = true
        load(first)
    }

    suspend fun loadMore() {
        val key = next ?: return
        if (loading) return
        load { more(key) }
    }

    suspend fun retry() {
        if (shelves.isEmpty()) {
            started = false
            start()
        } else {
            loadMore()
        }
    }

    private suspend fun load(fetch: suspend () -> MusicPage?) {
        loading = true
        failed = false
        val page = offScreen { fetch() }
        loading = false
        if (page == null) {
            failed = true
            return
        }
        shelves = shelves + page.shelves.filter { it.title.isNotBlank() || it.songs.isNotEmpty() || it.cards.isNotEmpty() }
        next = page.next
    }
}

/**
 * The music hub: moods and genres to pick from, the charts and new releases, and
 * the music home's shelves of songs, albums, playlists and artists, page after
 * page; the search icon looks for songs, videos, albums, artists or playlists.
 */
@Composable
fun MusicScreen(navigator: Navigator) {
    val services = services
    var searching by remember { mutableStateOf(false) }
    val pager = rememberKept("music-home") { MusicPager({ services.engine.music.home() }, { services.engine.music.more(it) }) }
    val moods = rememberLoad("music-moods", Unit) { services.engine.music.moods() }
    val list = rememberKept("music-list") { LazyListState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) { pager.start() }

    val wide = LocalWide.current
    Column(Modifier.fillMaxSize()) {
        // On a computer the greeting at the top of the page stands in for the heading, with search beside Play.
        if (!wide || searching) {
            ScreenHeader("Music", { if (searching) searching = false else navigator.back() }) {
                if (!searching) IconButton(BlazixIcons.Search, "Search music", { searching = true })
            }
        }
        if (searching) {
            MusicSearch(navigator)
            return@Column
        }
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = if (wide) PaddingValues(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 32.dp) else PagePadding,
            verticalArrangement = Arrangement.spacedBy(if (wide) 30.dp else 18.dp),
        ) {
            if (wide) {
                item("hero") {
                    val songs = pager.shelves.flatMap { it.songs }.distinctBy { it.id }
                    val covers = pager.shelves.flatMap { shelf -> shelf.cards.mapNotNull { it.picture } }.ifEmpty { songs.mapNotNull { it.picture } }
                    MusicHero(songs, covers, navigator, onSearch = { searching = true })
                }
            }
            item("moods") {
                val state = moods.state
                if (state is Load.Ready) {
                    LazyRow(Modifier.riseIn(0), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item("charts") { Chip("Charts", false, { navigator.open(Screen.MusicMore("FEmusic_charts", "Charts")) }) }
                        item("new") { Chip("New releases", false, { navigator.open(Screen.MusicMore("FEmusic_new_releases_albums", "New releases")) }) }
                        // A mood can be a genre as well ("Party" is both), and two rows with one key end the app.
                        items((state.value.moods + state.value.genres).distinctBy { it.title }, key = { "mood:${it.title}" }) { mood ->
                            Chip(mood.title, false, { navigator.open(Screen.MusicMood(mood)) })
                        }
                    }
                }
            }
            musicShelves(pager.shelves, navigator, wide = wide)
            item("footer") {
                when {
                    pager.failed -> ProblemState({ scope.launch { pager.retry() } }, message = "Couldn't load music. Check the connection and try again.")
                    pager.loading && pager.shelves.isEmpty() -> RowsSkeleton(6)
                    pager.hasMore -> {
                        LaunchedEffect(pager.shelves.size) { pager.loadMore() }
                        Box(Modifier.fillMaxWidth().height(24.dp))
                    }
                }
            }
        }
    }
}

/** Searching the music side: a field, what to look for, and the results as shelves. */
@Composable
private fun MusicSearch(navigator: Navigator) {
    val services = services
    val colors = Blazix.colors
    val focus = LocalFocusManager.current
    var text by rememberKept("music-typed") { mutableStateOf("") }
    var query by rememberKept("music-query") { mutableStateOf("") }
    var filter by rememberKept("music-filter") { mutableStateOf(MusicFilter.All) }
    val results = rememberLoad("music-results", "$query|$filter") { if (query.isBlank()) null else services.engine.music.search(query, filter) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(BlazixShapes.pill).background(colors.surface).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(BlazixIcons.Search, null, tint = colors.muted, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Songs, albums, artists", style = Blazix.type.body.copy(color = colors.faint))
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = Blazix.type.body,
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        query = text.trim()
                        focus.clearFocus()
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (text.isNotEmpty()) IconButton(BlazixIcons.Close, "Clear", { text = "" }, tint = colors.muted)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MusicFilter.entries) { each -> Chip(filterName(each), filter == each, { filter = each }) }
        }
        if (query.isBlank()) {
            EmptyState(BlazixIcons.Music, "Find any song", "Search by a song's name, its words, an album or an artist.")
            return@Column
        }
        when (val state = results.state) {
            Load.Loading -> RowsSkeleton(6)
            Load.Failed -> ProblemState(results::retry)
            is Load.Ready -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (state.value.shelves.isEmpty()) item("none") { EmptyState(BlazixIcons.Search, "Nothing found", "Try other words, or look for everything.") }
                musicShelves(state.value.shelves, navigator, wholeLists = true)
            }
        }
    }
}

private fun filterName(filter: MusicFilter) = when (filter) {
    MusicFilter.All -> "All"
    MusicFilter.Songs -> "Songs"
    MusicFilter.Videos -> "Videos"
    MusicFilter.Albums -> "Albums"
    MusicFilter.Artists -> "Artists"
    MusicFilter.Playlists -> "Playlists"
}

/**
 * Shelves as the music side lays them out: songs as a list with Play all, everything else as a row of tiles. On a
 * computer, [wide], songs go three columns wide a page at a time, and the tiles are larger with arrows.
 */
internal fun LazyListScope.musicShelves(shelves: List<MusicShelf>, navigator: Navigator, wholeLists: Boolean = false, wide: Boolean = false) {
    if (wide) {
        shelves.forEachIndexed { index, shelf ->
            val key = "shelf$index:${shelf.title}"
            if (shelf.songs.isNotEmpty()) item("$key-songs") { WideSongShelf(shelf, navigator, wholeList = wholeLists) }
            if (shelf.cards.isNotEmpty()) item("$key-cards") { WideCardShelf(shelf, navigator, showTitle = shelf.songs.isEmpty()) }
        }
        return
    }
    shelves.forEachIndexed { index, shelf ->
        val key = "shelf$index:${shelf.title}"
        item("$key-title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(shelf.title, style = Blazix.type.heading, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (shelf.songs.size > 1) {
                    Text(
                        "Play all",
                        style = Blazix.type.label.copy(color = Blazix.colors.accent),
                        modifier = Modifier.clip(BlazixShapes.pill).clickable { navigator.player.playSongs(shelf.songs, title = shelf.title.ifBlank { null }) }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                shelf.moreId?.let { more ->
                    Text(
                        "More",
                        style = Blazix.type.caption,
                        modifier = Modifier.clip(BlazixShapes.pill).clickable { navigator.open(Screen.MusicMore(more, shelf.title)) }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        if (shelf.songs.isNotEmpty()) {
            val shown = if (wholeLists) shelf.songs else shelf.songs.take(SONGS_ON_SHELF)
            itemsIndexed(shown, key = { at, song -> "$key-song$at:${song.id.value}" }) { at, song ->
                SongRow(song, onClick = { navigator.player.playSongs(shelf.songs, from = at, title = shelf.title.ifBlank { null }) })
            }
        }
        if (shelf.cards.isNotEmpty()) {
            item("$key-cards") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shelf.cards.distinctBy { "${it.kind}:${it.id}" }, key = { "${it.kind}:${it.id}" }) { card -> MusicTile(card) { navigator.open(card) } }
                }
            }
        }
    }
}

/** How many songs a shelf shows before its More. */
private const val SONGS_ON_SHELF = 6

/** A song in a list: its square picture, its name, its artists and album, and its length. A long press opens its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SongRow(song: Song, onClick: () -> Unit, number: Int? = null, modifier: Modifier = Modifier) {
    val menu = LocalItemMenu.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(BlazixShapes.small)
            .combinedClickable(onClick = onClick, onLongClick = menu?.let { open -> { open(song.toVideo()) } })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (number != null) {
            Text("$number", style = Blazix.type.label.copy(color = Blazix.colors.muted), textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
        } else {
            AsyncImage(song.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(BlazixShapes.small).background(Blazix.colors.surface))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(song.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(song.artistNames.ifEmpty { null }, song.album?.title, song.plays).joinToString(" • "),
                style = Blazix.type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.lengthSeconds?.let { Text(durationText(it), style = Blazix.type.caption) }
    }
}

/** An album, playlist, artist or song as a tile: square picture (round for an artist), name, and what it is. */
@Composable
internal fun MusicTile(card: MusicCard, onClick: () -> Unit) {
    val round = card.kind == MusicKind.Artist
    Column(
        Modifier.width(TILE).clip(BlazixShapes.small).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        // Albums and playlists stand stacked, as lists of songs do in the service's apps.
        if (card.kind == MusicKind.Album || card.kind == MusicKind.Playlist) {
            StackedThumbnail(card.picture, Modifier.width(TILE), aspect = 1f)
        } else {
            AsyncImage(
                card.picture,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(TILE).clip(if (round) CircleShape else BlazixShapes.small).background(Blazix.colors.surface),
            )
        }
        Text(card.title, style = Blazix.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = if (round) TextAlign.Center else TextAlign.Start)
        card.subtitle?.let { Text(it, style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

private val TILE = 148.dp

/** An album's page: its picture, name and artists, Play, Shuffle and Download all, and its songs in order. */
@Composable
fun MusicAlbumScreen(id: String, title: String?, navigator: Navigator) {
    val services = services
    val album = rememberLoad("album", id) { services.engine.music.album(id) }
    var downloading by remember { mutableStateOf(false) }
    (album.state as? Load.Ready)?.value?.takeIf { downloading }?.let { page ->
        DownloadManySheet(page.title, load = { page.songs.map { it.toVideo() } }, counts = null, onClose = { downloading = false }, songs = true)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader((album.state as? Load.Ready)?.value?.title ?: title.orEmpty(), { navigator.back() })
        when (val state = album.state) {
            Load.Loading -> RowsSkeleton(8, Modifier.padding(20.dp))
            Load.Failed -> ProblemState(album::retry)
            is Load.Ready -> {
                val page = state.value
                LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item("head") {
                        CollectionHead(page.picture, page.title, page.artists.joinToString(", ") { it.name }, page.subtitle, round = false) {
                            page.artists.firstNotNullOfOrNull { it.id }?.let { artist -> navigator.open(Screen.MusicArtist(artist, page.artists.first().name)) }
                        }
                    }
                    item("buttons") {
                        PlayButtons(
                            count = page.songs.size,
                            onPlay = { shuffle -> navigator.player.playSongs(page.songs, shuffle = shuffle, title = page.title) },
                            onDownload = { downloading = true },
                        )
                    }
                    page.description?.let { words -> item("about") { Text(words, style = Blazix.type.caption, maxLines = 4, overflow = TextOverflow.Ellipsis) } }
                    itemsIndexed(page.songs, key = { at, song -> "track$at:${song.id.value}" }) { at, song ->
                        SongRow(song, onClick = { navigator.player.playSongs(page.songs, from = at, title = page.title) }, number = at + 1)
                    }
                }
            }
        }
    }
}

/** A music playlist's songs, its first part and then the parts after it, read as the list nears its end, or all at once. */
@Stable
internal class PlaylistSongs(private val more: suspend (String) -> MusicSongs?) {
    var songs by mutableStateOf(emptyList<Song>())
        private set
    var reading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var next: String? = null
    private var started = false
    val hasMore: Boolean get() = next != null && songs.size < SONGS_AT_MOST

    fun start(page: MusicPlaylistPage) {
        if (started) return
        started = true
        songs = page.songs
        next = page.next
    }

    /** Reads the next part, unless one is being read or the last one failed; [again] tries again after a failure. */
    suspend fun readMore(again: Boolean = false) {
        val key = next ?: return
        if (reading || (failed && !again)) return
        reading = true
        failed = false
        val part = offScreen { more(key) }
        reading = false
        if (part == null) {
            failed = true
            return
        }
        songs = songs + part.songs
        next = part.next
    }

    /** Reads every part still to come, up to a few hundred songs, for Play, Shuffle and Download all to have the whole list. */
    suspend fun readAll(): List<Song> {
        while (hasMore && !failed) readMore()
        return songs
    }
}

/** The most songs of one playlist read for playing or downloading it all. */
private const val SONGS_AT_MOST = 500

/** A playlist's page: its picture, name and who made it, Play, Shuffle and Download all, and its songs, part after part. */
@Composable
fun MusicPlaylistScreen(id: String, title: String?, navigator: Navigator) {
    val services = services
    val playlist = rememberLoad("music-playlist", id) { services.engine.music.playlist(id) }
    val all = rememberKept("music-playlist-songs", id) { PlaylistSongs { services.engine.music.playlistMore(it) } }
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    (playlist.state as? Load.Ready)?.value?.let(all::start)
    val name = (playlist.state as? Load.Ready)?.value?.title ?: title.orEmpty()
    if (downloading) {
        // The whole playlist: its later parts are read first, up to a few hundred songs.
        DownloadManySheet(name.ifEmpty { "this playlist" }, load = { all.readAll().map { it.toVideo() } }, counts = null, onClose = { downloading = false }, songs = true)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(name, { navigator.back() })
        when (val state = playlist.state) {
            Load.Loading -> RowsSkeleton(8, Modifier.padding(20.dp))
            Load.Failed -> ProblemState(playlist::retry)
            is Load.Ready -> {
                val page = state.value
                LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item("head") { CollectionHead(page.picture, page.title, page.author, page.subtitle, round = false) }
                    item("buttons") {
                        // Play and Shuffle take the whole list, so its later parts are read first.
                        PlayButtons(
                            count = all.songs.size,
                            busy = all.reading,
                            onPlay = { shuffle -> scope.launch { navigator.player.playSongs(all.readAll(), shuffle = shuffle, title = page.title) } },
                            onDownload = { downloading = true },
                        )
                    }
                    itemsIndexed(all.songs, key = { at, song -> "song$at:${song.id.value}" }) { at, song ->
                        SongRow(song, onClick = { navigator.player.playSongs(all.songs, from = at, title = page.title) })
                    }
                    item("more") {
                        when {
                            all.failed -> ProblemState({ scope.launch { all.readMore(again = true) } }, message = "Couldn't load more songs. Check the connection and try again.")
                            all.hasMore -> {
                                LaunchedEffect(all.songs.size) { all.readMore() }
                                RowsSkeleton(2)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** An artist's page: their picture and following, Play, Shuffle, Download all and All songs, their top songs, and shelves of their music. */
@Composable
fun MusicArtistScreen(id: String, name: String?, navigator: Navigator) {
    val services = services
    val artist = rememberLoad("artist", id) { services.engine.music.artist(id) }
    var downloading by remember { mutableStateOf(false) }
    (artist.state as? Load.Ready)?.value?.takeIf { downloading }?.let { page ->
        DownloadManySheet("the top songs of ${page.name}", load = { page.songs.map { it.toVideo() } }, counts = null, onClose = { downloading = false }, songs = true)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader((artist.state as? Load.Ready)?.value?.name ?: name.orEmpty(), { navigator.back() })
        when (val state = artist.state) {
            Load.Loading -> RowsSkeleton(8, Modifier.padding(20.dp))
            Load.Failed -> ProblemState(artist::retry)
            is Load.Ready -> {
                val page = state.value
                val wide = LocalWide.current
                LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item("head") { CollectionHead(page.picture, page.name, page.subscribers?.let { "$it subscribers" }, null, round = true) }
                    item("buttons") {
                        PlayButtons(
                            count = page.songs.size,
                            onPlay = { shuffle -> navigator.player.playSongs(page.songs, shuffle = shuffle, title = page.name) },
                            onDownload = { downloading = true },
                        ) {
                            page.songsPlaylistId?.let { all -> item { ActionPill(BlazixIcons.Music, "All songs", { navigator.open(Screen.MusicPlaylist(all, "${page.name}: songs")) }) } }
                        }
                    }
                    if (page.songs.isNotEmpty()) item("top-title") { SectionHeader("Top songs", Modifier.padding(top = 8.dp)) }
                    itemsIndexed(page.songs, key = { at, song -> "top$at:${song.id.value}" }) { at, song ->
                        SongRow(song, onClick = { navigator.player.playSongs(page.songs, from = at, title = page.name) })
                    }
                    page.description?.let { words -> item("about") { Text(words, style = Blazix.type.caption, maxLines = 5, overflow = TextOverflow.Ellipsis) } }
                    musicShelves(page.shelves, navigator, wide = wide)
                }
            }
        }
    }
}

/** The playlists for one mood or genre, as shelves. */
@Composable
fun MusicMoodScreen(mood: Mood, navigator: Navigator) {
    val services = services
    val page = rememberLoad("mood", mood.browseId + mood.params) { services.engine.music.mood(mood) }
    MusicShelvesPage(mood.title, page.state, page::retry, navigator)
}

/** Whatever a shelf's More, the charts or new releases lead to. */
@Composable
fun MusicMoreScreen(browseId: String, title: String, navigator: Navigator) {
    val services = services
    val page = rememberLoad("music-more", browseId) { services.engine.music.shelf(browseId) }
    MusicShelvesPage(title, page.state, page::retry, navigator)
}

@Composable
private fun MusicShelvesPage(title: String, state: Load<MusicPage>, retry: () -> Unit, navigator: Navigator) {
    val wide = LocalWide.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, { navigator.back() })
        when (state) {
            Load.Loading -> RowsSkeleton(8, Modifier.padding(20.dp))
            Load.Failed -> ProblemState(retry)
            is Load.Ready -> LazyColumn(
                contentPadding = if (wide) PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 32.dp) else PagePadding,
                verticalArrangement = Arrangement.spacedBy(if (wide) 30.dp else 18.dp),
            ) {
                musicShelves(state.value.shelves, navigator, wholeLists = true, wide = wide)
            }
        }
    }
}

/** The top of an album, playlist or artist page: a big picture over its name and who made it. */
@Composable
private fun CollectionHead(picture: String?, title: String, byline: String?, detail: String?, round: Boolean, onByline: (() -> Unit)? = null) {
    val colors = Blazix.colors
    // On a computer, as a desktop music app has it: the cover on the left, the name large beside it.
    if (LocalWide.current) {
        Row(
            Modifier
                .fillMaxWidth()
                .riseIn(0)
                .clip(BlazixShapes.card)
                .background(Brush.linearGradient(listOf(colors.accent.copy(alpha = 0.22f), colors.accent.copy(alpha = 0.04f), Color.Transparent)))
                .padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            AsyncImage(
                picture,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(220.dp).shadow(24.dp, if (round) CircleShape else RoundedCornerShape(16.dp)).clip(if (round) CircleShape else RoundedCornerShape(16.dp)).background(colors.surface),
            )
            Column(Modifier.weight(1f).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                detail?.let { Text(it, style = Blazix.type.label.copy(color = colors.muted)) }
                Text(title, style = Blazix.type.heading.copy(fontSize = 42.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                byline?.let {
                    Text(
                        it,
                        style = Blazix.type.title.copy(fontSize = 16.sp, color = if (onByline != null) colors.accent else colors.text),
                        modifier = if (onByline != null) Modifier.clip(BlazixShapes.pill).clickable(onClick = onByline) else Modifier,
                    )
                }
            }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().riseIn(0).background(Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.10f), Color.Transparent)), BlazixShapes.card).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            picture,
            null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(208.dp).aspectRatio(1f).clip(if (round) CircleShape else BlazixShapes.card).background(colors.surface),
        )
        Text(title, style = Blazix.type.heading, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        byline?.let {
            Text(
                it,
                style = Blazix.type.label.copy(color = if (onByline != null) colors.accent else colors.muted),
                modifier = if (onByline != null) Modifier.clip(BlazixShapes.pill).clickable(onClick = onByline).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier,
            )
        }
        detail?.let { Text(it, style = Blazix.type.caption) }
    }
}

/**
 * Play from the first song, all of them shuffled, and Download all, which asks how; [more] adds keys after them.
 * The row scrolls sideways when the keys don't fit. While [busy] reads the rest of the list, they wait.
 */
@Composable
private fun PlayButtons(count: Int, onPlay: (shuffle: Boolean) -> Unit, onDownload: () -> Unit, busy: Boolean = false, more: LazyListScope.() -> Unit = {}) {
    val downloads = services.downloads
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        item { PrimaryButton("Play", onClick = { if (!busy && count > 0) onPlay(false) }) }
        item { ActionPill(BlazixIcons.Shuffle, "Shuffle", { if (!busy) onPlay(true) }, enabled = count > 1 && !busy) }
        if (downloads != null) item { ActionPill(BlazixIcons.Offline, "Download all", onDownload, enabled = count > 0) }
        more()
    }
}
