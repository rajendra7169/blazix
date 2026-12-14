package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.SideRow
import com.blazify.video.ui.blocks.keepsTypedKeys
import com.blazify.video.ui.blocks.LocalRowPictureShare
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.foundation.layout.BoxWithConstraints
import com.blazify.video.ui.blocks.FetchPicturesAhead
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import com.blazify.video.ui.blocks.LocalChapterPeek
import com.blazify.video.ui.blocks.ChapterPeek
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.blazify.video.ui.frame.WIDE_PAGE
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import com.blazify.video.ui.blocks.LocalEveryShort
import com.blazify.video.core.browse.withOneShortsShelf
import com.blazify.video.core.browse.needsMoreShorts
import com.blazify.video.core.browse.SearchChip
import com.blazify.video.core.browse.recentRows
import com.blazify.video.ui.blocks.RowArrows
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.SearchFeature
import com.blazify.video.core.browse.SearchFilter
import com.blazify.video.core.browse.SearchOptions
import com.blazify.video.core.browse.SearchSort
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.browse.UploadedWithin
import com.blazify.video.core.browse.VideoLength
import com.blazify.video.core.browse.toggling
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.blocks.bakedCorners
import com.blazify.video.ui.blocks.bakesCorners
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
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.blazify_logo
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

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
    var options by rememberKept("options") { mutableStateOf(SearchOptions()) }
    var typing by remember { mutableStateOf(false) }
    // Wide, the bar across the top is the search field, so the page has none of its own.
    val wide = LocalWide.current
    // Opened from a search button elsewhere, the field takes the focus and the keyboard comes up over an empty
    // field and the recent searches. That screen shows from the very first frame, before the field has the
    // focus, so the topics never flash by on the way.
    var opening by remember { mutableStateOf(!wide && navigator.searchAsked != navigator.searchHandled) }
    val field = remember { FocusRequester() }
    LaunchedEffect(navigator.searchAsked) {
        if (navigator.searchAsked == navigator.searchHandled) return@LaunchedEffect
        navigator.searchHandled = navigator.searchAsked
        opening = !wide
        if (!wide) {
            text = ""
            query = null
        }
        withFrameNanos { }
        if (runCatching { field.requestFocus() }.isFailure) opening = false
        keyboard?.show()
    }

    fun search(words: String) {
        val trimmed = words.trim()
        if (trimmed.isEmpty()) return
        // A pasted link opens what it links to, instead of searching for its letters.
        if (trimmed.startsWith("http") && navigator.openLink(trimmed)) {
            text = ""
            keyboard?.hide()
            focus.clearFocus()
            return
        }
        text = trimmed
        query = trimmed
        typing = false
        opening = false
        keyboard?.hide()
        focus.clearFocus()
        if (services.preferences.current.keepsSearches) services.library.searched(trimmed)
    }

    // The way out of searching, as in the service's app: while typing, the keyboard goes, and with
    // nothing searched yet the screen before comes back; on results, back to Explore.
    fun leave() {
        when {
            typing || opening -> {
                keyboard?.hide()
                focus.clearFocus()
                typing = false
                opening = false
                if (query == null && text.isBlank()) navigator.back()
            }
            query != null -> {
                query = null
                text = ""
            }
            else -> navigator.back()
        }
    }
    // Words searched for from the bar across the top of a wide window.
    LaunchedEffect(navigator.pendingSearch) {
        val words = navigator.pendingSearch ?: return@LaunchedEffect
        navigator.pendingSearch = null
        search(words)
    }
    val searching = typing || opening || query != null
    // The microphone's sheet: name the song playing nearby, or search by voice.
    var soundSearch by remember { mutableStateOf(false) }
    LaunchedEffect(soundSearch) { if (soundSearch) keyboard?.hide() }
    if (soundSearch) {
        SongSheet(navigator, onSearch = ::search, onClose = { soundSearch = false })
    }
    Column(Modifier.fillMaxSize()) {
        if (!wide) SearchField(
            text,
            onChange = { text = it },
            onSearch = { search(text) },
            onFocus = {
                typing = it
                if (it) opening = false
            },
            onClear = {
                text = ""
                query = null
            },
            Modifier.padding(20.dp, 12.dp, 20.dp, 8.dp),
            onMic = { soundSearch = true },
            focus = field,
            onBack = if (searching) ::leave else null,
        )
        val shown = query
        when {
            opening || (typing && text.trim() != shown) -> Suggestions(text, library.searches, ::search, onForget = services.library::forgetSearch)
            shown != null -> Results(shown, options, { options = it }, navigator)
            // With nothing searched yet on a computer, the page starts where the guide ends, as wide as it lets it.
            else -> Box(if (wide) Modifier.widthIn(max = WIDE_PAGE) else Modifier) { Browse(library.searches, ::search, navigator) }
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
    onMic: () -> Unit = {},
    focus: FocusRequester = remember { FocusRequester() },
    onBack: (() -> Unit)? = null,
) {
    val colors = Blazix.colors
    val services = services
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(BlazixShapes.pill).background(colors.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) {
            Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Back, "Back", tint = colors.text, modifier = Modifier.size(22.dp))
            }
        } else {
            Icon(BlazixIcons.Search, null, tint = colors.muted, modifier = Modifier.size(20.dp))
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            // The hint keeps to one line, saying less on a narrow phone.
            val hint = when {
                maxWidth >= 290.dp -> "Search videos, channels, playlists"
                maxWidth >= 210.dp -> "Search videos and channels"
                else -> "Search"
            }
            if (text.isEmpty()) Text(hint, style = Blazix.type.body.copy(color = colors.faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = text,
                onValueChange = onChange,
                singleLine = true,
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.keepsTypedKeys().fillMaxWidth().focusRequester(focus).onFocusChanged { onFocus(it.isFocused) },
            )
        }
        if (text.isNotEmpty()) {
            IconButton(BlazixIcons.Close, "Clear", onClear, tint = colors.muted)
        } else {
            if (services.listen != null || services.identifySong != null) IconButton(BlazixIcons.Mic, "Identify a song or search by voice", onMic, tint = colors.muted)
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = footRoom(24.dp))) {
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

/** How much of a result's row its picture takes on a computer, up to the size the service's site lists them at. */
private const val RESULT_PICTURE_SHARE = 0.42f

@Composable
private fun Results(query: String, options: SearchOptions, onOptions: (SearchOptions) -> Unit, navigator: Navigator) {
    // On a computer, results are rows with a large picture, as the service's site lists them.
    val wide = LocalWide.current
    val layout = if (wide) CardLayout.List else Blazix.appearance.cards
    val services = services
    var narrowing by remember { mutableStateOf(false) }
    // On a computer, the chips the service itself offers for this search, and the one chosen.
    var chips by remember(query, options) { mutableStateOf(emptyList<SearchChip>()) }
    var chip by rememberKept("results-chip", query, options) { mutableStateOf<SearchChip?>(null) }
    val results = rememberPaged(
        "results",
        "$query|$options|${chip?.title}",
        first = {
            val token = chip?.token
            (if (token != null) services.engine.search.more(token) else services.engine.search.first(query, options))
                ?.also { if (it.chips.isNotEmpty()) chips = it.chips }
        },
        more = { services.engine.search.more(it) },
    )
    // A plain search always shows both: its videos, and one line of short videos. Its own answer doesn't always
    // have them, so a few more are asked for apart when it hasn't.
    val plain = chip == null && options == SearchOptions()
    var moreShorts by remember(query, plain) { mutableStateOf(emptyList<Item.Video>()) }
    val found = results.items.isNotEmpty()
    LaunchedEffect(query, plain, found) {
        if (!plain || !needsMoreShorts(results.items)) return@LaunchedEffect
        moreShorts = runCatching { services.engine.search.first(query, SearchFilter.Shorts) }.getOrNull()?.items?.filterIsInstance<Item.Video>().orEmpty()
    }
    FetchPicturesAhead(results.items)
    val list = rememberKept("results-list", query, options, chip?.title) { LazyListState() }
    // Scrolling the results puts the keyboard away, so it is never left up over them.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress) {
            keyboard?.hide()
            focus.clearFocus()
        }
    }
    // Results with chapters show them under their card, as Home does and the service's app does in search.
    val peek: @Composable (Item.Video) -> Unit = { video ->
        ChapterPeek(video) { chapter ->
            navigator.player.startAt = chapter.startMs / 1000
            navigator.open(video)
        }
    }
    // On a computer the pictures are as large as the service's site shows its results.
    val onlyShorts = found && results.items.all { it is Item.Video && it.isShort }
    CompositionLocalProvider(LocalChapterPeek provides peek, LocalRowPictureShare provides RESULT_PICTURE_SHARE, LocalEveryShort provides onlyShorts) {
    // On a computer, the window's whole width, with the margins Home has.
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("filters") {
            if (wide) {
                WideResultChips(options, onOptions, chips, chip, { chip = it }) { narrowing = true }
            } else {
                SideRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item("narrow") {
                        val count = options.narrowedBy
                        IconChip(BlazixIcons.Tune, if (count > 0) "Filters · $count" else "Filters", count > 0) { narrowing = true }
                    }
                    items(FILTERS) { (each, label) -> Chip(label, options.kind == each, { onOptions(options.copy(kind = each)) }) }
                }
            }
        }
        pagedFeed(
            results,
            layout,
            navigator::open,
            keyPrefix = "result:",
            oneLineOfShorts = plain,
            arrange = { if (plain) withOneShortsShelf(it, moreShorts) else it },
        ) {
            EmptyState(BlazixIcons.Search, "Nothing found", "Try other words, fewer of them, or fewer filters.")
        }
    }
    }
    if (narrowing) {
        if (wide) WideFiltersDialog(options, onApply = onOptions, onClose = { narrowing = false }) else FiltersSheet(options, onApply = { onOptions(it) }, onClose = { narrowing = false })
    }
}

