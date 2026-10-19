package com.blazify.video.ui.screens

import androidx.compose.ui.layout.layout
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.Chip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.Chapter
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.Page
import com.blazify.video.core.browse.Votes
import com.blazify.video.core.browse.chaptersIn
import com.blazify.video.core.browse.compactCount
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.ChoiceCard
import com.blazify.video.ui.blocks.DownloadSheet
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Load
import com.blazify.video.ui.blocks.SaveSheet
import com.blazify.video.ui.blocks.Shimmer
import com.blazify.video.ui.blocks.Thumbnail
import com.blazify.video.ui.blocks.Toggle
import com.blazify.video.ui.blocks.VideoRow
import com.blazify.video.ui.blocks.downloadLabel
import com.blazify.video.ui.blocks.durationText
import com.blazify.video.ui.blocks.lookAhead
import com.blazify.video.ui.blocks.metaLine
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.blocks.pagedFeed
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberLoad
import com.blazify.video.ui.blocks.rememberPaged
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.CommentList
import com.blazify.video.ui.play.CommentRow
import com.blazify.video.ui.play.CommentsPanel
import com.blazify.video.ui.play.CommentsSheet
import com.blazify.video.ui.play.DescriptionSheet
import com.blazify.video.ui.play.PlayerSheet
import com.blazify.video.ui.play.TranscriptSheet
import com.blazify.video.ui.play.hasBlockedWord
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/**
 * The page under the player, laid out where people expect it: the title, the
 * channel with Subscribe, a row of actions, the comments, and then what to
 * watch next, which gets most of the room. Signed in, likes and subscriptions
 * also go to the person's account.
 */
