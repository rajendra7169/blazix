package com.blazify.video.ui.play

import com.blazify.video.ui.blocks.LogoLoader
import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.foundation.shape.RoundedCornerShape
import com.blazify.video.ui.frame.LocalWide
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.positionInParent
import com.blazify.video.ui.blocks.shownTitle

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.CaptionLine
import com.blazify.video.core.browse.Comment
import com.blazify.video.core.browse.CommentOrder
import com.blazify.video.core.browse.Comments
import com.blazify.video.core.browse.VideoPage
import com.blazify.video.core.browse.Votes
import com.blazify.video.core.browse.compactCount
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.RowsSkeleton
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.linkedText
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.LocalSignIn
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/** Comments loaded page by page, from a first key. Used for a video's comments and for one comment's replies. */
@Stable
class CommentList(private val comments: Comments, private var first: String) {
    var items: List<Comment> by mutableStateOf(emptyList())
        private set
    var countText: String? by mutableStateOf(null)
        private set
    var orders: List<CommentOrder> by mutableStateOf(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    /** The key to write a comment here, when the person is signed in. */
    var writeKey: String? by mutableStateOf(null)
        private set

    /** Shows what the person just wrote at the top, as the service's app does. */
    fun addMine(comment: Comment) {
        items = listOf(comment) + items
    }
    private var next: String? = null
    private var started = false

    val hasMore: Boolean get() = next != null

    suspend fun start() {
        if (started) return
        started = true
        load(first)
    }

    suspend fun more() {
        val key = next ?: return
        if (!loading) load(key)
    }

    /** Starts again in another order, such as Newest. */
    suspend fun reorder(order: CommentOrder) {
        items = emptyList()
        next = null
        first = order.key
        load(order.key)
    }

    suspend fun retry() = load(next ?: first)

    private suspend fun load(key: String) {
        loading = true
        failed = false
        try {
            val page = offScreen { comments.page(key) }
            if (page == null) {
                failed = true
            } else {
                page.countText?.let { countText = it }
                page.writeKey?.let { writeKey = it }
                if (page.orders.isNotEmpty()) orders = page.orders
                items = items + page.comments.filter { new -> items.none { it.id == new.id } }
                next = page.next
            }
        } finally {
            loading = false
        }
    }
}

/** Comments over the short video, in a sheet from the bottom, as the service's app shows them for short videos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(list: CommentList, onClose: () -> Unit, onTime: (Long) -> Unit = {}, onLink: (String) -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(), containerColor = Blazix.colors.surface) {
        CommentsBody(list, Modifier.fillMaxWidth().fillMaxHeight(0.9f), onClose = null, onTime = onTime, onLink = onLink)
    }
}

/**
 * A short's comments, as the service's app shows them: a panel over the lower two thirds with nothing
 * dimmed behind it, so the short goes on playing, shrunk into the room above. [onTop] hears where the
 * panel's top edge is on the screen as it opens, is dragged and closes, and null once it has gone.
 * [onTapAbove] hears a tap in the room above the panel, where on the screen it was, so a tap on the
 * shrunk short still plays or pauses it; a drag there moves nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortCommentsSheet(list: CommentList, onClose: () -> Unit, onTop: (Float?) -> Unit, onTapAbove: (Offset) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val tapAbove by rememberUpdatedState(onTapAbove)
    DisposableEffect(Unit) { onDispose { onTop(null) } }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = state,
        // The sheet reaches the top of the screen, clear above the panel, so the room over the panel is its own
        // and a tap there reaches the short rather than closing the comments.
        shape = RectangleShape,
        containerColor = Color.Transparent,
        scrimColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(Modifier.fillMaxSize()) {
            var origin by remember { mutableStateOf(Offset.Zero) }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onGloballyPositioned { origin = it.positionOnScreen() }
                    .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }
                    .pointerInput(Unit) { detectTapGestures { at -> tapAbove(origin + at) } },
            )
            // Its own handle, so the content's top is the panel's top, which the short shrinks to meet.
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(SHORT_COMMENTS_HEIGHT)
                    .onGloballyPositioned { onTop(it.positionOnScreen().y) }
                    .clip(BottomSheetDefaults.ExpandedShape)
                    .background(Blazix.colors.surface)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Blazix.colors.muted.copy(alpha = 0.5f)))
                }
                CommentsBody(list, Modifier.fillMaxWidth().weight(1f), onClose = { scope.launch { state.hide() }.invokeOnCompletion { onClose() } }, onTime = {}, onLink = {})
            }
        }
    }
}

/** A short's comments on a computer, as the service's site has them: a panel as tall as the short, beside it. */
@Composable
fun ShortCommentsPanel(list: CommentList, onClose: () -> Unit, modifier: Modifier = Modifier, onTime: (Long) -> Unit = {}, onLink: (String) -> Unit = {}) {
    CommentsBody(list, modifier.clip(RoundedCornerShape(12.dp)).background(Blazix.colors.surface).padding(top = 12.dp), onClose = onClose, onTime = onTime, onLink = onLink)
}

/** How much room the comments take beside the picture in full screen on a computer, at most, and around them. */
internal val FULL_COMMENTS_WIDTH = 484.dp
internal val FULL_COMMENTS_MARGIN = 20.dp

/** How much of the screen a short's comments take, as in the service's app. */
private const val SHORT_COMMENTS_HEIGHT = 0.66f

/**
 * Comments in the page under the video, as the service's own app shows them: the video goes on
 * playing above, the comments fill the page, and a cross or Back puts them away.
 */
@Composable
fun CommentsPanel(list: CommentList, onClose: () -> Unit, modifier: Modifier = Modifier, onTime: (Long) -> Unit = {}, onLink: (String) -> Unit = {}) {
    CommentsBody(list, modifier.fillMaxSize().background(Blazix.colors.ground).padding(top = 8.dp), onClose = onClose, onTime = onTime, onLink = onLink)
}

/**
 * The comments themselves: their count, the orders the service offers (Top and Newest), a field
 * to find comments by their words, and the list, read page after page as it scrolls.
 */
@Composable
private fun CommentsBody(list: CommentList, modifier: Modifier, onClose: (() -> Unit)?, onTime: (Long) -> Unit, onLink: (String) -> Unit) {
    val blocked = rememberPreferences().blockedWords
    val scope = rememberCoroutineScope()
    var order by remember { mutableStateOf<String?>(null) }
    var finding by remember { mutableStateOf("") }
    LaunchedEffect(list) { list.start() }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Comments", style = Blazix.type.heading)
            list.countText?.let { Text(it.substringBefore(' '), style = Blazix.type.caption, modifier = Modifier.weight(1f)) } ?: Box(Modifier.weight(1f))
            onClose?.let { IconButton(BlazixIcons.Close, "Close the comments", it) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(list.orders) { each ->
                Chip(each.title, (order ?: list.orders.first().title) == each.title, {
                    order = each.title
                    scope.launch { list.reorder(each) }
                })
            }
        }
        // Finding comments by their words, among those read so far.
        BasicTextField(
            value = finding,
            onValueChange = { finding = it },
            singleLine = true,
            textStyle = Blazix.type.body,
            cursorBrush = SolidColor(Blazix.colors.accent),
            modifier = Modifier.keepsTypedKeys().fillMaxWidth().padding(horizontal = 20.dp),
            decorationBox = { field ->
                Row(
                    Modifier.fillMaxWidth().height(40.dp).clip(BlazixShapes.pill).background(Blazix.colors.raised).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(BlazixIcons.Search, null, tint = Blazix.colors.muted, modifier = Modifier.size(16.dp))
                    Box(Modifier.weight(1f)) {
                        if (finding.isEmpty()) Text("Find in comments", style = Blazix.type.body.copy(color = Blazix.colors.faint))
                        field()
                    }
                }
            },
        )
        WriteBox(list, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp))
        // The first comments come in above the loading row, which the list would keep in place, opening
        // part way down; once they are in, and on a new order, it starts from the very top.
        val listState = rememberLazyListState()
        LaunchedEffect(list, order) {
            snapshotFlow { list.items.isNotEmpty() }.first { it }
            listState.scrollToItem(0)
        }
        LazyColumn(
            Modifier.weight(1f).navigationBarsPadding(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Comments with a blocked word are left out, as videos with one are from feeds.
            val shown = list.items.filterNot { it.hasBlockedWord(blocked) }
                .filter { finding.isBlank() || it.text.contains(finding.trim(), ignoreCase = true) || it.author.contains(finding.trim(), ignoreCase = true) }
            items(shown, key = { it.id }) { comment -> CommentRow(comment, onTime = onTime, onLink = onLink) }
            item("footer") {
                LaunchedEffect(list.items.size, list.hasMore) { if (list.hasMore && !list.failed) list.more() }
                when {
                    list.failed -> ProblemState(onRetry = { scope.launch { list.retry() } })
                    list.loading || list.hasMore -> CommentSkeleton()
                    list.items.isEmpty() -> Text("No comments yet.", style = Blazix.type.caption)
                    shown.isEmpty() -> Text("No comment read so far has those words.", style = Blazix.type.caption)
                }
            }
        }
    }
}