/** One of the chips over a computer's results: its words, when it shows as chosen, and what choosing it asks for. */
private class ResultChip(val label: String, val chosen: (SearchOptions) -> Boolean, val choose: (SearchOptions) -> SearchOptions)

/** The search with none of the chips' own choices left, so one chip at a time holds, as on the service's site. */
private fun SearchOptions.plain() = copy(
    kind = SearchFilter.All,
    sort = if (sort == SearchSort.UploadDate) SearchSort.Relevance else sort,
    features = features - SearchFeature.Live,
)

private fun kindChip(label: String, kind: SearchFilter) = ResultChip(label, { it.kind == kind }, { it.plain().copy(kind = kind) })

private val RESULT_CHIPS = listOf(
    ResultChip("All", { it.kind == SearchFilter.All && it.sort != SearchSort.UploadDate && SearchFeature.Live !in it.features }, { it.plain() }),
    kindChip("Shorts", SearchFilter.Shorts),
    kindChip("Videos", SearchFilter.Videos),
    kindChip("Channels", SearchFilter.Channels),
    kindChip("Playlists", SearchFilter.Playlists),
    ResultChip("Recently uploaded", { it.kind == SearchFilter.All && it.sort == SearchSort.UploadDate }, { it.plain().copy(sort = SearchSort.UploadDate) }),
    ResultChip("Live", { it.kind == SearchFilter.All && SearchFeature.Live in it.features }, { it.plain().copy(features = it.features + SearchFeature.Live) }),
)