@Composable
fun WatchPage(video: Item.Video, sheet: PlayerSheet, navigator: Navigator, modifier: Modifier = Modifier) {
    val services = services
    val id = video.id.value
    val library = rememberLibrary()
    val prefs = rememberPreferences()
    val layout = Blazix.appearance.cards
    val scope = rememberCoroutineScope()
    val page = rememberLoad("page", id) { services.engine.videoPage(id) }
    // Read through a derived value, so the page redraws when the video turns out to be live, not on every tick.
    val playing = services.playback.state.collectAsState()
    val liveNow by remember(id) { derivedStateOf { playing.value.id == id && playing.value.live } }
    val loaded = (page.state as? Load.Ready)?.value
    val votes by produceState<Votes?>(null, id, prefs.dislikes) { value = if (prefs.dislikes) offScreen { services.engine.community.votes(id) } else null }
    val related = rememberPaged(
        "related",
        loaded?.id,
        first = { loaded?.related ?: Page(emptyList(), null) },
        more = { services.engine.videos.moreRelated(it) },
    )
    LaunchedEffect(loaded) {
        // A video opened from a link starts with no title; its page says what it is, for the player and the library.
        loaded?.let { page ->
            if (video.title.isBlank()) {
                sheet.describe(page.title, page.channel?.name, page.channel?.id)
                services.library.describe(id, page.title, page.channel?.name, page.channel?.id)
            }
        }
        sheet.chapters = loaded?.chapters.orEmpty()
        sheet.replays = loaded?.replays.orEmpty()
        sheet.mostReplayedMs = loaded?.mostReplayedMs.orEmpty()
    }
    // Chips over Up next, as in the service's app: everything, the channel's own videos, related ones
    // from others, picks for the person, recent uploads, and the related ones already watched.
    var chip by remember(id) { mutableStateOf(NextChip.All) }
    val relatedVideos = related.items.filterIsInstance<Item.Video>().filter { it.id != video.id }
    val seenIds = library.history.mapTo(HashSet()) { it.id }
    val channelId = loaded?.channel?.id ?: video.channelId
    val chips = NextChip.entries.filter { each ->
        when (each) {
            NextChip.FromChannel -> channelId != null
            NextChip.Watched -> relatedVideos.any { it.id.value in seenIds }
            else -> true
        }
    }
    val chosen by produceState<List<Item>?>(null, chip, relatedVideos.size, channelId) {
        value = when (chip) {
            NextChip.All -> emptyList()
            NextChip.FromChannel -> channelId?.let { channel -> offScreen { services.engine.uploads(channel) }.filter { it.id != video.id } }.orEmpty()
            NextChip.Related -> relatedVideos.filter { it.channelId == null || it.channelId != channelId }
            NextChip.ForYou -> {
                val own = offScreen { runCatching { services.engine.home.recommended()?.items }.getOrNull() }.orEmpty()
                val picks = own.ifEmpty { offScreen { runCatching { services.engine.home.build(services.library.current).flatMap { it.items } }.getOrDefault(emptyList()) } }
                picks.filterIsInstance<Item.Video>().filter { it.id != video.id && it.id.value !in seenIds }.distinctBy { it.id }
            }
            NextChip.Recent -> relatedVideos.filter { it.publishedText?.let(::isRecent) == true }
            NextChip.Watched -> relatedVideos.filter { it.id.value in seenIds }
        }
    }
    LaunchedEffect(related.items) {
        // Videos not watched yet come first, so autoplay doesn't go round in circles.
        val seen = services.library.current.history.mapTo(HashSet()) { it.id }
        sheet.upNext = related.items.filterIsInstance<Item.Video>().filter { !it.isShort && it.id != video.id }.sortedBy { it.id.value in seen }
    }
    // What plays next is found while this one plays, so autoplay and Next start at once.
    LaunchedEffect(sheet.next?.id) { sheet.next?.let { lookAhead(services, it.id.value, fetchStart = true) } }
    val comments = remember(loaded?.commentsKey) { loaded?.commentsKey?.let { CommentList(services.engine.comments, it) } }
    LaunchedEffect(comments) { comments?.start() }
    // A video with no chapters of its own gets the ones people wrote out: in its description,
    // else in one of the top comments, as viewers often list the moments of long videos.
    var written by remember(id) { mutableStateOf<Pair<List<Chapter>, String>?>(null) }
    LaunchedEffect(loaded, comments?.items) {
        val page = loaded ?: return@LaunchedEffect
        if (page.chapters.isNotEmpty() || written != null) return@LaunchedEffect
        val lengthMs = (video.lengthSeconds ?: 0) * 1000
        val found = chaptersIn(page.description, lengthMs)?.let { it to "From the description" }
            ?: comments?.items?.take(WRITTEN_FROM_COMMENTS)?.firstNotNullOfOrNull { chaptersIn(it.text, lengthMs) }?.let { it to "From a viewer's comment" }
            ?: return@LaunchedEffect
        written = found
        sheet.chapters = found.first
    }
    // Signed in, the account's own like and subscription come with the page; the device's library follows them.
    LaunchedEffect(loaded) {
        val owner = loaded?.channel ?: return@LaunchedEffect
        if (services.engine.signedIn && loaded.subscribed && !services.library.current.isSubscribed(owner.id)) {
            services.library.toggleSubscription(SavedChannel.from(owner))
        }
        if (services.engine.signedIn && loaded.likeStatus == "LIKE" && !services.library.current.isLiked(id)) {
            services.library.toggleLike(SavedVideo.from(video))
        }
    }
    var disliked by rememberKept("disliked") { mutableStateOf(false) }
    LaunchedEffect(loaded?.likeStatus) { if (loaded?.likeStatus == "DISLIKE") disliked = true }
    var describing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var sharingFrom by remember { mutableStateOf<Long?>(null) }
    var downloading by remember { mutableStateOf(false) }
    val saved = SavedVideo.from(video)
    val list = rememberKept("list") { LazyListState() }
    val liked = library.isLiked(id)

    fun like() {
        val now = !liked
        if (liked != now) services.library.toggleLike(saved)
        if (now) disliked = false
        if (services.engine.signedIn) scope.launch { if (now) services.engine.actions.like(id) else services.engine.actions.unrate(id) }
    }

    fun dislike() {
        disliked = !disliked
        if (disliked && liked) services.library.toggleLike(saved)
        if (services.engine.signedIn) scope.launch { if (disliked) services.engine.actions.dislike(id) else services.engine.actions.unrate(id) }
    }

    val uriHandler = LocalUriHandler.current
    // The comments open over the page, under the video, which goes on playing above them.
    val commentsShown = sheet.commentsOpen && comments != null
    Box(modifier) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = PAGE_MARGIN, top = 12.dp, end = PAGE_MARGIN, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("title") {
            Column(Modifier.clip(BlazixShapes.small).clickable(enabled = loaded != null) { describing = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(loaded?.title ?: video.title, style = Blazix.type.title.copy(fontSize = Blazix.type.heading.fontSize * 0.9f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = loaded?.let { listOfNotNull(it.viewsText, it.relativeDateText).joinToString(" · ") } ?: video.metaLine(withChannel = false)
                Text(
                    buildAnnotatedString {
                        append(meta)
                        withStyle(SpanStyle(color = Blazix.colors.text)) { append("  …more") }
                    },
                    style = Blazix.type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item("channel") {
            val owner = loaded?.channel
            if (owner == null) {
                Shimmer(Modifier.fillMaxWidth().height(44.dp).clip(BlazixShapes.small))
            } else {
                val followed = library.isSubscribed(owner.id)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.weight(1f).clip(BlazixShapes.pill).clickable { navigator.open(Screen.Channel(owner.id, owner.name)); sheet.minimize() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(38.dp)) {
                            Initial(owner.name, Modifier.size(38.dp))
                            AsyncImage(owner.thumbnails.firstOrNull()?.url, null, Modifier.size(38.dp).clip(CircleShape))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(owner.name, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            owner.subscribersText?.let { Text(it, style = Blazix.type.caption, maxLines = 1) }
                        }
                    }
                    SubscribeButton(followed) {
                        services.library.toggleSubscription(SavedChannel.from(owner))
                        if (services.engine.signedIn) {
                            scope.launch { if (followed) services.engine.actions.unsubscribe(owner.id) else services.engine.actions.subscribe(owner.id) }
                        }
                    }
                }
            }
        }
        item("actions") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    RatingPill(
                        liked = liked,
                        disliked = disliked,
                        likes = votes?.let { compactCount(it.likes) } ?: loaded?.likesText,
                        dislikes = votes?.let { compactCount(it.dislikes) },
                        onLike = ::like,
                        onDislike = ::dislike,
                    )
                }
                item {
                    ActionPill(BlazixIcons.Share, "Share", {
                        // Partway in, the person can share the moment they are at, as the link's start.
                        val now = services.playback.state.value.takeIf { it.id == id && !it.live }?.positionMs ?: 0
                        if (now >= SHARE_FROM_MS) sharingFrom = now / 1000 else services.share("https://youtu.be/$id")
                    })
                }
                // A broadcast that is live now can only be watched, not kept.
                if (services.downloads != null && !video.isLive && !liveNow) {
                    item {
                        val (label, lit) = downloadLabel(id)
                        ActionPill(BlazixIcons.Offline, label, { downloading = true }, on = lit)
                    }
                }
                item {
                    val kept = library.isInWatchLater(id) || library.myPlaylists.any { it.has(id) }
                    ActionPill(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Saved" else "Save", { saving = true }, on = kept)
                }
                if (!video.isLive && !liveNow) {
                    item { ActionPill(BlazixIcons.Lyrics, "Transcript", { reading = true }) }
                }
            }
        }
        (loaded?.chapters?.takeIf { it.isNotEmpty() }?.let { it to null } ?: written)?.let { (chapters, from) ->
            item("chapters") { ChaptersRow(chapters, from) { services.playback.seekTo(it.startMs) } }
        }
        if (comments != null) {
            item("comments") {
                CommentsTeaser(comments) { sheet.commentsOpen = true }
            }
        }
        if (sheet.queue.isNotEmpty()) {
            // The queue folds away, saying what plays next, and opens with a tap to rearrange it.
            item("queue-title") {
                Row(
                    Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { sheet.queueOpen = !sheet.queueOpen }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Your queue", style = Blazix.type.heading)
                        if (!sheet.queueOpen) Text("Next: ${sheet.queue.first().title}", style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${sheet.queue.size}", style = Blazix.type.label.copy(color = Blazix.colors.muted))
                    Icon(
                        BlazixIcons.Down,
                        if (sheet.queueOpen) "Fold the queue" else "Open the queue",
                        tint = Blazix.colors.muted,
                        modifier = Modifier.size(22.dp).rotate(if (sheet.queueOpen) 180f else 0f),
                    )
                }
            }
            if (sheet.queueOpen) sheet.queue.forEachIndexed { index, queued ->
                item("queue:" + queued.id.value) {
                    Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                        VideoRow(queued, { sheet.playFromQueue(queued.id.value) }, Modifier.weight(1f))
                        Column {
                            if (index > 0) IconButton(BlazixIcons.Down, "Earlier", { sheet.moveInQueue(index, up = true) }, Modifier.rotate(180f), tint = Blazix.colors.muted)
                            if (index < sheet.queue.lastIndex) IconButton(BlazixIcons.Down, "Later", { sheet.moveInQueue(index, up = false) }, tint = Blazix.colors.muted)
                        }
                        IconButton(BlazixIcons.Close, "Take out of the queue", { sheet.removeFromQueue(queued.id.value) }, tint = Blazix.colors.muted)
                    }
                }
            }
        }
        item("next") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", style = Blazix.type.heading, modifier = Modifier.weight(1f))
                Text("Autoplay", style = Blazix.type.caption, modifier = Modifier.padding(end = 8.dp))
                Box(Modifier.clip(BlazixShapes.pill).clickable { services.preferences.update { it.copy(autoplay = !it.autoplay) } }) {
                    Toggle(prefs.autoplay)
                }
            }
        }
        // The chips stay under the video as the list scrolls, as in the service's app, across the page's whole width.
        stickyHeader("next-chips") {
            LazyRow(
                Modifier
                    .layout { measurable, constraints ->
                        val margin = PAGE_MARGIN.roundToPx()
                        val wide = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + margin * 2, maxWidth = constraints.maxWidth + margin * 2))
                        layout(constraints.maxWidth, wide.height) { wide.place(-margin, 0) }
                    }
                    .background(Blazix.colors.ground)
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = PAGE_MARGIN),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(chips, key = { it.name }) { each ->
                    Chip(each.label(loaded?.channel?.name), each == chip, { chip = each })
                }
            }
        }
        if (chip == NextChip.All) {
            pagedFeed(related, layout, navigator::open, keyPrefix = "related:", withShorts = prefs.shortsInFeeds)
        } else {
            val shown = chosen
            when {
                shown == null -> item("chip-loading") { Text("Finding videos…", style = Blazix.type.caption) }
                shown.isEmpty() -> item("chip-empty") { Text("Nothing here for this video.", style = Blazix.type.caption) }
                else -> feed(shown, layout, navigator::open, keyPrefix = "chip-${chip.name}:", withShorts = prefs.shortsInFeeds)
            }
        }
    }
    if (commentsShown) {
        CommentsPanel(comments!!, onClose = { sheet.commentsOpen = false }, onTime = { ms -> services.playback.seekTo(ms) }, onLink = { link ->
            if (!navigator.openLink(link)) runCatching { uriHandler.openUri(link) }
        })
    }
    }

    if (saving) SaveSheet(saved, onDismiss = { saving = false })
    sharingFrom?.let { seconds ->
        ShareSheet(
            seconds,
            onShare = { fromNow ->
                services.share(if (fromNow) "https://youtu.be/$id?t=$seconds" else "https://youtu.be/$id")
                sharingFrom = null
            },
            onClose = { sharingFrom = null },
        )
    }
    if (downloading) DownloadSheet(video, onClose = { downloading = false })
    // A time tapped in the words jumps the video there, with the sheet put away so it shows;
    // a link to the service's own pages opens here, any other in the browser.
    val uris = LocalUriHandler.current
    val jumpTo: (Long) -> Unit = { ms ->
        describing = false
        services.playback.seekTo(ms)
    }
    val follow: (String) -> Unit = { link -> if (!navigator.openLink(link)) runCatching { uris.openUri(link) } }

    if (reading) {
        TranscriptSheet(id, onClose = { reading = false }, onTime = { ms ->
            reading = false
            services.playback.seekTo(ms)
        })
    }
    if (describing && loaded != null) {
        DescriptionSheet(loaded, votes?.let { compactCount(it.likes) }, onClose = { describing = false }, onTime = jumpTo, onLink = follow)
    }
}

