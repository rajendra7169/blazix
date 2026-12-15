package com.blazify.video.ui.screens

import androidx.compose.foundation.gestures.scrollBy
import com.blazify.video.ui.blocks.ProblemState
import com.blazify.video.ui.blocks.RowArrows
import com.blazify.video.ui.blocks.SideRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import com.blazify.video.ui.frame.LocalWide
import com.blazify.video.core.look.CardLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import com.blazify.video.ui.blocks.FetchPicturesAhead
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Spacer
import com.blazify.video.ui.blocks.MenuRow
import com.blazify.video.ui.play.PlaylistPanel
import com.blazify.video.ui.play.PlaylistBar
import androidx.compose.animation.AnimatedVisibility
import com.blazify.video.ui.blocks.ChaptersClose
import com.blazify.video.ui.blocks.ChaptersOpen
import com.blazify.video.ui.blocks.picture
import com.blazify.video.ui.blocks.ChapterStrip
import androidx.compose.ui.layout.layout
import com.blazify.video.ui.blocks.feed
import com.blazify.video.ui.blocks.Chip
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import com.blazify.video.ui.blocks.LocalRowPictureShare
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import com.blazify.video.core.browse.ChannelSummary
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.blazify.video.core.download.offlineUpNext
import com.blazify.video.core.browse.Page
import com.blazify.video.core.browse.Upcoming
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
import com.blazify.video.ui.blocks.RowsSkeleton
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
import com.blazify.video.ui.frame.rememberConnected
import com.blazify.video.ui.frame.rememberDownloads
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibraryPart
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.CommentList
import com.blazify.video.ui.play.CommentRow
import com.blazify.video.ui.play.CommentsPanel
import com.blazify.video.ui.play.CommentsSheet
import com.blazify.video.ui.play.commentsOnPage
import com.blazify.video.ui.play.ChatFeed
import com.blazify.video.ui.play.ChatTeaser
import com.blazify.video.ui.play.LiveChatPanel
import com.blazify.video.ui.play.DescriptionSheet
import com.blazify.video.ui.play.shownLikes
import com.blazify.video.ui.play.PlayerSheet
import com.blazify.video.ui.play.TranscriptSheet
import com.blazify.video.ui.play.hasBlockedWord
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch
import com.blazify.video.ui.blocks.shownTitle
import com.blazify.video.ui.play.SEGMENT

/**
 * The page under the player, laid out where people expect it: the title, the
 * channel with Subscribe, a row of actions, the comments, and then what to
 * watch next, which gets most of the room. Signed in, likes and subscriptions
 * also go to the person's account.
 */
