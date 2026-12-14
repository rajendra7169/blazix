package com.blazify.video.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.blazify.video.core.account.NotificationPage
import com.blazify.video.core.account.ServiceNotification
import com.blazify.video.core.library.InboxAlert
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.ui.blocks.EmptyState
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.PlaceRow
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.RowsSkeleton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.Segments
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.blocks.combinedClickable
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberBellCount
import com.blazify.video.ui.frame.rememberInboxAlerts
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.rememberReminders
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * The bell on Home's top bar, left of the account: it opens Notifications, and carries how many are new, the
 * alerts not yet read and the account's notifications that came since they were last looked at.
 */
@Composable
fun BellButton(onClick: () -> Unit) {
    val count = rememberBellCount()
    Box(Modifier.size(44.dp)) {
        IconButton(BlazixIcons.Bell, if (count > 0) "Notifications, $count new" else "Notifications", onClick)
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 4.dp)
                    .sizeIn(minWidth = 18.dp, minHeight = 18.dp)
                    .clip(BlazixShapes.pill)
                    .background(Blazix.colors.accent)
                    .border(2.dp, Blazix.colors.ground, BlazixShapes.pill)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > MOST_COUNTED) "$MOST_COUNTED+" else "$count",
                    style = Blazix.type.caption.copy(color = Blazix.colors.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The two lists of Notifications. */
private enum class BellList(val title: String) { Alerts("Your alerts"), Service("YouTube") }

/**
 * Notifications, from the bell on Home: the new video alerts this device posted, kept to read again, and, signed in,
 * the account's own notifications on the service, which are fetched only when that list is opened.
 */
@Composable
fun NotificationsScreen(navigator: Navigator) {
    val inbox = services.inbox
    val alerts = rememberInboxAlerts()
    val signedIn = rememberAccount() != null
    var chosen by rememberKept("bell-list") { mutableStateOf(BellList.Alerts) }
    val list = if (signedIn) chosen else BellList.Alerts
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Notifications", { navigator.back() }) {
            if (list == BellList.Alerts && alerts.any { !it.read }) {
                Text(
                    "Mark all read",
                    style = Blazix.type.label.copy(color = Blazix.colors.accent),
                    modifier = Modifier.clip(BlazixShapes.pill).clickable { inbox?.markAllRead() }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        if (signedIn) {
            Segments(BellList.entries, list, { it.title }, { chosen = it }, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp))
        }
        when (list) {
            BellList.Alerts -> AlertList(alerts, navigator)
            BellList.Service -> ServiceList(navigator)
        }
    }
}

/** The new video alerts, newest first: a tap opens the video, a swipe to the left takes it away, a hold offers both. */
@Composable
private fun AlertList(alerts: List<InboxAlert>, navigator: Navigator) {
    val services = services
    val inbox = services.inbox
    val reminders = rememberReminders()
    val now = remember(alerts) { Clock.System.now().toEpochMilliseconds() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = footRoom())) {
        // The premieres and lives asked about are told of here too, so the bell leads to them.
        // Those started over an hour ago are gone from the reminders' own list, so they don't bring the row either.
        val shownReminders = reminders.filter { it.startsAtSeconds * 1000 >= now - REMINDER_SHOWN_MS }
        if (services.reminders != null && shownReminders.isNotEmpty()) {
            item("reminders") {
                val coming = shownReminders.count { it.startsAtSeconds * 1000 > now }
                PlaceRow(
                    BlazixIcons.Calendar,
                    "Reminders",
                    if (coming == 0) "Premieres and lives you asked to be told about" else if (coming == 1) "1 coming up" else "$coming coming up",
                    { navigator.open(Screen.Reminders) },
                    Modifier.padding(horizontal = 6.dp),
                )
            }
        }
        if (alerts.isEmpty()) {
            item("empty") { NoAlerts(navigator) }
        } else {
            items(alerts, key = { it.videoId }) { alert ->
                AlertRow(
                    alert,
                    now,
                    onOpen = {
                        inbox?.markRead(alert.videoId)
                        alert.toItem()?.let(navigator::open)
                    },
                    onToggleRead = { if (alert.read) inbox?.markUnread(alert.videoId) else inbox?.markRead(alert.videoId) },
                    onRemove = { inbox?.remove(alert.videoId) },
                )
            }
        }
    }
}