/** Like and dislike in one pill, split by a thin line, the way people know it. */
@Composable
private fun RatingPill(liked: Boolean, disliked: Boolean, likes: String?, dislikes: String?, onLike: () -> Unit, onDislike: () -> Unit) {
    val colors = Blazix.colors
    Row(Modifier.height(40.dp).clip(BlazixShapes.pill).background(colors.surface), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clickable(onClick = onLike).padding(start = 14.dp, end = 12.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (liked) "Liked" else "Like", tint = if (liked) colors.accent else colors.text, modifier = Modifier.size(18.dp))
            Text(likes ?: "Like", style = Blazix.type.label.copy(color = if (liked) colors.accent else colors.text))
        }
        Box(Modifier.width(1.dp).height(22.dp).background(colors.line))
        Row(
            Modifier.clickable(onClick = onDislike).padding(start = 12.dp, end = 14.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (disliked) "Disliked" else "Dislike", tint = if (disliked) colors.accent else colors.text, modifier = Modifier.size(18.dp))
            dislikes?.let { Text(it, style = Blazix.type.label.copy(color = if (disliked) colors.accent else colors.text)) }
        }
    }
}

/** Subscribe as a filled pill, Subscribed as a quiet one. */
@Composable
private fun SubscribeButton(followed: Boolean, onClick: () -> Unit) {
    val colors = Blazix.colors
    val press = rememberPress()
    Box(
        Modifier
            .height(36.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(if (followed) colors.surface else colors.text)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (followed) "Subscribed" else "Subscribe", style = Blazix.type.label.copy(color = if (followed) colors.text else colors.ground))
    }
}