/**
 * The row over a computer's results, as the service's site has it: the chips on the left, those the service offers
 * for this search when it says, and Filters at the far end. The first of its chips goes back to all of the results.
 */
@Composable
private fun WideResultChips(
    options: SearchOptions,
    onOptions: (SearchOptions) -> Unit,
    offered: List<SearchChip>,
    chosen: SearchChip?,
    onChip: (SearchChip?) -> Unit,
    onFilters: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SideRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (offered.isNotEmpty()) {
                itemsIndexed(offered, key = { _, each -> each.title }) { index, each ->
                    Chip(each.title, if (chosen != null) each.title == chosen.title else index == 0, {
                        if (index == 0) onChip(null) else if (each.token != null) onChip(each)
                    })
                }
            } else {
                items(RESULT_CHIPS, key = { it.label }) { each -> Chip(each.label, each.chosen(options), { onOptions(each.choose(options)) }) }
            }
        }
        val count = options.narrowedBy
        Row(
            Modifier.height(40.dp).clip(BlazixShapes.pill).clickable(onClick = onFilters).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(if (count > 0) "Filters · $count" else "Filters", style = Blazix.type.label, maxLines = 1)
            Icon(BlazixIcons.Tune, null, tint = Blazix.colors.text, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Search filters on a computer, as the service's site lays them out: columns of words, the ones in force picked out.
 * One click applies its choice and closes; a click on one in force takes it away again.
 */
@Composable
private fun WideFiltersDialog(options: SearchOptions, onApply: (SearchOptions) -> Unit, onClose: () -> Unit) {
    fun apply(changed: SearchOptions) {
        onApply(changed)
        onClose()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(860.dp).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Search filters", style = Blazix.type.heading, modifier = Modifier.weight(1f))
                IconButton(BlazixIcons.Close, "Close", onClose)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FilterColumn("Type", FILTERS.filter { it.first != SearchFilter.All }, Modifier.weight(1f), { options.kind == it }) { kind ->
                    apply(options.copy(kind = if (options.kind == kind) SearchFilter.All else kind))
                }
                FilterColumn("Duration", LENGTHS.filter { it.first != VideoLength.AnyLength }, Modifier.weight(1f), { options.length == it }) { length ->
                    apply(options.copy(length = if (options.length == length) VideoLength.AnyLength else length))
                }
                FilterColumn("Upload date", UPLOADED.filter { it.first != UploadedWithin.AnyTime }, Modifier.weight(1f), { options.uploaded == it }) { within ->
                    apply(options.copy(uploaded = if (options.uploaded == within) UploadedWithin.AnyTime else within))
                }
                FilterColumn("Features", FEATURES, Modifier.weight(1f), { it in options.features }) { feature -> apply(options.toggling(feature)) }
                FilterColumn("Sort by", SORTS, Modifier.weight(1f), { options.sort == it }) { sort -> apply(options.copy(sort = sort)) }
            }
        }
    }
}