/** No alerts yet: what they are, and, with them off, the way to turn them on. */
@Composable
private fun NoAlerts(navigator: Navigator) {
    val prefs = rememberPreferences()
    val possible = services.uploadAlerts != null
    when {
        !possible -> EmptyState(
            BlazixIcons.Bell,
            "No alerts here",
            "New video alerts can't be shown on this device.",
        )
        !prefs.uploadAlerts -> EmptyState(
            BlazixIcons.Bell,
            "No alerts yet",
            "Turn on new video alerts to be told when a channel you follow puts out a video. Each alert is kept here too.",
        ) {
            PrimaryButton("Turn on in Settings", { navigator.open(Screen.SettingsPage("feeds")) })
        }
        else -> EmptyState(
            BlazixIcons.Bell,
            "No alerts yet",
            "When a channel you follow puts out a video, its alert is kept here too. New videos are looked for about every hour.",
        )
    }
}

@Composable
private fun AlertRow(alert: InboxAlert, now: Long, onOpen: () -> Unit, onToggleRead: () -> Unit, onRemove: () -> Unit) {
    val colors = Blazix.colors
    var menu by remember { mutableStateOf(false) }
    SwipeAway(onRemove) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.ground)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(alert.picture ?: "https://i.ytimg.com/vi/${alert.videoId}/hqdefault.jpg", Modifier.width(112.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    alert.title,
                    style = Blazix.type.label.copy(color = if (alert.read) colors.muted else colors.text, fontWeight = if (alert.read) FontWeight.Normal else FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(alert.channelName, alert.agoText(now)).joinToString(" · "),
                    style = Blazix.type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            UnreadDot(!alert.read)
            Box {
                DropdownMenu(menu, onDismissRequest = { menu = false }, modifier = Modifier.background(colors.raised)) {
                    DropdownMenuItem(
                        text = { Text(if (alert.read) "Mark as unread" else "Mark as read", style = Blazix.type.body) },
                        onClick = {
                            menu = false
                            onToggleRead()
                        },
                        leadingIcon = { Icon(BlazixIcons.Check, null, tint = colors.text, modifier = Modifier.size(20.dp)) },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove", style = Blazix.type.body) },
                        onClick = {
                            menu = false
                            onRemove()
                        },
                        leadingIcon = { Icon(BlazixIcons.Trash, null, tint = colors.text, modifier = Modifier.size(20.dp)) },
                    )
                }
            }
        }
    }
}

/** The accent dot of something not yet read, or the room it takes, so the rows line up. */
@Composable
private fun UnreadDot(unread: Boolean) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(if (unread) Blazix.colors.accent else Blazix.colors.ground))
}

/** A row that a swipe to the left takes away, showing Remove under it as it moves. */
@Composable
private fun SwipeAway(onRemove: () -> Unit, content: @Composable () -> Unit) {
    val colors = Blazix.colors
    val scope = rememberCoroutineScope()
    val remove by rememberUpdatedState(onRemove)
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        if (offset.value != 0f) {
            Row(
                Modifier.matchParentSize().background(colors.raised).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Icon(BlazixIcons.Trash, null, tint = colors.text, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Remove", style = Blazix.type.label)
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset.value }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offset.value < -width * SWIPE_SHARE) {
                                    offset.animateTo(-width.toFloat(), tween(160))
                                    remove()
                                    offset.snapTo(0f)
                                } else {
                                    offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                        onHorizontalDrag = { change, amount ->
                            val target = (offset.value + amount).coerceIn(-width.toFloat(), 0f)
                            if (target != offset.value) {
                                change.consume()
                                scope.launch { offset.snapTo(target) }
                            }
                        },
                    )
                },
        ) { content() }
    }
}

