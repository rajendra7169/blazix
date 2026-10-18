package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.SearchFilter
import com.blazify.video.core.browse.Topic
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.bakedCorners
import com.blazify.video.ui.blocks.bakesCorners
import com.blazify.video.ui.blocks.nameColor
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay

/**
 * Explore: one search field at the top. Before searching it shows the topic
 * pages and recent searches; while typing, suggestions; after, the results,
 * which the chips narrow to one kind.
 */
@Composable
fun ExploreScreen(navigator: Navigator) {
    val services = services
    val library = rememberLibrary()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberKept("text") { mutableStateOf("") }
    var query by rememberKept("query") { mutableStateOf<String?>(null) }
    var filter by rememberKept("filter") { mutableStateOf(SearchFilter.All) }
    var typing by remember { mutableStateOf(false) }

    fun search(words: String) {
        val trimmed = words.trim()
        if (trimmed.isEmpty()) return
        text = trimmed
        query = trimmed
        typing = false
        keyboard?.hide()
        focus.clearFocus()
        services.library.searched(trimmed)
    }

    Column(Modifier.fillMaxSize()) {
        SearchField(
            text,
            onChange = { text = it },
            onSearch = { search(text) },
            onFocus = { typing = it },
            onClear = {
                text = ""
                query = null
            },
            Modifier.padding(20.dp, 12.dp, 20.dp, 8.dp),
            onHeard = ::search,
        )
        val shown = query
        when {
            typing && text.trim() != shown -> Suggestions(text, library.searches, ::search, onForget = services.library::forgetSearch)
            shown != null -> Results(shown, filter, { filter = it }, navigator)
            else -> Browse(library.searches, ::search, navigator)
        }
    }
}

@Composable
private fun SearchField(
    text: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
    onFocus: (Boolean) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onHeard: (String) -> Unit = {},
) {
    val colors = Blazix.colors
    val services = services
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(BlazixShapes.pill).background(colors.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(BlazixIcons.Search, null, tint = colors.muted, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("Search videos, channels, playlists", style = Blazix.type.body.copy(color = colors.faint))
            BasicTextField(
                value = text,
                onValueChange = onChange,
                singleLine = true,
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) },
            )
        }
        if (text.isNotEmpty()) {
            IconButton(BlazixIcons.Close, "Clear", onClear, tint = colors.muted)
        } else {
            services.listen?.let { listen -> IconButton(BlazixIcons.Mic, "Search by voice", { listen(onHeard) }, tint = colors.muted) }
        }
    }
}

/** What people search for that starts with what was typed, and the person's own recent searches. */
@Composable
private fun Suggestions(text: String, recent: List<String>, onPick: (String) -> Unit, onForget: (String) -> Unit) {
    val services = services
    val suggestions by produceState(emptyList<String>(), text) {
        delay(SUGGEST_DELAY_MS)
        value = services.engine.suggestions.of(text)
    }
    val mine = recent.filter { it.startsWith(text.trim(), ignoreCase = true) }.take(5)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(mine, key = { "mine:$it" }) { words -> SuggestionRow(BlazixIcons.History, words, { onPick(words) }, onForget = { onForget(words) }) }
        items(suggestions.filter { it !in mine }, key = { "suggested:$it" }) { words -> SuggestionRow(BlazixIcons.Search, words, { onPick(words) }) }
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector, words: String, onClick: () -> Unit, onForget: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 24.dp, end = 12.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = Blazix.colors.muted, modifier = Modifier.size(20.dp))
        Text(words, style = Blazix.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        onForget?.let { IconButton(BlazixIcons.Close, "Forget this search", it, tint = Blazix.colors.faint) }
    }
}

private val FILTERS = listOf(
    SearchFilter.All to "All",
    SearchFilter.Videos to "Videos",
    SearchFilter.Shorts to "Shorts",
    SearchFilter.Channels to "Channels",
    SearchFilter.Playlists to "Playlists",
)

