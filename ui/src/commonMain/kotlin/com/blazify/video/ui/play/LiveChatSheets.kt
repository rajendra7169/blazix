package com.blazify.video.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.ChatKind
import com.blazify.video.core.browse.ChatLog
import com.blazify.video.core.browse.ChatMessage
import com.blazify.video.core.browse.ChatMode
import com.blazify.video.core.browse.LiveChat
import com.blazify.video.core.browse.ReplayNeed
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * A broadcast's chat as it comes in, from its first key on the video's page. Live, it asks for more
 * as often as the service says to; replayed, it follows the video, so each message shows at the
 * moment it was written and a jump in the video starts the replay again from there. It asks only
 * while [run] runs, which the chat's sheet does while it is open and the app is on screen.
 */
@Stable
class ChatFeed(private val chat: LiveChat, private val firstKey: String, val replay: Boolean) {
    private var log = ChatLog()
    private var key = firstKey
    private val began = TimeSource.Monotonic.markNow()

    var messages: List<ChatMessage> by mutableStateOf(emptyList())
        private set
    var modes: List<ChatMode> by mutableStateOf(emptyList())
        private set

    /** The way the chat is read, by its title, once the person picked one. */
    var mode: String? by mutableStateOf(null)
        private set

    /** True until the first answer has come. */
    var loading by mutableStateOf(true)
        private set

    /** True after the service didn't answer twice in a row; it keeps trying. */
    var failing by mutableStateOf(false)
        private set

    /** True once a live chat has ended. */
    var ended by mutableStateOf(false)
        private set

    /** Whether the list stays at the newest message; false while the person reads further up. */
    var following by mutableStateOf(true)

    /** Messages that came in while the person read further up. */
    var unseen by mutableIntStateOf(0)

    /** Reads the chat another way, such as Live chat in place of Top chat. */
    fun choose(choice: ChatMode) {
        mode = choice.title
        key = choice.key
        log = ChatLog()
        messages = emptyList()
        loading = true
        ended = false
        unseen = 0
    }

    /** Asks and shows until cancelled; [positionMs] is where the video is, for a replay. */
    suspend fun run(positionMs: () -> Long) {
        var askAt = 0L
        var failures = 0
        while (true) {
            val now = began.elapsedNow().inWholeMilliseconds
            val current = log
            var came = 0
            if (replay) {
                val at = positionMs()
                val need = current.replayNeed(at, now)
                val asking = when (need) {
                    ReplayNeed.Again -> current.seekKey ?: key
                    ReplayNeed.More -> current.next
                    ReplayNeed.Enough -> null
                }
                if (asking != null && now >= askAt) {
                    val page = ask { chat.replay(asking, at) }
                    if (current !== log) continue
                    if (page == null) {
                        failures++
                        askAt = now + retryAfter(failures)
                    } else {
                        failures = 0
                        current.takeReplay(page, now)
                    }
                }
                came = current.showUpTo(positionMs())
            } else if (now >= askAt && !ended) {
                val page = ask { chat.page(current.next ?: key) }
                if (current !== log) continue
                if (page == null) {
                    failures++
                    askAt = now + retryAfter(failures)
                } else {
                    failures = 0
                    came = current.take(page, now)
                    askAt = now + current.waitMs
                    ended = current.next == null
                }
            } else {
                came = current.release(now)
            }
            failing = failures >= 2
            if (current.started) loading = false
            if (came > 0 || messages.size != current.messages.size) {
                messages = current.messages
                if (!following) unseen += came
            }
            if (modes.isEmpty() && current.modes.isNotEmpty()) modes = current.modes
            delay(TICK_MS)
        }
    }

    private suspend fun <T> ask(work: suspend () -> T?): T? = try {
        offScreen { work() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun retryAfter(failures: Int): Long = (failures * RETRY_STEP_MS).coerceAtMost(RETRY_MOST_MS)

    private companion object {
        const val TICK_MS = 400L
        const val RETRY_STEP_MS = 3_000L
        const val RETRY_MOST_MS = 30_000L
    }
}

/**
 * Where the comments would be on a live video's page: the live chat, with a red dot while live,
 * or its chat replay for a past broadcast, opening the chat on a tap.
 */
@Composable
fun ChatTeaser(replay: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).clickable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!replay) Box(Modifier.size(8.dp).clip(CircleShape).background(LIVE_RED))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (replay) "Chat replay" else "Live chat", style = Blazix.type.title)
            Text(if (replay) "What people said, in step with the video" else "What people are saying right now", style = Blazix.type.caption)
        }
        androidx.compose.material3.Icon(BlazixIcons.Comment, null, tint = Blazix.colors.muted, modifier = Modifier.size(20.dp))
    }
}