/**
 * On a computer, the comments on the page itself, under the description, as the service's site has them: how many,
 * the orders it offers, where to write one, then the comments, read page after page as the page scrolls to them.
 */
internal fun LazyListScope.commentsOnPage(list: CommentList, blocked: List<String>, onTime: (Long) -> Unit, onLink: (String) -> Unit) {
    item("comments-head") {
        val scope = rememberCoroutineScope()
        var order by remember(list) { mutableStateOf<String?>(null) }
        LaunchedEffect(list) { list.start() }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(list.countText?.let { count -> "${count.substringBefore(' ')} Comments" } ?: "Comments", style = Blazix.type.heading.copy(fontSize = 20.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.orders.forEach { each ->
                        Chip(each.title, (order ?: list.orders.first().title) == each.title, {
                            order = each.title
                            scope.launch { list.reorder(each) }
                        })
                    }
                }
            }
            WriteBox(list)
        }
    }
    val shown = list.items.filterNot { it.hasBlockedWord(blocked) }
    items(shown, key = { "comment:" + it.id }) { comment -> CommentRow(comment, onTime = onTime, onLink = onLink) }
    item("comments-foot") {
        val scope = rememberCoroutineScope()
        LaunchedEffect(list.items.size, list.hasMore) { if (list.hasMore && !list.failed) list.more() }
        when {
            list.failed -> ProblemState(onRetry = { scope.launch { list.retry() } })
            list.loading || list.hasMore -> Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { repeat(3) { CommentSkeleton() } }
            list.items.isEmpty() -> Text("No comments yet.", style = Blazix.type.caption)
        }
    }
}