/** One column of search filters: its heading over a line, then its choices as words to click. */
@Composable
private fun <T> FilterColumn(heading: String, choices: List<Pair<T, String>>, modifier: Modifier, chosen: (T) -> Boolean, onPick: (T) -> Unit) {
    Column(modifier) {
        Text(heading.uppercase(), style = Blazix.type.caption.copy(color = Blazix.colors.text, fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Blazix.colors.line))
        choices.forEach { (each, label) ->
            val on = chosen(each)
            Text(
                label,
                style = Blazix.type.body.copy(color = if (on) Blazix.colors.text else Blazix.colors.muted, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                modifier = Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { onPick(each) }.padding(vertical = 10.dp),
            )
        }
    }
}

/** A chip with an icon before its words, such as the one that opens the filters. */
@Composable
private fun IconChip(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Blazix.colors
    Row(
        Modifier
            .height(40.dp)
            .clip(BlazixShapes.pill)
            .background(if (selected) colors.text else colors.surface)
            .border(1.dp, if (selected) colors.text else colors.line, BlazixShapes.pill)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (selected) colors.ground else colors.text, modifier = Modifier.size(18.dp))
        Text(label, style = Blazix.type.label.copy(color = if (selected) colors.ground else colors.text))
    }
}

/**
 * Narrows a search by order, how recent, how long and what the videos must
 * have. The choices are tried out here and only searched for on Show results.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersSheet(options: SearchOptions, onApply: (SearchOptions) -> Unit, onClose: () -> Unit) {
    var draft by remember { mutableStateOf(options) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Filters", style = Blazix.type.heading)
            Text("Sort by", style = Blazix.type.title)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SORTS.forEach { (each, label) -> Chip(label, draft.sort == each, { draft = draft.copy(sort = each) }) }
            }
            Text("Uploaded", style = Blazix.type.title)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UPLOADED.forEach { (each, label) -> Chip(label, draft.uploaded == each, { draft = draft.copy(uploaded = each) }) }
            }
            Text("Length", style = Blazix.type.title)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LENGTHS.forEach { (each, label) -> Chip(label, draft.length == each, { draft = draft.copy(length = each) }) }
            }
            Text("Must have", style = Blazix.type.title)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FEATURES.forEach { (each, label) -> Chip(label, each in draft.features, { draft = draft.toggling(each) }) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Reset",
                    style = Blazix.type.label,
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { draft = SearchOptions(kind = draft.kind) }.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                Spacer(Modifier.weight(1f))
                PrimaryButton("Show results", onClick = {
                    onApply(draft)
                    onClose()
                })
            }
        }
    }
}

private val SORTS = listOf(
    SearchSort.Relevance to "Relevance",
    SearchSort.UploadDate to "Newest",
    SearchSort.Views to "Most viewed",
    SearchSort.Rating to "Top rated",
)

private val UPLOADED = listOf(
    UploadedWithin.AnyTime to "Any time",
    UploadedWithin.LastHour to "Last hour",
    UploadedWithin.Today to "Today",
    UploadedWithin.ThisWeek to "This week",
    UploadedWithin.ThisMonth to "This month",
    UploadedWithin.ThisYear to "This year",
)

private val LENGTHS = listOf(
    VideoLength.AnyLength to "Any length",
    VideoLength.UnderFour to "Under 4 minutes",
    VideoLength.FourToTwenty to "4 to 20 minutes",
    VideoLength.OverTwenty to "Over 20 minutes",
)

private val FEATURES = listOf(
    SearchFeature.Live to "Live",
    SearchFeature.FourK to "4K",
    SearchFeature.HD to "HD",
    SearchFeature.Subtitles to "Subtitles",
    SearchFeature.CreativeCommons to "Creative Commons",
    SearchFeature.Video360 to "360°",
    SearchFeature.HDR to "HDR",
    SearchFeature.VR180 to "VR180",
)

/** Before searching: the person's recent searches, the way into music, and the topic pages as tiles. */
@Composable
private fun Browse(recent: List<String>, onPick: (String) -> Unit, navigator: Navigator) {
    val list = rememberKept("browse-list") { LazyListState() }
    val services = services
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (recent.isNotEmpty()) {
            item("recent-title") {
                SectionHeader("Recent searches", Modifier.padding(top = 8.dp), action = "Clear all", onAction = services.library::clearSearches)
            }
            item("recent") { RecentSearches(recent, onPick, onForget = services.library::forgetSearch) }
        }
        item("music") { MusicDoor(Modifier.padding(top = 8.dp).riseIn(0)) { navigator.open(Screen.Music) } }
        item("topics-title") { SectionHeader("Browse", Modifier.padding(top = 8.dp)) }
        Topic.entries.chunked(2).forEachIndexed { row, pair ->
            item("topics$row") {
                // Both tiles take the height of the taller one, so a two-line name leaves no ragged row.
                Row(Modifier.riseIn(row).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { topic -> TopicTile(topic, { navigator.open(Screen.TopicPage(topic)) }, Modifier.weight(1f).fillMaxHeight()) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Recent searches as chips in two rows that slide sideways together, so however many there are they never take
 * more than two lines above the rest. A tap searches again; the cross on a chip forgets that one search.
 */
@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit, onForget: (String) -> Unit) {
    val scroll = rememberScrollState()
    val rows = remember(recent) { recentRows(recent, RECENT_MOST) }
    Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) {
        Column(Modifier.horizontalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { words -> RecentChip(words, { onPick(words) }, { onForget(words) }) }
                }
            }
        }
        RowArrows(scroll)
    }
}

/** One recent search: its words, and a small cross that forgets it. */
@Composable
private fun RecentChip(words: String, onClick: () -> Unit, onForget: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    Row(
        Modifier
            .height(36.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(colors.surface)
            .border(1.dp, colors.line, BlazixShapes.pill)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(words, style = Blazix.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
        Box(Modifier.padding(start = 2.dp).size(28.dp).clip(CircleShape).clickable(onClick = onForget), contentAlignment = Alignment.Center) {
            Icon(BlazixIcons.Close, "Forget this search", tint = colors.muted, modifier = Modifier.size(14.dp))
        }
    }
}

/** How many recent searches the two rows hold. */
private const val RECENT_MOST = 20

/**
 * A topic as a tile: its own colour, its name, and three of today's videos
 * fanned like a hand of cards off the bottom-right corner, the first in front
 * and leaning out, the others spread behind it. The pictures' corners are cut
 * once as they load and their shadows are painted, not live, so a screen of
 * tilted pictures scrolls smoothly even on older phones.
 */
@Composable
private fun TopicTile(topic: Topic, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val services = services
    val press = rememberPress()
    val seed = Color(topic.argb)
    // Light tiles need dark words on them; the rest take white.
    val ink = if (seed.luminance() > 0.5f) Color.Black else Color.White
    val pictures = rememberLoad("pictures", topic) {
        services.engine.topics.get(topic)?.flatMap { it.items }?.filterIsInstance<Item.Video>()?.filter { !it.isShort }
            ?.take(FAN.size)?.map { "https://i.ytimg.com/vi/${it.id.value}/mqdefault.jpg" }
    }
    val art = (pictures.state as? Load.Ready)?.value.orEmpty()
    Box(
        modifier
            .heightIn(min = 92.dp)
            .pressScale(press, 0.96f)
            .clip(TileShape)
            .background(Brush.linearGradient(listOf(seed.mix(Color.White, 0.24f), seed, seed.mix(Color.Black, 0.18f))))
            .clickable(interactionSource = press, indication = null, onClick = onClick),
    ) {
        // Drawn back to front, so the first picture lies on top.
        art.take(FAN.size).withIndex().reversed().forEach { (index, url) ->
            FannedPicture(url, FAN[index], Modifier.align(Alignment.BottomEnd))
        }
        Text(
            topic.title,
            style = Blazix.type.title.copy(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
                // Clear of the pictures in the corner.
                .fillMaxWidth(if (art.isNotEmpty()) 0.64f else 1f),
        )
    }
}

/** One picture of a tile's fan: square, tilted, with a painted shadow under it. */
@Composable
private fun FannedPicture(url: String, place: FanPlace, modifier: Modifier) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val corner = with(density) { 6.dp.toPx() }
    val side = with(density) { PictureSide.roundToPx() }
    // Cut square from the middle of the frame, with its corners rounded once, as it loads.
    val request = remember(url, side) { ImageRequest.Builder(context).data(url).size(side, side).bakedCorners(corner).build() }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .offset(x = place.x, y = place.y)
            .size(PictureSide)
            .rotate(place.angle)
            // A painted shadow, not an elevation one: a screen of tilted pictures with live
            // shadows is what makes a page like this crawl on slower phones.
            .drawBehind {
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.28f),
                    topLeft = Offset(2.dp.toPx(), 4.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
            }
            .then(if (bakesCorners) Modifier else Modifier.clip(PictureShape)),
    )
}

/** Where a picture sits in a tile's fan, measured from the bottom-right corner, and how far it leans. */
private class FanPlace(val x: Dp, val y: Dp, val angle: Float)

private val FAN = listOf(
    FanPlace(x = 14.dp, y = 14.dp, angle = 16f),
    FanPlace(x = (-14).dp, y = 10.dp, angle = 2f),
    FanPlace(x = (-40).dp, y = 16.dp, angle = -12f),
)

private val PictureSide = 56.dp
private val PictureShape = RoundedCornerShape(6.dp)
private val TileShape = RoundedCornerShape(16.dp)

/** This colour moved [amount] of the way towards [other], for the ends of a tile's gradient. */
private fun Color.mix(other: Color, amount: Float) = Color(
    red = red + (other.red - red) * amount,
    green = green + (other.green - green) * amount,
    blue = blue + (other.blue - blue) * amount,
    alpha = alpha,
)

private const val SUGGEST_DELAY_MS = 150L


/** The way into the music hub: a warm card with what is inside it. */
@Composable
private fun MusicDoor(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = Blazix.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(BlazixShapes.card)
            .background(Brush.linearGradient(listOf(colors.accent, colors.accent.copy(alpha = 0.55f))))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Blazify's mark: the music side comes from the same maker's music app.
        Box(Modifier.size(52.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
            Image(painterResource(Res.drawable.blazify_logo), "Blazify", Modifier.size(44.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Music", style = Blazix.type.heading.copy(color = colors.onAccent))
            Text("Songs, albums, artists, charts, moods and the words to songs", style = Blazix.type.caption.copy(color = colors.onAccent.copy(alpha = 0.85f)))
        }
        Icon(BlazixIcons.Forward, null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
    }
}
