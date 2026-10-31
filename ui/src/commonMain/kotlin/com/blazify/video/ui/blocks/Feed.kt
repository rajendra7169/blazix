package com.blazify.video.ui.blocks

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import com.blazify.video.ui.frame.YOUTUBE_ICON
import com.blazify.video.ui.frame.chosenAppIcon
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.icon_glyph
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.blazify.video.ui.resources.yt_logo_dark
import com.blazify.video.ui.resources.yt_logo_light
import org.jetbrains.compose.resources.imageResource
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.look.CardLayout
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * One row of a feed, grouped the way the chosen layout draws it: one item
 * across the width, two videos side by side in the grid, or a strip of short
 * videos. Every list of items in the app is cut into these rows, so a layout
 * choice changes every list at once.
 */
sealed interface FeedRow {
    val key: String

    data class One(val item: Item) : FeedRow {
        override val key get() = item.key
    }

    /** Videos and lists side by side in the grid, as many as it has [columns], the last row filled out with room. */
    data class Tiles(val items: List<Item>, val columns: Int) : FeedRow {
        override val key get() = "tiles:" + items.first().key
    }

    /** Short videos side by side: a strip to swipe through, or, with [grid], two to a row, three rows deep. */
    data class Shorts(val videos: List<Item.Video>, val grid: Boolean = false) : FeedRow {
        override val key get() = "shorts:" + videos.first().key
    }
}

/**
 * How many columns the Grid layout has, as chosen in Look & feel: two unless the person picked
 * more. Kept here, outside any screen, as feeds are built outside composition.
 */
val gridColumns = androidx.compose.runtime.mutableStateOf(DEFAULT_COLUMNS)

/** The grid's columns when the person leaves it to the app. */
const val DEFAULT_COLUMNS = 2

/**
 * [items] as rows for [layout]. Short videos next to each other share one strip. In the grid, playlists and mixes
 * take a tile as videos do, and a shelf, a channel or anything else that takes a whole row waits for the row it
 * came in to fill, as the service's site places its shelves only between full rows, so no row is left half empty.
 */
fun feedRows(items: List<Item>, layout: CardLayout, columns: Int = gridColumns.value, oneLineOfShorts: Boolean = false): List<FeedRow> {
    val across = columns.coerceAtLeast(1)
    val rows = mutableListOf<FeedRow>()
    val grid = mutableListOf<Item>()
    val shorts = mutableListOf<Item.Video>()
    val waiting = mutableListOf<FeedRow>()

    fun place(row: FeedRow) {
        if (grid.isEmpty()) rows += row else waiting += row
    }

    fun endShorts() {
        // Shelves of short videos take turns between a grid, as in the service's own app, and a strip,
        // chosen by the first video so a shelf keeps its look while the feed scrolls.
        if (shorts.isNotEmpty()) place(FeedRow.Shorts(shorts.toList(), grid = !oneLineOfShorts && shorts.size >= GRID_SHORTS_MIN && shorts.first().id.value.hashCode() % 2 == 0))
        shorts.clear()
    }

    fun tile(item: Item) {
        endShorts()
        grid += item
        if (grid.size < across) return
        rows += FeedRow.Tiles(grid.toList(), across)
        grid.clear()
        rows += waiting
        waiting.clear()
    }

    items.forEach { item ->
        when {
            item is Item.Video && item.isShort -> shorts += item
            layout == CardLayout.Grid && (item is Item.Video || item is Item.Playlist) -> tile(item)
            else -> {
                endShorts()
                place(FeedRow.One(item))
            }
        }
    }
    endShorts()
    if (grid.isNotEmpty()) rows += FeedRow.Tiles(grid.toList(), across)
    rows += waiting
    return rows
}

/** One feed row, drawn for the chosen layout. */
@Composable
fun FeedRowView(row: FeedRow, onOpen: (Item) -> Unit, modifier: Modifier = Modifier, layout: CardLayout = Blazix.appearance.cards) {
    when (row) {
        is FeedRow.One -> when (val item = row.item) {
            is Item.Video ->
                if (layout == CardLayout.Large) {
                    // The bleed comes first, so the rise-in layer outside it is as wide as the screen.
                    VideoCard(item, { onOpen(item) }, Modifier.bleed(Gutter).then(modifier), edgeToEdge = true)
                } else {
                    VideoRow(item, { onOpen(item) }, modifier)
                }
            is Item.Channel -> ChannelRow(item, { onOpen(item) }, modifier)
            // A playlist or mix stands out as its own card in the large layout, as in the service's app.
            is Item.Playlist ->
                if (layout == CardLayout.Large) PlaylistCard(item, { onOpen(item) }, modifier) else PlaylistRow(item, { onOpen(item) }, modifier)
        }
        is FeedRow.Tiles -> Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (LocalWide.current) 16.dp else if (row.columns > 2) 8.dp else 12.dp)) {
            row.items.forEach { item ->
                when (item) {
                    is Item.Playlist -> PlaylistTile(item, { onOpen(item) }, Modifier.weight(1f))
                    is Item.Video -> VideoTile(item, { onOpen(item) }, Modifier.weight(1f))
                    else -> Box(Modifier.weight(1f))
                }
            }
            repeat(row.columns - row.items.size) { Box(Modifier.weight(1f)) }
        }
        is FeedRow.Shorts -> when {
            LocalWide.current -> WideShortsShelf(row.videos, onOpen, modifier, every = LocalEveryShort.current)
            row.grid -> ShortsGrid(row.videos, onOpen, modifier)
            else -> ShortsStrip(row.videos, onOpen, modifier)
        }
    }
}