/**
 * One comment: who wrote it and when, the words, its likes, and its replies, which
 * open in place. Times in the words jump the video there and links open.
 */
@Composable
fun CommentRow(comment: Comment, modifier: Modifier = Modifier, onTime: (Long) -> Unit = {}, onLink: (String) -> Unit = {}, reply: Boolean = false) {
    val services = services
    var open by remember { mutableStateOf(false) }
    var replies by remember { mutableStateOf<CommentList?>(null) }
    var replying by remember { mutableStateOf(false) }
    var sentReplies by remember { mutableStateOf(emptyList<Comment>()) }
    var whole by remember { mutableStateOf(false) }
    var askingSignIn by remember { mutableStateOf(false) }
    var likeProblem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(likeProblem) {
        if (likeProblem != null) {
            delay(LIKE_PROBLEM_MS)
            likeProblem = null
        }
    }
    // As the service's site has it: a larger picture, the handle in bold with the time beside it, and, where
    // there are replies, a line from under the picture curving into the way to open them.
    val wide = LocalWide.current
    val picture = if (reply) 24.dp else if (wide) 40.dp else 32.dp
    val gap = if (wide) 16.dp else 12.dp
    var toggleY by remember { mutableFloatStateOf(-1f) }
    val thread = Blazix.colors.muted.copy(alpha = 0.35f)
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                if (toggleY < 0f || comment.replies == null) return@drawBehind
                val x = picture.toPx() / 2
                val bend = 12.dp.toPx()
                val path = Path().apply {
                    moveTo(x, picture.toPx() + 6.dp.toPx())
                    lineTo(x, toggleY - bend)
                    quadraticTo(x, toggleY, x + bend, toggleY)
                    lineTo(picture.toPx() + gap.toPx() - 4.dp.toPx(), toggleY)
                }
                drawPath(path, thread, style = Stroke(width = 1.5.dp.toPx()))
            },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        Box(Modifier.size(picture)) {
            Initial(comment.author.removePrefix("@"), Modifier.size(picture))
            AsyncImage(comment.authorPicture, null, Modifier.size(picture).clip(CircleShape))
        }
        Column(Modifier.weight(1f).padding(bottom = if (reply) 0.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            comment.pinned?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(BlazixIcons.Pin, null, tint = Blazix.colors.muted, modifier = Modifier.size(14.dp))
                    Text(it, style = Blazix.type.caption)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // The handle gives way to the rest, and the menu stays at the row's end however long it is.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // The channel's own comments wear their handle on a grey pill, ticked when the channel is.
                    Row(
                        Modifier.weight(1f, fill = false)
                            .then(if (comment.byCreator) Modifier.clip(BlazixShapes.pill).background(Blazix.colors.raised).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            comment.author,
                            style = Blazix.type.label.copy(fontSize = 13.sp, color = Blazix.colors.text, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (comment.byCreator && comment.verified) Icon(BlazixIcons.Check, "Verified", tint = Blazix.colors.text, modifier = Modifier.size(12.dp))
                    }
                    comment.published?.let { Text(it, style = Blazix.type.caption.copy(fontSize = 12.sp), maxLines = 1) }
                }
                CommentMenu(comment)
            }
            val accent = Blazix.colors.accent
            @Suppress("DEPRECATION")
            val clipboard = LocalClipboardManager.current
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) {
                if (copied) {
                    delay(1500)
                    copied = false
                }
            }
            // A tap shows all of it; a long press copies it.
            Text(
                remember(comment.text, accent) { linkedText(comment.text, accent, onTime, onLink) },
                style = Blazix.type.body,
                maxLines = if (whole) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.animateContentSize().combinedClickable(
                    onClick = { whole = !whole },
                    onLongClick = {
                        clipboard.setText(AnnotatedString(comment.text))
                        copied = true
                    },
                ),
            )
            if (copied) Text("Copied", style = Blazix.type.caption.copy(color = accent))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LikeButton(comment, onSignInAsked = { askingSignIn = !askingSignIn }, onFailed = { likeProblem = it })
                DislikeButton(comment, onSignInAsked = { askingSignIn = !askingSignIn }, onFailed = { likeProblem = it })
                // The channel's own heart.
                if (comment.hearted) Icon(BlazixIcons.HeartFilled, "Hearted by the channel", tint = Blazix.colors.accent, modifier = Modifier.size(15.dp))
                if (comment.replyKey != null) {
                    Text(
                        "Reply",
                        style = Blazix.type.label.copy(fontSize = 12.sp, color = Blazix.colors.text, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.clip(BlazixShapes.pill).clickable { replying = !replying }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            likeProblem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
            if (askingSignIn) SignInToLike()
            val replyKey = comment.replyKey
            if (replying && replyKey != null) {
                val account = rememberAccount()
                val scope = rememberCoroutineScope()
                val services = services
                Box(Modifier.padding(top = 8.dp)) {
                    WriteField("Add a reply…", account?.picture) { text, done ->
                        scope.launch {
                            val posted = offScreen { services.engine.comments.reply(replyKey, text) }
                            if (!posted) Diagnostics.warn("comments", "a reply couldn't be posted")
                            if (posted) {
                                replying = false
                                sentReplies = sentReplies + mine(account?.name, account?.picture, account?.handle, text)
                            }
                            done(posted)
                        }
                    }
                }
            }
            sentReplies.forEach { mine -> Box(Modifier.padding(top = 8.dp)) { CommentRow(mine, onTime = onTime, onLink = onLink, reply = true) } }
            // The way to the replies, in the accent, where the line from the picture ends.
            if (comment.replies != null && comment.repliesKey != null) {
                Row(
                    Modifier
                        .onGloballyPositioned { toggleY = it.positionInParent().y + it.size.height / 2f }
                        .clip(BlazixShapes.pill)
                        .clickable {
                            open = !open
                            if (replies == null) replies = CommentList(services.engine.comments, comment.repliesKey!!)
                        }
                        .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (open) BlazixIcons.Up else BlazixIcons.Down, null, tint = Blazix.colors.accent, modifier = Modifier.size(18.dp))
                    Text(if (open) "Hide replies" else if (comment.replies == "1") "1 reply" else "${comment.replies} replies", style = Blazix.type.label.copy(color = Blazix.colors.accent, fontWeight = FontWeight.SemiBold))
                }
            }
            val thread = replies
            if (open && thread != null) {
                LaunchedEffect(thread) { thread.start() }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    thread.items.filterNot { it.hasBlockedWord(rememberPreferences().blockedWords) }.forEach { answer -> CommentRow(answer, onTime = onTime, onLink = onLink, reply = true) }
                    if (thread.loading) CommentSkeleton()
                    if (thread.hasMore && !thread.loading) {
                        val scope = rememberCoroutineScope()
                        Text("More replies", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clickable { scope.launch { thread.more() } })
                    }
                }
            }
        }
    }
}