@Composable
private fun Results(query: String, filter: SearchFilter, onFilter: (SearchFilter) -> Unit, navigator: Navigator) {
    val layout = Blazix.appearance.cards
    val prefs = rememberPreferences()
    val services = services
    val results = rememberPaged(
        "results",
        "$query|$filter",
        first = { services.engine.search.first(query, filter) },
        more = { services.engine.search.more(it) },
    )
    val list = rememberKept("results-list", query, filter) { LazyListState() }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FILTERS) { (each, label) -> Chip(label, filter == each, { onFilter(each) }) }
            }
        }
        pagedFeed(results, layout, navigator::open, keyPrefix = "result:", withShorts = filter != SearchFilter.All || prefs.shortsInFeeds) {
            EmptyState(BlazixIcons.Search, "Nothing found", "Try other words, or fewer of them.")
        }
    }
}

/** Before searching: the topic pages as tiles, and the person's recent searches. */
@Composable
private fun Browse(recent: List<String>, onPick: (String) -> Unit, navigator: Navigator) {
    val list = rememberKept("browse-list") { LazyListState() }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (recent.isNotEmpty()) {
            item("recent-title") { SectionHeader("Recent searches", Modifier.padding(top = 8.dp)) }
            item("recent") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recent.take(10)) { words -> Chip(words, false, { onPick(words) }) }
                }
            }
        }
        item("topics-title") { SectionHeader("Browse", Modifier.padding(top = 8.dp)) }
        Topic.entries.chunked(2).forEachIndexed { row, pair ->
            item("topics$row") {
                Row(Modifier.riseIn(row), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { topic -> TopicTile(topic, { navigator.open(Screen.TopicPage(topic)) }, Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * A topic as a card: its colour, its name, and three of today's videos fanned
 * out at the top. The pictures are small and their corners are cut once when
 * they load, so the tilted stack scrolls smoothly even on older phones.
 */
@Composable
private fun TopicTile(topic: Topic, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val services = services
    val press = rememberPress()
    val tone = nameColor(topic.title)
    val pictures = rememberLoad("pictures", topic) {
        services.engine.topics.get(topic)?.flatMap { it.items }?.filterIsInstance<Item.Video>()?.filter { !it.isShort }
            ?.take(3)?.map { "https://i.ytimg.com/vi/${it.id.value}/mqdefault.jpg" }
    }
    Box(
        modifier
            .height(132.dp)
            .pressScale(press, 0.96f)
            .clip(BlazixShapes.card)
            .background(Brush.linearGradient(listOf(tone, tone.copy(alpha = 0.5f))))
            .clickable(interactionSource = press, indication = null, onClick = onClick),
    ) {
        (pictures.state as? Load.Ready)?.value?.let { urls -> FannedPictures(urls, Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 14.dp)) }
        Text(topic.title, style = Blazix.type.title.copy(color = TILE_INK), modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
    }
}

/** Up to three pictures fanned like cards in a hand, back to front. */
@Composable
private fun FannedPictures(urls: List<String>, modifier: Modifier) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val corner = with(density) { 8.dp.toPx() }
    Box(modifier.width(112.dp).height(64.dp)) {
        urls.take(3).forEachIndexed { index, url ->
            val (shift, angle) = FAN[index]
            val request = remember(url) {
                ImageRequest.Builder(context).data(url).size(240, 135).bakedCorners(corner).build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = shift)
                    .size(80.dp, 45.dp)
                    .graphicsLayer { rotationZ = angle }
                    .then(if (bakesCorners) Modifier else Modifier.clip(BlazixShapes.small)),
            )
        }
    }
}

/** Where each picture in the fan sits and how far it leans, back to front. */
private val FAN = listOf((-16).dp to -9f, 16.dp to 9f, 0.dp to 0f)

/** The tiles are pale in light and dark mode alike, so their words are dark ink. */
private val TILE_INK = Color(0xFF1A1A1C)

private const val SUGGEST_DELAY_MS = 150L