/**
 * [items] as a lazy feed. [keyPrefix] keeps keys apart when one list shows the
 * same video in two places, such as two shelves on Home. Only the first rows
 * rise in, so scrolling back up doesn't replay the entrance. [withShorts] off
 * leaves short videos out, for people who keep them in the Shorts tab only.
 */
fun LazyListScope.feed(items: List<Item>, layout: CardLayout, onOpen: (Item) -> Unit, keyPrefix: String = "", withShorts: Boolean = true, oneLineOfShorts: Boolean = false) {
    // Reading the hidden lists here makes the feed redraw when something is hidden.
    val shown = (if (withShorts) items else items.withoutShorts()).filterNot(::isHidden)
    itemsIndexed(feedRows(shown, layout, oneLineOfShorts = oneLineOfShorts), key = { _, row -> keyPrefix + row.key }) { index, row ->
        // The layout asked for here, which a list such as Offline can set apart from the app's own.
        FeedRowView(row, onOpen, if (index < RISING_ROWS) Modifier.riseIn(index) else Modifier, layout)
    }
}

private const val RISING_ROWS = 6

/** The items that aren't short videos. */
fun List<Item>.withoutShorts(): List<Item> = filterNot { it is Item.Video && it.isShort }

/** A sideways strip of short videos. */
@Composable
fun ShortsStrip(videos: List<Item.Video>, onOpen: (Item) -> Unit, modifier: Modifier = Modifier) {
    // The strip scrolls from edge to edge, while its first tile keeps the page's margin.
    Column(Modifier.bleed(Gutter).then(modifier), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(BlazixIcons.Shorts, null, tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
            Text("Shorts", style = Blazix.type.title)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = Gutter)) {
            items(videos, key = { it.key }) { video -> ShortTile(video, { onOpen(video) }) }
        }
    }
}

/** Short videos two to a row, three rows deep, as the service's own app shows them among other videos. */
@Composable
fun ShortsGrid(videos: List<Item.Video>, onOpen: (Item) -> Unit, modifier: Modifier = Modifier, limit: Int = GRID_SHORTS) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(BlazixIcons.Shorts, null, tint = Blazix.colors.accent, modifier = Modifier.size(20.dp))
            Text("Shorts", style = Blazix.type.title)
        }
        videos.take(limit).chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { video -> ShortTile(video, { onOpen(video) }, Modifier.weight(1f), fill = true) }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Short videos on a computer, as the service's site shows them in its feeds: "Shorts" over one row of upright
 * cards, as many as the width holds, each with its title and views under it rather than over the picture. With
 * [every], all of them, row after row, for a page that is a list of them rather than a glimpse, as Offline is.
 */