/**
 * What the person liked and unliked on comments while the app is open, by comment, over what the page
 * said when it was read: a row scrolled away and back, or the comments opened again, keeps the like.
 */
private val likedHere = mutableStateMapOf<String, Boolean>()

/** The same for dislikes; liking a comment takes a dislike back, and the other way about, as on the service. */
private val dislikedHere = mutableStateMapOf<String, Boolean>()

/** How long a like that didn't go through is said under its comment. */
private const val LIKE_PROBLEM_MS = 3000L

/**
 * A comment's thumb and its likes. Signed in, a tap likes it at once, the thumb filling and the count
 * going up by one, and tells the account; a second tap takes the like back. Should the service not take
 * it, the like goes back to how it was and [onFailed] hears why. Not signed in, a tap asks to sign in.
 */
@Composable
private fun LikeButton(comment: Comment, onSignInAsked: () -> Unit, onFailed: (String) -> Unit) {
    val services = services
    val account = rememberAccount()
    val scope = rememberCoroutineScope()
    val liked = likedHere[comment.id] ?: comment.liked
    var sending by remember { mutableStateOf(false) }
    // Signed in, only a comment the service gave the keys for can be liked, which a comment just posted can't yet.
    val canTap = account == null || (if (liked) comment.unlikeKey else comment.likeKey) != null
    val tint = if (liked) Blazix.colors.accent else Blazix.colors.muted
    Row(
        Modifier.clip(BlazixShapes.pill)
            .clickable(enabled = canTap && !sending) {
                if (account == null) return@clickable onSignInAsked()
                val now = !liked
                likedHere[comment.id] = now
                if (now) dislikedHere[comment.id] = false
                sending = true
                scope.launch {
                    val done = offScreen { services.engine.comments.like(comment, now) }
                    sending = false
                    if (!done) {
                        likedHere[comment.id] = !now
                        onFailed(if (now) "Your like couldn't be sent. Try again." else "Your like couldn't be taken back. Try again.")
                    }
                }
            }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (liked) "Unlike" else "Like", tint = tint, modifier = Modifier.size(15.dp))
        comment.likesShown(liked)?.let { Text(it, style = Blazix.type.caption.copy(color = tint)) }
    }
}