/** The chat in the page under the video, as the comments open there: the video goes on above it, and a cross or Back puts it away. */
@Composable
fun LiveChatPanel(feed: ChatFeed, onClose: () -> Unit, modifier: Modifier = Modifier) {
    ChatBody(feed, modifier.fillMaxSize().background(Blazix.colors.ground).padding(top = 8.dp), onClose)
}

/** The chat over a full-screen video, in a sheet from the bottom, as the comments open there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveChatSheet(feed: ChatFeed, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(), containerColor = Blazix.colors.surface) {
        ChatBody(feed, Modifier.fillMaxWidth().fillMaxHeight(0.9f), onClose = null)
    }
}

/**
 * The chat itself: its name, the ways it can be read, and the messages, the newest at the foot. The
 * list stays at the newest unless the person scrolls up to read, when a pill counts what came in
 * since and brings them back down. It is only read here: nothing is sent.
 */
@Composable
private fun ChatBody(feed: ChatFeed, modifier: Modifier, onClose: (() -> Unit)?) {
    val services = services
    val playback = services.playback
    val showing by services.showing.collectAsState()
    // It asks only while the sheet is open and the app is on screen.
    if (showing) {
        LaunchedEffect(feed) { feed.run { playback.state.value.positionMs } }
    }
    val blocked = rememberPreferences().blockedWords
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val shown = feed.messages.filterNot { message -> blocked.any { it.isNotBlank() && message.text.contains(it, ignoreCase = true) } }
    // The person scrolling up stops the list following; back at the foot, it follows again.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> feed.following = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> if (!listState.canScrollForward) feed.following = true
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.filter { !it }.collect {
            feed.following = true
            feed.unseen = 0
        }
    }
    LaunchedEffect(shown.size, shown.lastOrNull()?.id, feed.following) {
        if (feed.following && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!feed.replay) Box(Modifier.size(8.dp).clip(CircleShape).background(LIVE_RED))
            Text(if (feed.replay) "Chat replay" else "Live chat", style = Blazix.type.heading, modifier = Modifier.weight(1f))
            onClose?.let { IconButton(BlazixIcons.Close, "Close the chat", it) }
        }
        if (feed.modes.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(feed.modes) { each ->
                    val picked = feed.mode ?: feed.modes.firstOrNull { it.selected }?.title ?: feed.modes.first().title
                    Chip(each.title, each.title == picked, { if (each.title != picked) feed.choose(each) })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (feed.loading) {
                    item("loading") { ChatSkeleton() }
                } else if (shown.isEmpty()) {
                    item("empty") {
                        Text(
                            if (feed.replay) "Messages show here as the video reaches them." else "No messages yet.",
                            style = Blazix.type.caption,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { message -> ChatRow(message) }
                if (feed.failing) {
                    item("failing") { Text("Can't reach the chat. Trying again…", style = Blazix.type.caption, modifier = Modifier.padding(vertical = 6.dp)) }
                }
                if (feed.ended && !feed.replay) {
                    item("ended") { Text("The chat has ended.", style = Blazix.type.caption, modifier = Modifier.padding(vertical = 6.dp)) }
                }
            }
            NewMessagesPill(feed.unseen, visible = !feed.following && feed.unseen > 0, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp)) {
                feed.following = true
                feed.unseen = 0
                scope.launch { if (shown.isNotEmpty()) listState.animateScrollToItem(shown.lastIndex) }
            }
        }
    }
}