@Composable
fun WideShortsShelf(videos: List<Item.Video>, onOpen: (Item) -> Unit, modifier: Modifier = Modifier, least: Int = 3, every: Boolean = false) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(BlazixIcons.Shorts, null, tint = Blazix.colors.accent, modifier = Modifier.size(26.dp))
            Text("Shorts", style = Blazix.type.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Among a search's results, five to a row, as the service's site has them there.
            val amongResults = LocalRowPictureShare.current != null
            val count = if (amongResults) (maxWidth / WIDE_RESULT_SHORT_MIN).toInt().coerceIn(least, RESULT_SHORTS) else (maxWidth / WIDE_SHORT_MIN).toInt().coerceIn(least, 6)
            val menu = LocalItemMenu.current
            val rows = if (every) videos.chunked(count) else listOf(videos.take(count))
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { video ->
                            Column(
                                Modifier.weight(1f).then(if (menu != null) Modifier.rightClick { menu(video) } else Modifier).clickable { onOpen(video) },
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Among results a little lower than the video's own shape, as the service's site has them there.
                                Thumbnail(video.picture, Modifier.fillMaxWidth().aspectRatio(if (amongResults) 2f / 3f else 9f / 16f), shape = BlazixShapes.small)
                                Row {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(shownTitle(video.id.value, video.title), style = Blazix.type.title.copy(fontSize = 16.sp, lineHeight = 22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        video.viewsText?.let { Text(it, style = Blazix.type.caption.copy(fontSize = 14.sp), maxLines = 1) }
                                    }
                                    menu?.let { open -> IconButton(BlazixIcons.DotsUpright, "More for this short", { open(video) }, Modifier.size(32.dp), tint = Blazix.colors.text) }
                                }
                            }
                        }
                        repeat(count - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private val WIDE_SHORT_MIN = 300.dp
private val WIDE_RESULT_SHORT_MIN = 230.dp
private const val RESULT_SHORTS = 5

/** Whether a wide list of nothing but short videos shows them all, row after row, not one row of them. */
val LocalEveryShort = compositionLocalOf { false }

/** How many short videos a grid shows, and how many a shelf needs to be one. */
private const val GRID_SHORTS = 6
private const val GRID_SHORTS_MIN = 4

/** A short video standing upright, its title over the bottom of the picture; [fill] takes the width it is given. */
@Composable
fun ShortTile(video: Item.Video, onClick: () -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    val press = rememberPress()
    val menu = LocalItemMenu.current
    Thumbnail(
        video.picture,
        modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier.width(140.dp))
            .aspectRatio(9f / 16f)
            .pressScale(press, 0.96f)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClick = menu?.let { open -> { open(video) } }),
        shape = BlazixShapes.small,
    ) {
        // Its menu, as on every video, where a downloaded one is deleted.
        menu?.let { open ->
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(32.dp).clip(BlazixShapes.pill).clickable { open(video) }, contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Dots, "More for this video", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Blazix.colors.scrim)))
                .padding(10.dp, 28.dp, 10.dp, 10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    video.title,
                    style = Blazix.type.label.copy(color = Blazix.colors.onScrim),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                video.viewsText?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.onScrim.copy(alpha = 0.8f)), maxLines = 1) }
            }
        }
    }
}

/** A shelf's title, the reason it is there above it, and "See all" when there is more. */
@Composable
fun ShelfHeader(reason: String?, title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            reason?.let { Text(it.uppercase(), style = Blazix.type.caption.copy(color = Blazix.colors.accent), maxLines = 1) }
            Text(title, style = Blazix.type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        onSeeAll?.let {
            Text("See all", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = it).padding(8.dp, 4.dp))
        }
    }
}

/** The flame and play, then the name with its accent dot; with the YouTube icon chosen, the service's own logo and name. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    if (chosenAppIcon.value == YOUTUBE_ICON) {
        Image(
            imageResource(if (Blazix.colors.isDark) Res.drawable.yt_logo_dark else Res.drawable.yt_logo_light),
            contentDescription = "YouTube",
            modifier = modifier.height(22.dp).aspectRatio(YOUTUBE_LOGO_RATIO),
            filterQuality = FilterQuality.Medium,
        )
        return
    }
    val style = Blazix.type.display
    // Sized from the letters, so a bigger text size grows the flame too, and centred on their height.
    val density = LocalDensity.current
    val tall = with(density) { (style.fontSize * LOGO_TALL).toDp() }
    val below = with(density) { ((style.fontSize * (LOGO_TALL - LETTERS_TALL)).toPx() / 2).toInt() }
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Image(
            imageResource(Res.drawable.icon_glyph),
            contentDescription = null,
            // The picture's empty bands above and below the flame are cut away.
            contentScale = ContentScale.Crop,
            // A picture several times this size, shrunk smoothly rather than grainy and jagged.
            filterQuality = FilterQuality.Medium,
            modifier = Modifier.alignBy { it.measuredHeight - below }.padding(end = 6.dp).size(tall * LOGO_RATIO, tall),
        )
        Text("blazix", style = style, modifier = Modifier.alignByBaseline())
        Box(Modifier.padding(start = 2.dp, bottom = 9.dp).size(8.dp).clip(CircleShape).background(Blazix.colors.accent))
    }
}

/** How much wider than tall the service's logo with its name is. */
private const val YOUTUBE_LOGO_RATIO = 4.895f

/** How much wider than tall the flame is, how tall beside the name and how tall the name's letters, for each unit of its text size. */
private const val LOGO_RATIO = 1.367f
private const val LOGO_TALL = 1f
private const val LETTERS_TALL = 0.72f

/** The margin at each side of a page. */
val Gutter = 20.dp

/**
 * Lets something reach past the page's margin to the screen's edges, such as a
 * feed's pictures, while the page around it keeps its margin.
 */
fun Modifier.bleed(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val wider = constraints.copy(
        minWidth = (constraints.minWidth + extra).coerceAtLeast(0),
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
    )
    val placeable = measurable.measure(wider)
    layout((placeable.width - extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra / 2, 0) }
}

/** How many of a shelf's items to show on a feed before "See all", by layout. */
fun shelfPreviewSize(layout: CardLayout): Int = when (layout) {
    CardLayout.Large -> 2
    CardLayout.List -> 4
    // Two whole rows, so a grid of three or more columns never leaves one card alone on a row.
    CardLayout.Grid -> if (gridColumns.value > 2) gridColumns.value * 2 else 4
}