/** A comment's thumb down: the same as its thumb up, with no count, as the service shows none. */
@Composable
private fun DislikeButton(comment: Comment, onSignInAsked: () -> Unit, onFailed: (String) -> Unit) {
    val services = services
    val account = rememberAccount()
    val scope = rememberCoroutineScope()
    val disliked = dislikedHere[comment.id] ?: comment.disliked
    var sending by remember { mutableStateOf(false) }
    val canTap = account == null || (if (disliked) comment.undislikeKey else comment.dislikeKey) != null
    Box(
        Modifier.clip(BlazixShapes.pill)
            .clickable(enabled = canTap && !sending) {
                if (account == null) return@clickable onSignInAsked()
                val now = !disliked
                dislikedHere[comment.id] = now
                if (now) likedHere[comment.id] = false
                sending = true
                scope.launch {
                    val done = offScreen { services.engine.comments.dislike(comment, now) }
                    sending = false
                    if (!done) {
                        dislikedHere[comment.id] = !now
                        onFailed(if (now) "Your dislike couldn't be sent. Try again." else "Your dislike couldn't be taken back. Try again.")
                    }
                }
            }
            .padding(vertical = 4.dp, horizontal = 2.dp),
    ) {
        Icon(if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (disliked) "Take back your dislike" else "Dislike", tint = if (disliked) Blazix.colors.accent else Blazix.colors.muted, modifier = Modifier.size(15.dp))
    }
}