/** The comments, folded: how many, and the first one, opening the whole list on a tap. */
@Composable
private fun CommentsTeaser(list: CommentList, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).clickable(onClick = onOpen).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Comments", style = Blazix.type.title)
            list.countText?.let { Text(it.substringBefore(' '), style = Blazix.type.caption) }
        }
        list.items.firstOrNull { !it.hasBlockedWord(rememberPreferences().blockedWords) }?.let { first ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp)) {
                    Initial(first.author.removePrefix("@"), Modifier.size(24.dp))
                    AsyncImage(first.authorPicture, null, Modifier.size(24.dp).clip(CircleShape))
                }
                Text(first.text, style = Blazix.type.caption.copy(color = Blazix.colors.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } ?: if (list.loading) Shimmer(Modifier.fillMaxWidth().height(24.dp).clip(BlazixShapes.pill)) else Unit
    }
}

/** The video's chapters, sideways, each with its picture, name and start; a tap jumps there. */
@Composable
private fun ChaptersRow(chapters: List<Chapter>, from: String?, onPick: (Chapter) -> Unit) {
    val state by services.playback.state.collectAsState()
    val current = chapters.lastOrNull { it.startMs <= state.positionMs }
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // One small row, as the service's app has it: the chapter playing now, which opens into all of them.
        val shown = current ?: chapters.first()
        Row(
            Modifier.fillMaxWidth().clip(BlazixShapes.small).background(Blazix.colors.surface).clickable { open = !open }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (shown.picture != null) {
                Thumbnail(shown.picture, Modifier.width(72.dp).aspectRatio(16f / 9f), shape = BlazixShapes.small)
            } else {
                Box(Modifier.width(72.dp).aspectRatio(16f / 9f).clip(BlazixShapes.small).background(Blazix.colors.raised), contentAlignment = Alignment.Center) {
                    Text(durationText(shown.startMs / 1000), style = Blazix.type.label.copy(color = Blazix.colors.accent))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(shown.title, style = Blazix.type.label.copy(color = Blazix.colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Chapters people wrote out say where they came from.
                Text(
                    listOfNotNull("Chapter ${chapters.indexOf(shown) + 1} of ${chapters.size}", from).joinToString(" · "),
                    style = Blazix.type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(BlazixIcons.Down, if (open) "Hide chapters" else "Show chapters", tint = Blazix.colors.muted, modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
        }
        if (open) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(chapters, key = { it.startMs }) { chapter ->
                val now = chapter == current
                Column(
                    Modifier
                        .width(150.dp)
                        .clip(BlazixShapes.small)
                        .background(if (now) Blazix.colors.accent.copy(alpha = 0.16f) else Blazix.colors.surface)
                        .clickable { onPick(chapter) }
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (chapter.picture != null) {
                        Thumbnail(chapter.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = BlazixShapes.small, corner = durationText(chapter.startMs / 1000))
                    } else {
                        // A chapter written out by hand has no picture: its time stands in its place.
                        Text(
                            durationText(chapter.startMs / 1000),
                            style = Blazix.type.label.copy(color = Blazix.colors.accent),
                            modifier = Modifier.padding(start = 8.dp, top = 10.dp),
                        )
                    }
                    Text(
                        chapter.title,
                        style = Blazix.type.label.copy(color = if (now) Blazix.colors.accent else Blazix.colors.text),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

/** How many of the top comments are read for chapters written out by viewers. */
private const val WRITTEN_FROM_COMMENTS = 20

/** Shares partway in are offered from this far on. */
private const val SHARE_FROM_MS = 10_000L

/** Share the link as it is, or from the moment the person is at. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheet(seconds: Long, onShare: (fromNow: Boolean) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Share", style = Blazix.type.heading)
            ChoiceCard("From ${durationText(seconds)}", "Starts where you are now", selected = false, onClick = { onShare(true) }, modifier = Modifier.fillMaxWidth())
            ChoiceCard("From the start", "The video's own link", selected = false, onClick = { onShare(false) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The chips over Up next. */
private enum class NextChip {
    All, FromChannel, Related, ForYou, Recent, Watched;

    fun label(channel: String?): String = when (this) {
        All -> "All"
        FromChannel -> "From ${channel ?: "the channel"}"
        Related -> "Related"
        ForYou -> "For you"
        Recent -> "Recently uploaded"
        Watched -> "Watched"
    }
}

/** Whether a published line such as "3 days ago" or "2 weeks ago" is within about a month. */
private fun isRecent(published: String): Boolean {
    val text = published.lowercase()
    return listOf("second", "minute", "hour", "day", "week").any { it in text } && "month" !in text && "year" !in text
}

/** The video page's side margin. */
private val PAGE_MARGIN = 16.dp