@Composable
fun WatchPage(
    video: Item.Video,
    sheet: PlayerSheet,
    navigator: Navigator,
    modifier: Modifier = Modifier,
    /** Room kept at the top of the page for the video, where it stands over the page rather than above it. */
    videoRoom: Dp = 0.dp,
    /** The videos to watch next go beside the page rather than under it, on a computer with the room. */
    nextBeside: Boolean = false,
    /** Room above the videos to watch next beside the page, level with the video's top. */
    nextTop: Dp = 0.dp,
    /** The videos to watch next start under the video, in theater mode, moving up with it as the page scrolls. */
    nextUnder: Boolean = false,
    /** How wide the videos to watch next beside the page are: see [wideNextWidth]. */
    nextWidth: Dp = 402.dp,
) {
    val services = services
    val id = video.id.value
    // Only the parts of the library this page shows, so it isn't built again each time the playing video is noted.
    val seenIds by rememberLibraryPart { library -> library.history.mapTo(HashSet()) { it.id } }
    val followedIds by rememberLibraryPart { library -> library.subscriptions.mapTo(HashSet()) { it.id } }
    val liked by rememberLibraryPart(id) { it.isLiked(id) }
    val keptHere by rememberLibraryPart(id) { library -> library.isInWatchLater(id) || library.myPlaylists.any { it.has(id) } }
    val prefs = rememberPreferences()
    val layout = Blazix.appearance.cards
    val scope = rememberCoroutineScope()
    // Given up on after a while rather than left loading, and asked for once more by itself a moment later: a page
    // that never came showed shapes standing in for it forever, with no way to ask again.
    val page = rememberLoad("page", id) { withTimeoutOrNull(PAGE_WAIT_MS) { services.engine.videoPage(id) } }
    var askedAgain by remember(id) { mutableStateOf(false) }
    LaunchedEffect(page.state) {
        if (page.state !is Load.Failed || askedAgain) return@LaunchedEffect
        askedAgain = true
        delay(ASK_AGAIN_MS)
        page.retry()
    }
    // Read through a derived value, so the page redraws when the video turns out to be live, not on every tick.
    val playing = services.playback.state.collectAsState()
    val liveNow by remember(id) { derivedStateOf { playing.value.id == id && playing.value.live } }
    val refused by remember(id) { derivedStateOf { playing.value.id == id && playing.value.problem != null } }
    val loaded = (page.state as? Load.Ready)?.value
    // A page that came back with neither a title nor a channel, for a video the player was refused, is for one that
    // isn't there any more, or never was: it says why, as the player does, rather than an empty title over 0 likes
    // and 0 dislikes and buttons for a video that can't be had.
    val whyGone by remember(id) { derivedStateOf { playing.value.takeIf { it.id == id }?.problem } }
    val gone = loaded != null && loaded.title.isBlank() && loaded.channel == null && whyGone != null
    var votesAgain by remember(id) { mutableIntStateOf(0) }
    val votes by produceState<Votes?>(null, id, prefs.dislikes, votesAgain) { value = if (prefs.dislikes) offScreen { services.engine.community.votes(id) } else null }
    // Opened, or failed, with no connection: once it is back, the page, the video and its dislikes are asked for
    // again by themselves, once, rather than leaving their messages up until Try again is pressed.
    val online = rememberConnected()
    var wasOffline by remember(id) { mutableStateOf(!online) }
    LaunchedEffect(online) {
        if (!online) {
            wasOffline = true
            return@LaunchedEffect
        }
        if (!wasOffline) return@LaunchedEffect
        wasOffline = false
        if (page.state is Load.Failed) page.retry()
        val now = playing.value
        if (now.id == id && now.problem != null) services.playback.retry()
        if (votes == null && prefs.dislikes) votesAgain++
    }
    val related = rememberPaged(
        "related",
        loaded?.id,
        first = { loaded?.related ?: Page(emptyList(), null) },
        more = { services.engine.videos.moreRelated(it) },
    )
    FetchPicturesAhead(related.items)
    // With no connection, the videos on the device are what can play next: Up next, autoplay and Next go on down the
    // Offline list rather than to related videos that can't load, or to Try again. Back online, related ones return.
    val downloads = rememberDownloads()
    val offlineNext = remember(downloads, id) { offlineUpNext(downloads, id) }
    val fromDevice = offlineNext.isNotEmpty() && (!online || (page.state is Load.Failed && related.items.isEmpty()))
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
    LaunchedEffect(related.items, fromDevice, offlineNext) {
        if (fromDevice) {
            sheet.upNext = offlineNext
            return@LaunchedEffect
        }
        // Videos not watched yet come first, so autoplay doesn't go round in circles.
        val seen = services.library.current.history.mapTo(HashSet()) { it.id }
        sheet.upNext = related.items.filterIsInstance<Item.Video>().filter { !it.isShort && it.id != video.id }.sortedBy { it.id.value in seen }
    }
    // What plays next is found while this one plays, so autoplay and Next start at once.
    LaunchedEffect(sheet.next?.id) { sheet.next?.let { lookAhead(services, it.id.value, fetchStart = true) } }
    val comments = remember(loaded?.commentsKey) { loaded?.commentsKey?.let { CommentList(services.engine.comments, it) } }
    LaunchedEffect(comments) { comments?.start() }
    // A premiere or a live broadcast still to come, as its card in a feed or its page says, or as the player
    // finds it can't be played yet: when it starts comes from the service's web player, which says.
    val upcoming by produceState<Upcoming?>(null, id, video.upcomingSeconds, loaded?.waiting, refused) {
        if (video.upcomingSeconds != null || loaded?.waiting == true || refused) {
            value = offScreen { runCatching { services.engine.upcoming.of(id) }.getOrNull() } ?: value
        }
    }
    // A reminder set for it follows a start the channel moved.
    LaunchedEffect(upcoming) {
        val found = upcoming ?: return@LaunchedEffect
        val store = services.reminders ?: return@LaunchedEffect
        if (store.current.any { it.videoId == found.videoId && it.startsAtSeconds != found.startsAtSeconds }) store.moveTo(found.videoId, found.startsAtSeconds)
    }
    // A broadcast's chat, live or replayed, where the comments would be; it reads only while it is open.
    val chat = remember(loaded?.chatKey) { loaded?.chatKey?.let { ChatFeed(services.engine.chat, it, loaded.chatReplay) } }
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
    var disliked by sheet::disliked
    LaunchedEffect(loaded?.likeStatus) { if (loaded?.likeStatus == "DISLIKE") disliked = true }
    var describing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var sharingFrom by remember { mutableStateOf<Long?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val saved = SavedVideo.from(video)
    val list = rememberKept("list") { LazyListState() }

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

    fun share() {
        // Partway in, the person can share the moment they are at, as the link's start.
        val now = services.playback.state.value.takeIf { it.id == id && !it.live }?.positionMs ?: 0
        if (now >= SHARE_FROM_MS) sharingFrom = now / 1000 else services.share("https://youtu.be/$id")
    }

    fun subscribe(owner: ChannelSummary, followed: Boolean) {
        services.library.toggleSubscription(SavedChannel.from(owner))
        if (services.engine.signedIn) {
            scope.launch { if (followed) services.engine.actions.unsubscribe(owner.id) else services.engine.actions.subscribe(owner.id) }
        }
    }

    // A time tapped in the words jumps the video there, with the sheet put away so it shows;
    // a link to the service's own pages opens here, any other in the browser.
    val uris = LocalUriHandler.current
    val jumpTo: (Long) -> Unit = { ms ->
        describing = false
        services.playback.seekTo(ms)
    }
    val follow: (String) -> Unit = { link -> if (!navigator.openLink(link)) runCatching { uris.openUri(link) } }
    // A broadcast that is live now can only be watched, not kept; one still to come has nothing to keep yet.
    val canKeep = services.downloads != null && !video.isLive && !liveNow && upcoming == null
    val wide = LocalWide.current

    val uriHandler = LocalUriHandler.current
    // The comments open over the page, under the video, which goes on playing above them.
    val commentsShown = sheet.commentsOpen && comments != null
    val chatShown = sheet.chatOpen && chat != null
    // On a computer the videos to watch next are a list of rows, beside the page when there is room for them.
    val nextLayout = if (LocalWide.current) CardLayout.List else layout
    val beside = nextBeside
    val infoItems: LazyListScope.() -> Unit = {
        // Compact, as the service's app is now: the title on one line, then one line of who and how many,
        // then the channel and every action on a single row of plain icons, the rest under the dots.
        // In a watch-together room, a pill says so, and opens the room.
        item("together") { com.blazify.video.ui.play.TogetherPill(onOpen = { navigator.togetherOpen = true }, Modifier.padding(bottom = 4.dp)) }
        if (wide) {
            item("title") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val title = shownTitle(video.id.value, if (gone) video.title.ifBlank { whyGone.orEmpty() } else loaded?.title ?: video.title)
                    if (title.isBlank()) Shimmer(Modifier.fillMaxWidth(0.7f).height(24.dp).clip(BlazixShapes.pill)) else WideTitle(title)
                    WholeVideoLabels(id)
                }
            }
            if (!gone) item("channel") {
                val owner = loaded?.channel
                if (loaded == null && page.state is Load.Failed) {
                    ProblemState(page::retry, message = "This video's details didn't load. Check the connection and try again.")
                } else if (loaded == null) {
                    Shimmer(Modifier.fillMaxWidth(0.5f).height(40.dp).clip(BlazixShapes.pill))
                } else {
                    // A page whose owner couldn't be read still has its buttons, rather than a row loading for ever.
                    val followed = owner != null && owner.id in followedIds
                    val likes = shownLikes(loaded.likesText, votes)
                    WideChannelRow(
                        owner,
                        followed,
                        prefs.hideCounts,
                        onChannel = { owner?.let { navigator.open(Screen.Channel(it.id, it.name)); sheet.minimize() } },
                        onSubscribe = { owner?.let { subscribe(it, followed) } },
                    ) {
                        // How many disliked comes from the open project that estimates it, as the service shows no count.
                        val dislikes = votes?.let { compactCount(it.dislikes) }
                        LikePill(liked, disliked, likes?.takeIf { !prefs.hideCounts }, dislikes?.takeIf { !prefs.hideCounts }, ::like, ::dislike)
                        RoundAction(BlazixIcons.Share, "Share", ::share)
                        if (canKeep) {
                            val (label, lit) = downloadLabel(id)
                            RoundAction(if (lit) BlazixIcons.Check else BlazixIcons.Offline, label, { downloading = true }, on = lit)
                        }
                        val kept = keptHere
                        RoundAction(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Saved" else "Save", { saving = true }, on = kept)
                        Box {
                            MorePill { more = true }
                            WideMoreMenu(
                                open = more,
                                link = "https://youtu.be/$id",
                                canRead = !video.isLive && !liveNow && upcoming == null,
                                onRead = { more = false; reading = true },
                                onClose = { more = false },
                            )
                        }
                    }
                }
            }
            loaded?.let { page -> item("description") { DescriptionBox(page, page.viewsText?.let(::shortViews), prefs.hideCounts, jumpTo, follow) } }
        } else {
        item("title") {
            val owner = loaded?.channel
            Column(Modifier.clip(BlazixShapes.small).clickable(enabled = loaded != null && !gone) { describing = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val title = if (gone) video.title.ifBlank { whyGone.orEmpty() } else loaded?.title ?: video.title
                Text(shownTitle(video.id.value, title), style = Blazix.type.title.copy(fontSize = Blazix.type.heading.fontSize * 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val likes = shownLikes(loaded?.likesText, votes)
                // How many disliked, as the open project estimates it, beside the likes as the wide page has it in its pill.
                val dislikes = votes?.let { compactCount(it.dislikes) }
                val parts = if (loaded == null) {
                    listOf(video.metaLine(withChannel = true))
                } else if (gone) {
                    emptyList()
                } else {
                    listOfNotNull(
                        likes?.takeIf { !prefs.hideCounts }?.let { if (it == "1") "1 like" else "$it likes" },
                        dislikes?.takeIf { !prefs.hideCounts }?.let { if (it == "1") "1 dislike" else "$it dislikes" },
                        loaded.viewsText?.takeIf { !prefs.hideCounts }?.let(::shortViews),
                        loaded.relativeDateText,
                    )
                }
                if (!gone) Text(
                    buildAnnotatedString {
                        (owner?.handle ?: owner?.name)?.let {
                            withStyle(SpanStyle(color = Blazix.colors.text)) { append(it) }
                            append("   ")
                        }
                        append(parts.joinToString("   "))
                        withStyle(SpanStyle(color = Blazix.colors.text)) { append("   more") }
                    },
                    style = Blazix.type.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WholeVideoLabels(id)
            }
        }
        if (!gone) item("channel") {
            val owner = loaded?.channel
            if (loaded == null) {
                Shimmer(Modifier.fillMaxWidth().height(40.dp).clip(BlazixShapes.small))
            } else {
                // A page whose owner couldn't be read still has its buttons, rather than a row loading for ever.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (owner != null) {
                    val followed = owner.id in followedIds
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).clickable { navigator.open(Screen.Channel(owner.id, owner.name)); sheet.minimize() },
                    ) {
                        Initial(owner.name, Modifier.size(38.dp))
                        AsyncImage(owner.thumbnails.firstOrNull()?.url, owner.name, Modifier.size(38.dp).clip(CircleShape))
                    }
                    Spacer(Modifier.width(10.dp))
                    SubscribeButton(followed) { subscribe(owner, followed) }
                    }
                    // The icons share what room is left, each up to its full size, so all fit on a narrow phone.
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    PageIcon(if (liked) BlazixIcons.ThumbUpFilled else BlazixIcons.ThumbUp, if (liked) "Liked" else "Like", ::like, on = liked)
                    PageIcon(if (disliked) BlazixIcons.ThumbDownFilled else BlazixIcons.ThumbDown, if (disliked) "Disliked" else "Dislike", ::dislike, on = disliked)
                    PageIcon(BlazixIcons.Share, "Share", ::share)
                    if (canKeep) {
                        val (label, lit) = downloadLabel(id)
                        PageIcon(if (lit) BlazixIcons.Check else BlazixIcons.Offline, label, { downloading = true }, on = lit)
                    }
                    PageIcon(BlazixIcons.Dots, "More", { more = true })
                    }
                }
            }
        }
        }
        upcoming?.let { found ->
            item("upcoming") { UpcomingCard(found, onWatch = { services.playback.retry() }) }
        }
        (loaded?.chapters?.takeIf { it.isNotEmpty() }?.let { it to null } ?: written)?.let { (chapters, from) ->
            item("chapters") { ChaptersRow(chapters, from, video.picture) { services.playback.seekTo(it.startMs) } }
        }
        if (chat != null && !beside) {
            item("chat") { ChatTeaser(chat.replay) { sheet.chatOpen = true } }
        }
        // The playlist or queue playing, folded to its name and what plays next; it opens over the page.
        if (wide && !beside && (sheet.list != null || sheet.queue.isNotEmpty())) {
            item("playlist") { PlaylistBar(sheet) }
        }
        if (comments != null && !prefs.hideComments) {
            if (wide) {
                commentsOnPage(comments, prefs.blockedWords, onTime = { ms -> services.playback.seekTo(ms) }, onLink = follow)
            } else {
                item("comments") {
                    CommentsTeaser(comments) { sheet.commentsOpen = true }
                }
            }
        }
        if (!wide && (sheet.list != null || sheet.queue.isNotEmpty())) {
            item("playlist") { PlaylistBar(sheet) }
        }
    }
    val nextItems: LazyListScope.() -> Unit = {
        // Beside the page on a computer, as on the service's site, the chat and the playlist playing lead the column
        // in boxes of their own, rather than opening over the whole page.
        if (beside && chat != null) {
            item("chat-beside") {
                if (sheet.chatOpen) {
                    Box(Modifier.fillMaxWidth().height(SIDE_BOX).clip(BlazixShapes.card).border(1.dp, Blazix.colors.line, BlazixShapes.card)) {
                        LiveChatPanel(chat, onClose = { sheet.chatOpen = false })
                    }
                } else {
                    ShowChat(chat.replay) { sheet.chatOpen = true }
                }
            }
        }
        if (beside && (sheet.list != null || sheet.queue.isNotEmpty())) {
            item("playlist-beside") {
                if (sheet.queueOpen) {
                    Box(Modifier.fillMaxWidth().height(SIDE_BOX).clip(BlazixShapes.card).border(1.dp, Blazix.colors.line, BlazixShapes.card)) {
                        PlaylistPanel(sheet, onClose = { sheet.queueOpen = false })
                    }
                } else {
                    PlaylistBar(sheet)
                }
            }
        }
        // Focus in Settings can leave the list of videos to watch next out; autoplay still goes on to one.
        if (!prefs.hideUpNext) {
        // On a computer the chips lead the column, and autoplay is a switch in the player's bar, as on the service's site.
        if (!wide) item("next") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", style = Blazix.type.heading, modifier = Modifier.weight(1f))
                Text("Autoplay", style = Blazix.type.caption, modifier = Modifier.padding(end = 8.dp))
                Box(Modifier.clip(BlazixShapes.pill).clickable { services.preferences.update { it.copy(autoplay = !it.autoplay) } }) {
                    Toggle(prefs.autoplay)
                }
            }
        }
        val chipRow: @Composable () -> Unit = {
            val chipList = rememberLazyListState()
            Box {
            LazyRow(
                (if (beside) Modifier else Modifier
                    .layout { measurable, constraints ->
                        val margin = PAGE_MARGIN.roundToPx()
                        val wide = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + margin * 2, maxWidth = constraints.maxWidth + margin * 2))
                        layout(constraints.maxWidth, wide.height) { wide.place(-margin, 0) }
                    }
                    .background(Blazix.colors.ground))
                    .padding(vertical = 8.dp),
                state = chipList,
                contentPadding = PaddingValues(horizontal = if (beside) 0.dp else PAGE_MARGIN),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(chips, key = { it.name }) { each ->
                    Chip(each.label(loaded?.channel?.name), each == chip, { chip = each })
                }
            }
            RowArrows(chipList)
            }
        }
        // The chips stay under the video as the list scrolls, as in the service's app, across the page's whole width;
        // beside the page on a computer they lead the column and scroll with it, over the video's glow.
        if (beside) item("next-chips") { chipRow() } else stickyHeader("next-chips") { chipRow() }
        if (fromDevice) {
            item("from-device") { Text("Downloaded, to watch with no connection", style = Blazix.type.caption) }
            feed(offlineNext, nextLayout, navigator::open, keyPrefix = "kept:", withShorts = false)
        } else if (chip == NextChip.All) {
            // The videos to watch next come with the page; until it does, rows shaped like them stand in.
            if (page.state is Load.Loading) item("related-loading") { RowsSkeleton(6) }
            if (page.state is Load.Failed && !wide) item("related-failed") { ProblemState(page::retry, message = "The videos to watch next didn't load.") }
            pagedFeed(related, nextLayout, navigator::open, keyPrefix = "related:", withShorts = prefs.shortsInFeeds)
        } else {
            val shown = chosen
            when {
                shown == null -> item("chip-loading") { Text("Finding videos…", style = Blazix.type.caption) }
                shown.isEmpty() -> item("chip-empty") { Text("Nothing here for this video.", style = Blazix.type.caption) }
                else -> feed(shown, nextLayout, navigator::open, keyPrefix = "chip-${chip.name}:", withShorts = prefs.shortsInFeeds)
            }
        }
        }
    }
    // On a computer the video is the top of the page: the room kept for it scrolls away with the rest, and the
    // player follows, as a web page's video would.
    val room: LazyListScope.() -> Unit = { if (videoRoom > 0.dp) item("video-room") { Spacer(Modifier.height(videoRoom - 2.dp)) } }
    // A window grown from the narrow layout into the wide one: the list kept its place on the title, so the room for
    // the video came in above it already scrolled away, and the video with it, leaving a page with no player. If the
    // page was at its top, it goes back to the top, room and all.
    var hadRoom by remember { mutableStateOf(videoRoom > 0.dp) }
    LaunchedEffect(videoRoom > 0.dp) {
        val hasRoom = videoRoom > 0.dp
        // At the top it is the first row, or the second once the room has been laid out above it.
        if (hasRoom && !hadRoom && list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset == 0) list.scrollToItem(0)
        hadRoom = hasRoom
    }
    if (videoRoom > 0.dp) {
        LaunchedEffect(list) {
            snapshotFlow { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE }
                .collect { sheet.pageScroll = it }
        }
        DisposableEffect(Unit) { onDispose { sheet.pageScroll = 0f } }
        val wheel = rememberCoroutineScope()
        DisposableEffect(list) {
            sheet.scrollPage = { by -> wheel.launch { list.scrollBy(by) } }
            onDispose { sheet.scrollPage = null }
        }
    }
    Box(modifier) {
    if (beside) {
        // The page under the video on the left, and the videos to watch next down the right, as the service's site has them.
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(WIDE_GAP)) {
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight(),
                state = list,
                contentPadding = PaddingValues(top = if (videoRoom > 0.dp) 0.dp else 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                room()
                infoItems()
            }
            CompositionLocalProvider(LocalRowPictureShare provides NEXT_PICTURE_SHARE) {
            LazyColumn(
                Modifier
                    .width(nextWidth)
                    .fillMaxHeight()
                    .then(if (nextUnder) Modifier.offset { IntOffset(0, (nextTop.toPx() - sheet.pageScroll).coerceAtLeast(0f).roundToInt()) } else Modifier),
                state = rememberLazyListState(),
                contentPadding = PaddingValues(top = if (nextUnder) 0.dp else nextTop, bottom = 32.dp + if (nextUnder) nextTop else 0.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = nextItems,
            )
            }
        }
    } else {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = PAGE_MARGIN, top = if (videoRoom > 0.dp) 0.dp else 12.dp, end = PAGE_MARGIN, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        room()
        infoItems()
        nextItems()
    }
    }
    // Beside the page on a computer these are boxes in the column, not panels over the page. Where the page runs
    // under the video on a computer, they open under the video rather than behind it.
    val underVideo = Modifier.padding(top = videoRoom)
    if (sheet.queueOpen && !commentsShown && !chatShown && !beside) PlaylistPanel(sheet, onClose = { sheet.queueOpen = false }, underVideo)
    if (commentsShown && !chatShown && !beside) {
        CommentsPanel(comments!!, onClose = { sheet.commentsOpen = false }, underVideo, onTime = { ms -> services.playback.seekTo(ms) }, onLink = { link ->
            if (!navigator.openLink(link)) runCatching { uriHandler.openUri(link) }
        })
    }
    if (chatShown && !beside) LiveChatPanel(chat!!, onClose = { sheet.chatOpen = false }, underVideo)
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
    if (more && !wide) {
        val kept = keptHere
        MoreSheet(
            kept = kept,
            canRead = !video.isLive && !liveNow && upcoming == null,
            onSave = { more = false; saving = true },
            onRead = { more = false; reading = true },
            onDescribe = { more = false; describing = true },
            onClose = { more = false },
        )
    }
    if (reading) {
        TranscriptSheet(id, onClose = { reading = false }, onTime = { ms ->
            reading = false
            services.playback.seekTo(ms)
        })
    }
    if (describing && loaded != null) {
        DescriptionSheet(loaded, shownLikes(loaded.likesText, votes), votes?.let { compactCount(it.dislikes) }?.takeIf { !prefs.hideCounts }, onClose = { describing = false }, onTime = jumpTo, onLink = follow)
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

/** One of the plain icons on the video's row of actions, warm when on. */
@Composable
private fun RowScope.PageIcon(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.weight(1f, fill = false).widthIn(max = 40.dp).fillMaxWidth().height(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
    }
}

/** What the row of icons leaves out, under its dots: saving, the transcript and the description. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(kept: Boolean, canRead: Boolean, onSave: () -> Unit, onRead: () -> Unit, onDescribe: () -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            MenuRow(if (kept) BlazixIcons.SaveFilled else BlazixIcons.Save, if (kept) "Saved" else "Save to a playlist", onSave)
            if (canRead) MenuRow(BlazixIcons.Lyrics, "Transcript", onRead)
            MenuRow(BlazixIcons.Info, "Description", onDescribe)
        }
    }
}

/** On a computer, what the pills leave out, in a menu by the dots rather than a sheet from the foot. */
@Composable
private fun WideMoreMenu(open: Boolean, link: String, canRead: Boolean, onRead: () -> Unit, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    DropdownMenu(open, onDismissRequest = onClose, modifier = Modifier.background(Blazix.colors.raised)) {
        if (canRead) {
            DropdownMenuItem(
                text = { Text("Show transcript", style = Blazix.type.body) },
                onClick = onRead,
                leadingIcon = { Icon(BlazixIcons.Lyrics, null, tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) },
            )
        }
        DropdownMenuItem(
            text = { Text("Copy link", style = Blazix.type.body) },
            onClick = {
                clipboard.setText(AnnotatedString(link))
                onClose()
            },
            leadingIcon = { Icon(BlazixIcons.Link, null, tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) },
        )
    }
}

/** "706,123 views" as "706K views", as the compact line under the title words it. */
private fun shortViews(text: String): String =
    text.filter(Char::isDigit).toLongOrNull()?.takeIf { text.contains("view", ignoreCase = true) }?.let { "${compactCount(it)} views" } ?: text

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
private fun ChaptersRow(chapters: List<Chapter>, from: String?, picture: String?, onPick: (Chapter) -> Unit) {
    val state by services.playback.state.collectAsState()
    val current = chapters.lastOrNull { it.startMs <= state.positionMs }
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The row the service's app has: how many there are and their pictures side by side, the one playing
        // ringed; it opens into all of them. Chapters people wrote out say where they came from.
        ChapterStrip(chapters, picture, open, onToggle = { open = !open }, current = current)
        if (!open) from?.let { Text(it, style = Blazix.type.caption) }
        AnimatedVisibility(open, enter = ChaptersOpen, exit = ChaptersClose) {
        SideRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

/** Between the page and the videos to watch next beside it, and how wide that list is, on a computer. */
val WIDE_GAP = 16.dp

/** How tall the chat and the playlist stand at the head of the column beside the page. */
private val SIDE_BOX = 560.dp

/** The chat folded away at the head of the column beside the page: a bordered box with one wide button, as on the service's site. */
@Composable
private fun ShowChat(replay: Boolean, onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(BlazixShapes.card).border(1.dp, Blazix.colors.line, BlazixShapes.card).padding(12.dp)) {
        Box(
            Modifier.fillMaxWidth().height(36.dp).clip(BlazixShapes.pill).background(Blazix.colors.surface).clickable(onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) { Text(if (replay) "Show chat replay" else "Show chat", style = Blazix.type.label.copy(fontWeight = FontWeight.SemiBold)) }
    }
}

/** The share of the list beside a video its pictures take, as on the service's site. */
private const val NEXT_PICTURE_SHARE = 0.625f

/**
 * How wide the videos to watch next run beside the page in a window [width] wide, as the service's site sizes
 * them: a little over a quarter of the window, no narrower than 320, so 392 at 1440 and 520 at 1920.
 */
fun wideNextWidth(width: Dp): Dp = (width * 0.2664f + 8.dp).coerceAtLeast(320.dp)

/**
 * What viewers say the whole video [id] is, as the community project marks it: "Sponsored video",
 * "Exclusive access" or "Self promotion", as small pills in the colour of the parts they mark on the seek
 * bar. Nothing when they say nothing, or while marked parts aren't looked for.
 */
@Composable
private fun WholeVideoLabels(id: String) {
    val sponsors = services.sponsors ?: return
    val found by sponsors.segments.collectAsState()
    val labels = found?.takeIf { it.id == id }?.whole.orEmpty()
    if (labels.isEmpty()) return
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label ->
            Row(
                Modifier.clip(BlazixShapes.pill).background(SEGMENT.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(SEGMENT))
                Text(label.label, style = Blazix.type.caption.copy(color = Blazix.colors.text))
            }
        }
    }
}

/** How long a video's page is waited for before it counts as not having come, and the pause before asking again. */
private const val PAGE_WAIT_MS = 25_000L
private const val ASK_AGAIN_MS = 2_000L