/** The dots at a comment's top corner, and what they offer. */
@Composable
private fun CommentMenu(comment: Comment) {
    var open by remember { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    Box {
        IconButton(BlazixIcons.DotsUpright, "More for this comment", { open = true }, Modifier.size(28.dp), tint = Blazix.colors.muted)
        androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.background(Blazix.colors.surface)) {
            Text(
                "Copy comment",
                style = Blazix.type.body,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(comment.text))
                    open = false
                }.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** Said under a comment when someone not signed in tapped its thumb, with the way to sign in. */
@Composable
private fun SignInToLike() {
    val signIn = LocalSignIn.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (signIn != null) "Sign in to like comments" else "Sign in under Library, Account, to like comments.", style = Blazix.type.caption)
        if (signIn != null) {
            Text("Sign in", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = signIn).padding(vertical = 4.dp))
        }
    }
}

@Composable
private fun CommentSkeleton() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Shimmer(Modifier.size(32.dp).clip(CircleShape))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Shimmer(Modifier.fillMaxWidth(0.4f).padding(vertical = 5.dp).clip(BlazixShapes.pill))
            Shimmer(Modifier.fillMaxWidth(0.9f).padding(vertical = 6.dp).clip(BlazixShapes.pill))
        }
    }
}

/**
 * The whole description, with the video's numbers above it. The words can be
 * selected and copied; times in them jump the video there and links open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DescriptionSheet(page: VideoPage, likes: String?, dislikes: String? = null, onClose: () -> Unit, onTime: (Long) -> Unit = {}, onLink: (String) -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.9f).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(shownTitle(page.id.value, page.title), style = Blazix.type.heading)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(likes ?: "–", "Likes")
                dislikes?.let { Stat(it, "Dislikes") }
                Stat(page.viewsText?.substringBefore(' ') ?: "–", "Views")
                Stat(page.dateText?.removePrefix("Premiered ")?.removePrefix("Streamed live on ") ?: page.relativeDateText ?: "–", "Published")
            }
            SelectionContainer {
                val accent = Blazix.colors.accent
                Text(
                    remember(page.description, accent) { linkedText(page.description, accent, onTime, onLink) },
                    style = Blazix.type.body,
                    modifier = Modifier.clip(BlazixShapes.card).background(Blazix.colors.raised).padding(14.dp),
                )
            }
        }
    }
}

/**
 * How many liked a video: the service's own count when it gives one, and the open project's estimate only when it
 * gives none, as that estimate lags behind and showed a fresh video with 0 likes. With neither, nothing: the
 * service's text then is only the button's name, "Like", which read "Like likes" beside the views.
 */
fun shownLikes(likesText: String?, votes: Votes?): String? =
    likesText?.takeIf { text -> text.any(Char::isDigit) } ?: votes?.let { compactCount(it.likes) }

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = Blazix.type.title, maxLines = 1)
        Text(label, style = Blazix.type.caption)
    }
}