/** The account's notifications, fetched page by page as the list is scrolled, kept with the screen. */
@Stable
private class ServicePages {
    var items: List<ServiceNotification> by mutableStateOf(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var started = false
        private set
    private var next: String? = null

    val hasMore: Boolean get() = next != null

    suspend fun start(first: suspend () -> NotificationPage?) {
        if (started) return
        started = true
        load(first)
    }

    suspend fun more(fetch: suspend (String) -> NotificationPage?) {
        val key = next ?: return
        if (loading || failed) return
        load { fetch(key) }
    }

    suspend fun retry(first: suspend () -> NotificationPage?, fetch: suspend (String) -> NotificationPage?) {
        failed = false
        if (items.isEmpty()) load(first) else more(fetch)
    }

    private suspend fun load(fetch: suspend () -> NotificationPage?) {
        loading = true
        failed = false
        try {
            val page = fetch()
            if (page == null) {
                failed = true
            } else {
                val known = items.mapTo(HashSet()) { it.id }
                items = items + page.items.filter { it.id !in known }
                next = page.next
            }
        } finally {
            loading = false
        }
    }
}

/** The account's own notifications on the service, newest first; a tap opens the video, its comments, or the channel. */
@Composable
private fun ServiceList(navigator: Navigator) {
    val services = services
    val inbox = services.inbox
    val engine = services.engine
    val pages = rememberKept("bell-service") { ServicePages() }
    val scope = rememberCoroutineScope()
    // Those opened from here while the list shows, so they show as read at once.
    var openedHere by remember { mutableStateOf(emptySet<String>()) }
    // Opening the list is looking at them: the bell stops counting what the service had counted so far.
    LaunchedEffect(pages) {
        inbox?.sawService()
        pages.start { engine.notifications.first() }
        if (pages.failed) Diagnostics.info("screen", "the account's notifications didn't load")
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = footRoom())) {
        items(pages.items, key = { it.id }) { notification ->
            val read = notification.read || notification.id in openedHere || inbox?.openedOnService(notification.id) == true
            ServiceRow(notification, read) {
                openedHere = openedHere + notification.id
                inbox?.markServiceOpened(notification.id)
                open(notification, navigator)
            }
        }
        item("footer") {
            LaunchedEffect(pages.items.size, pages.hasMore) {
                if (pages.hasMore) pages.more { engine.notifications.more(it) }
            }
            when {
                pages.failed -> ProblemState(
                    onRetry = { scope.launch { pages.retry({ engine.notifications.first() }, { engine.notifications.more(it) }) } },
                    message = "Your notifications didn't load. Check the connection and try again.",
                )
                pages.items.isEmpty() && (pages.loading || !pages.started) -> RowsSkeleton(6, Modifier.padding(horizontal = 20.dp))
                pages.loading || pages.hasMore -> Shimmer(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().height(6.dp).clip(BlazixShapes.pill))
                pages.items.isEmpty() -> EmptyState(BlazixIcons.Bell, "No notifications", "Your account's notifications show here, such as new videos and replies to your comments.")
            }
        }
    }
}

@Composable
private fun ServiceRow(notification: ServiceNotification, read: Boolean, onOpen: () -> Unit) {
    val colors = Blazix.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(colors.raised)) {
            AsyncImage(notification.channelPicture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                notification.text,
                style = Blazix.type.label.copy(color = if (read) colors.muted else colors.text, fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            notification.sentText?.let { Text(it, style = Blazix.type.caption, maxLines = 1) }
        }
        notification.videoPicture?.let { picture ->
            Thumbnail(picture, Modifier.width(96.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small)
        }
        Box(Modifier.padding(top = 16.dp)) { UnreadDot(!read) }
    }
}

/** Opens where a notification leads: its video, with the comments open for a reply; or else its channel. */
private fun open(notification: ServiceNotification, navigator: Navigator) {
    val video = notification.toVideo()
    when {
        video != null -> {
            navigator.open(video)
            if (notification.commentId != null && !video.isShort) navigator.player.commentsOpen = true
        }
        notification.channelId != null -> navigator.open(Screen.Channel(notification.channelId!!, null))
    }
}

/** The most the bell's count says before it shows a plus. */
private const val MOST_COUNTED = 99

/** Reminders stay in their list for an hour after their start. */
private const val REMINDER_SHOWN_MS = 60 * 60_000L

/** How far across a swipe goes, as a share of the row, before it takes the alert away. */
private const val SWIPE_SHARE = 0.4f