/** How many messages came in while the person read further up; a tap takes them back down to the newest. */
@Composable
private fun NewMessagesPill(count: Int, visible: Boolean, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }, modifier = modifier) {
        Text(
            if (count == 1) "1 new message" else "$count new messages",
            style = Blazix.type.label.copy(color = Blazix.colors.onAccent),
            modifier = Modifier.clip(BlazixShapes.pill).background(Blazix.colors.accent).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** One message of the chat, drawn as its kind is: words, a Super Chat's coloured card, a sticker, or a member's small card. */
@Composable
private fun ChatRow(message: ChatMessage) {
    when (message.kind) {
        ChatKind.Text -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(message, 24)
            ChatWords(message, withName = true, ink = Blazix.colors.text, modifier = Modifier.weight(1f))
        }
        ChatKind.SuperChat, ChatKind.Sticker -> PaidCard(message)
        ChatKind.Membership, ChatKind.Gift -> MemberCard(message)
        ChatKind.Notice -> Text(
            message.text,
            style = Blazix.type.caption,
            modifier = Modifier.fillMaxWidth().clip(BlazixShapes.small).background(Blazix.colors.raised).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Avatar(message: ChatMessage, size: Int) {
    Box(Modifier.size(size.dp)) {
        Initial(message.author.removePrefix("@"), Modifier.size(size.dp))
        AsyncImage(message.authorPicture, null, Modifier.size(size.dp).clip(CircleShape))
    }
}

/**
 * The author's name, tinted for the channel's owner, its moderators and members, with a member's
 * badge beside it, then the words, with the channel's own emoji drawn in place of their shortcuts.
 */
@Composable
private fun ChatWords(message: ChatMessage, withName: Boolean, ink: Color, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    val emoji = message.pieces.mapNotNull { it.emoji }.distinct()
    val badge = message.memberBadge.takeIf { withName }
    val text: AnnotatedString = buildAnnotatedString {
        if (withName) {
            val tint = when {
                message.isOwner -> colors.accent
                message.isModerator -> MODERATOR_BLUE
                message.isMember -> MEMBER_GREEN
                else -> colors.muted
            }
            withStyle(SpanStyle(color = tint, fontWeight = if (message.isOwner || message.isModerator) FontWeight.SemiBold else null)) {
                append(message.author)
            }
            if (message.isModerator) withStyle(SpanStyle(color = MODERATOR_BLUE)) { append(" ⚒") }
            if (message.isVerified) withStyle(SpanStyle(color = colors.muted)) { append(" ✓") }
            if (badge != null) {
                append(" ")
                appendInlineContent(BADGE, "[member]")
            }
            append("  ")
        }
        withStyle(SpanStyle(color = ink)) {
            message.pieces.forEach { piece ->
                val picture = piece.emoji
                if (picture != null) appendInlineContent("emoji:${emoji.indexOf(picture)}", piece.text) else append(piece.text)
            }
        }
    }
    val inline = buildMap {
        emoji.forEachIndexed { i, url ->
            put("emoji:$i", InlineTextContent(Placeholder(1.4.em, 1.4.em, PlaceholderVerticalAlign.TextCenter)) {
                AsyncImage(url, null, Modifier.fillMaxSize())
            })
        }
        if (badge != null) {
            put(BADGE, InlineTextContent(Placeholder(1.1.em, 1.1.em, PlaceholderVerticalAlign.TextCenter)) {
                AsyncImage(badge, "Member", Modifier.fillMaxSize())
            })
        }
    }
    Text(text, style = Blazix.type.body, inlineContent = inline, modifier = modifier)
}

/** A Super Chat or a paid sticker: a card in the colour the service gives it, the amount at the top. */
@Composable
private fun PaidCard(message: ChatMessage) {
    val body = message.colour?.let { Color(it.toInt()) } ?: Blazix.colors.accent
    val head = message.headerColour?.let { Color(it.toInt()) } ?: body
    val ink = message.textColour?.let { Color(it.toInt()) } ?: Color.Black
    Column(Modifier.fillMaxWidth().clip(BlazixShapes.small).background(body)) {
        Row(
            Modifier.fillMaxWidth().background(head).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(message, 28)
            Column(Modifier.weight(1f)) {
                Text(message.author, style = Blazix.type.caption.copy(color = ink.copy(alpha = 0.75f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                message.amount?.let { Text(it, style = Blazix.type.title.copy(color = ink)) }
            }
            message.sticker?.let { AsyncImage(it, "Sticker", Modifier.size(56.dp)) }
        }
        if (message.pieces.isNotEmpty()) {
            ChatWords(message, withName = false, ink = ink, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/** A new member, a member's milestone, or gifted memberships: a small card in the members' green. */
@Composable
private fun MemberCard(message: ChatMessage) {
    Column(Modifier.fillMaxWidth().clip(BlazixShapes.small).background(MEMBER_GREEN.copy(alpha = 0.16f))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(message, 24)
            Column(Modifier.weight(1f)) {
                Text(message.author, style = Blazix.type.caption.copy(color = MEMBER_GREEN), maxLines = 1, overflow = TextOverflow.Ellipsis)
                message.header?.let { Text(it, style = Blazix.type.label) }
            }
        }
        if (message.pieces.isNotEmpty()) {
            ChatWords(message, withName = false, ink = Blazix.colors.text, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
        }
    }
}

@Composable
private fun ChatSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Shimmer(Modifier.size(24.dp).clip(CircleShape))
                Shimmer(Modifier.fillMaxWidth(if (it % 2 == 0) 0.7f else 0.5f).padding(vertical = 7.dp).clip(BlazixShapes.pill))
            }
        }
    }
}

private const val BADGE = "badge"

/** The tints the service gives moderators' and members' names. */
private val MODERATOR_BLUE = Color(0xFF5E84F1)
private val MEMBER_GREEN = Color(0xFF2BA640)