/**
 * Everything said in the video, line by line with its time, from its captions in
 * the language chosen for them: searchable, and a tap on a line plays from there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptSheet(id: String, onClose: () -> Unit, onTime: (Long) -> Unit) {
    val services = services
    val prefs = rememberPreferences()
    val language = prefs.captionLanguage ?: androidx.compose.ui.text.intl.Locale.current.language
    val lines by produceState<List<CaptionLine>?>(null, id, language) {
        value = offScreen { services.downloads?.keptLinesFor(id, language) ?: services.engine.captions.linesFor(id, language) }.orEmpty()
    }
    var typed by remember { mutableStateOf("") }
    val colors = Blazix.colors
    ModalBottomSheet(onDismissRequest = onClose, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).navigationBarsPadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Transcript", style = Blazix.type.heading)
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(BlazixShapes.pill).background(colors.raised).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(BlazixIcons.Search, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (typed.isEmpty()) Text("Find words in the video", style = Blazix.type.body.copy(color = colors.faint))
                    BasicTextField(typed, { typed = it }, singleLine = true, textStyle = Blazix.type.body, cursorBrush = SolidColor(colors.accent), modifier = Modifier.keepsTypedKeys().fillMaxWidth())
                }
            }
            val all = lines
            when {
                all == null -> RowsSkeleton(6)
                all.isEmpty() -> EmptyState(BlazixIcons.Lyrics, "No transcript", "This video has no captions to read from.")
                else -> {
                    val shown = if (typed.isBlank()) all else all.filter { it.text.contains(typed.trim(), ignoreCase = true) }
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(shown) { line ->
                            Row(
                                Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { onTime(line.startMs) }.padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(durationText(line.startMs / 1000), style = Blazix.type.label.copy(color = colors.accent), modifier = Modifier.width(56.dp))
                                Text(line.text, style = Blazix.type.body, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** True when the comment's words or its author's name hold one of [words], as blocked words in Settings. */
internal fun Comment.hasBlockedWord(words: List<String>): Boolean =
    words.any { word -> word.isNotBlank() && (text.contains(word, ignoreCase = true) || author.contains(word, ignoreCase = true)) }

/**
 * Where the signed-in person writes a comment, with the picture of their account, as the service's
 * app has it over the comments; for someone not signed in, the way to sign in.
 */
@Composable
private fun WriteBox(list: CommentList, modifier: Modifier = Modifier) {
    val account = rememberAccount()
    val key = list.writeKey
    if (account == null) {
        Text("Sign in under Library, Account, to write comments.", style = Blazix.type.caption, modifier = modifier)
        return
    }
    if (key == null) return
    val services = services
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WriteField("Add a comment…", account.picture) { text, done ->
            scope.launch {
                val posted = offScreen { services.engine.comments.write(key, text) }
                if (posted) list.addMine(mine(account.name, account.picture, account.handle, text))
                problem = if (posted) null else "Your comment couldn't be posted. Try again."
                if (!posted) Diagnostics.warn("comments", "a comment couldn't be posted")
                done(posted)
            }
        }
        problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent)) }
    }
}

/** A comment the person just posted, shown before the service lists it. */
private fun mine(name: String?, picture: String?, handle: String?, text: String) = Comment(
    id = "mine-${text.hashCode()}-${kotlin.random.Random.nextInt()}",
    author = handle ?: name ?: "You",
    authorPicture = picture,
    authorChannelId = null,
    text = text,
    published = "Just now",
    likes = null,
    replies = null,
    repliesKey = null,
    byCreator = false,
    verified = false,
)

/** One line to write in, with the person's picture and a send button that shows while there are words. */
@Composable
private fun WriteField(hint: String, picture: String?, onSend: (String, (Boolean) -> Unit) -> Unit) {
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        com.blazify.video.ui.blocks.Initial("You", Modifier.size(30.dp), picture = picture)
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = Blazix.type.body,
            cursorBrush = SolidColor(Blazix.colors.accent),
            maxLines = 5,
            modifier = Modifier.keepsTypedKeys().weight(1f),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().clip(BlazixShapes.small).background(Blazix.colors.raised).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (text.isEmpty()) Text(hint, style = Blazix.type.body.copy(color = Blazix.colors.faint))
                    field()
                }
            },
        )
        if (text.isNotBlank()) {
            if (sending) {
                LogoLoader(size = 20.dp)
            } else {
                IconButton(BlazixIcons.Forward, "Post", {
                    sending = true
                    onSend(text.trim()) { posted ->
                        sending = false
                        if (posted) text = ""
                    }
                }, tint = Blazix.colors.accent)
            }
        }
    }
}
