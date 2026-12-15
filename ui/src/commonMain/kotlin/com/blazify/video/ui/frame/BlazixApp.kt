package com.blazify.video.ui.frame

import com.blazify.video.core.look.MotionLevel
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import com.blazify.video.ui.blocks.notDrawnWhile
import com.blazify.video.ui.blocks.hasMouse
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import com.blazify.video.ui.theme.LocalAppearance
import com.blazify.video.core.look.CardLayout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import com.blazify.video.ui.blocks.LocalOpenChannel
import kotlin.time.TimeSource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import com.blazify.video.core.net.Diagnostics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.feedRules
import com.blazify.video.core.settings.MiniPlayer
import com.blazify.video.ui.blocks.ItemMenu
import com.blazify.video.ui.blocks.DEFAULT_COLUMNS
import com.blazify.video.ui.blocks.gridColumns
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.feedRules
import com.blazify.video.ui.blocks.hiddenChannels
import com.blazify.video.ui.blocks.hiddenVideos
import com.blazify.video.ui.blocks.hideWatched
import com.blazify.video.ui.blocks.watchedParts
import com.blazify.video.ui.blocks.watchedProgress
import com.blazify.video.ui.blocks.watchedThrough
import com.blazify.video.ui.looks.LookAndFeel
import com.blazify.video.ui.play.MiniRoom
import com.blazify.video.ui.play.PlayerOverlay
import com.blazify.video.ui.screens.AccountScreen
import com.blazify.video.ui.screens.ChannelScreen
import com.blazify.video.ui.screens.ExploreScreen
import com.blazify.video.ui.screens.HomeScreen
import com.blazify.video.ui.screens.LibraryScreen
import com.blazify.video.ui.screens.MomentsScreen
import com.blazify.video.ui.screens.RemindersScreen
import com.blazify.video.ui.screens.NotificationsScreen
import com.blazify.video.ui.screens.MusicAlbumScreen
import com.blazify.video.ui.screens.MusicArtistScreen
import com.blazify.video.ui.screens.MusicMoodScreen
import com.blazify.video.ui.screens.MusicMoreScreen
import com.blazify.video.ui.screens.MusicPlaylistScreen
import com.blazify.video.ui.screens.MusicScreen
import com.blazify.video.ui.screens.MyPlaylistScreen
import com.blazify.video.ui.screens.OfflineScreen
import com.blazify.video.ui.screens.PlaylistScreen
import com.blazify.video.ui.screens.SavedScreen
import com.blazify.video.ui.screens.SettingsScreen
import com.blazify.video.ui.screens.ShelfScreen
import com.blazify.video.ui.screens.SavedSoundsScreen
import com.blazify.video.ui.screens.ShortsScreen
import com.blazify.video.ui.screens.SoundScreen
import com.blazify.video.ui.screens.SignInScreen
import com.blazify.video.ui.screens.TopicScreen
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.core.music.isSong
import com.blazify.video.ui.screens.PlaylistsScreen
import com.blazify.video.ui.blocks.countsHidden
import com.blazify.video.ui.blocks.picturesBlurred

/**
 * The whole app inside its frame: the screen for the current tab, with the
 * bottom bar under it. Moving between screens fades the old one out while the
 * new one rises in.
 *
 * In [pictureInPicture] only the video shows, the same one as in the app, so
 * the window opens without a gap.
 */
/** True while the app is the system's picture-in-picture window, where only the video shows. */
val LocalPictureInPicture = compositionLocalOf { false }

/**
 * How much of the foot of a page the floating mini player covers while it shows there, 0 when it doesn't: the
 * scrolling pages leave this much more room after their end, so nothing stays out of reach under it.
 */
val LocalMiniRoom = compositionLocalOf { 0.dp }

/**
 * Takes the person to the service's sign-in page, from wherever they were asked to sign in, such as a
 * comment's thumb: the player steps down to its small size, so the page shows. Null where the platform
 * has no sign-in page.
 */
val LocalSignIn = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun BlazixApp(
    services: Services,
    navigator: Navigator = remember { Navigator() },
    pictureInPicture: Boolean = false,
) {
    CompositionLocalProvider(LocalServices provides services) {
        // What plays is noted by the player's own notes, which outlive this window; it only says which video is open.
        LaunchedEffect(services, navigator) {
            services.notes?.notesFor = { id -> id == navigator.player.video?.id?.value }
            services.autoSpeed?.speedsIn = { id -> navigator.player.video?.let { it.id.value == id && !it.isSong } == true }
        }
        // Feeds leave out what the person hid; the lists follow the library. Only the parts read here are
        // followed, so noting where a video is, every few seconds as it plays, doesn't redraw the whole app.
        LaunchedEffect(services) {
            services.library.library.map { it.hiddenVideos to it.hiddenChannels }.distinctUntilChanged().collect { (videos, channels) ->
                hiddenVideos.value = videos.toSet()
                hiddenChannels.value = channels.toSet()
            }
        }
        val prefs = rememberPreferences()
        LaunchedEffect(prefs.blockedWords, prefs.hideMembersOnly) { feedRules.value = prefs.feedRules() }
        LaunchedEffect(prefs.hideWatched) { hideWatched.value = prefs.hideWatched }
        LaunchedEffect(prefs.hideCounts) { countsHidden.value = prefs.hideCounts }
        LaunchedEffect(prefs.thumbnails) { picturesBlurred.value = prefs.thumbnails == "blur" }
        // How far each video was watched, worked out away from the screen's thread and to the nearest hundredth, so
        // the cards are drawn again only when a bar would show a change, not each time the playing video is noted.
        LaunchedEffect(services) {
            services.library.library.map { it.history }.distinctUntilChanged { a, b -> a === b }.collectLatest { history ->
                val (parts, through) = withContext(Dispatchers.Default) { watchedParts(history) }
                watchedProgress.value = parts
                watchedThrough.value = through
            }
        }
        WatchTime(navigator)
        com.blazify.video.ui.play.TogetherRunner(navigator)
        if (navigator.togetherOpen) {
            com.blazify.video.ui.play.WatchTogetherSheet(onClose = {
                navigator.togetherOpen = false
                navigator.togetherCode = null
            }, code = navigator.togetherCode)
        }
        var menu by remember { mutableStateOf<Item.Video?>(null) }
        var menuWide by remember { mutableStateOf(false) }
        // Signed in, the account's library joins the device's as the app opens, and again on moving
        // between tabs every few minutes, so what was watched on another device shows here too.
        // The whole library as the app opens and every few minutes; its history alone, one light request,
        // whenever the app comes back to the front, a tab changes or History opens, so what another device
        // played shows here within moments.
        var synced by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
        var historySynced by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
        val cameBack by AppFront.cameBackTimes.collectAsState()
        val onHistory = (navigator.current.screen as? Screen.Saved)?.list == SavedList.History
        LaunchedEffect(services, navigator.tab, cameBack, onHistory) {
            if (!services.engine.signedIn) return@LaunchedEffect
            val whole = synced
            if (whole == null || whole.elapsedNow().inWholeMilliseconds >= ACCOUNT_SYNC_MS) {
                synced = TimeSource.Monotonic.markNow()
                historySynced = synced
                services.engine.syncAccount(services.library)
                return@LaunchedEffect
            }
            val last = historySynced
            if (last != null && last.elapsedNow().inWholeMilliseconds < HISTORY_SYNC_MS) return@LaunchedEffect
            historySynced = TimeSource.Monotonic.markNow()
            services.engine.syncHistory(services.library)
        }
        // Signed in, the bell asks the service how many of the account's notifications are new: one light request as the
        // app opens and as it comes back to the front, never more than every quarter of an hour. Signed out, it forgets.
        // Switching to another account asks afresh, for that account's own count.
        val bellAccount = rememberAccount()?.id
        val bellSignedIn = bellAccount != null
        LaunchedEffect(services, cameBack, bellAccount) {
            val inbox = services.inbox ?: return@LaunchedEffect
            if (bellSignedIn) services.engine.checkNotifications(inbox) else inbox.forgetService()
        }
        // The connection coming and going goes in the problem report, so a failure can be read against it.
        LaunchedEffect(services) {
            var before: Boolean? = null
            services.connected.collect { now ->
                if (before != null && now != before) {
                    Diagnostics.info("network", if (now) "connection back (${if (services.meteredNetwork()) "mobile data or metered" else "Wi-Fi or unmetered"})" else "connection lost")
                }
                before = now
            }
        }
        val density = LocalDensity.current
        var barHeight by remember { mutableStateOf(0.dp) }
        // A short video in the window is its own screen, without the tabs; anything else is the player's.
        val shortInWindow = pictureInPicture && navigator.player.video == null && navigator.shortPlaying != null
        val signIn: (() -> Unit)? = remember(services, navigator) {
            if (services.signInPage == null) {
                null
            } else {
                {
                    navigator.player.minimize()
                    navigator.open(Screen.SignIn)
                }
            }
        }
        CompositionLocalProvider(
            LocalItemMenu provides { menu = it },
            LocalOpenChannel provides { id, name -> navigator.open(Screen.Channel(id, name)) },
            LocalPictureInPicture provides pictureInPicture,
            LocalSignIn provides signIn,
        ) {
        val focusManager = LocalFocusManager.current
        val clicks = rememberCoroutineScope()
        // Moving to another tab or screen puts the keyboard away and takes the typing out of any box, so it can
        // never be left up over a page that has nothing to type into.
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(navigator.tab, navigator.current) {
            keyboard?.hide()
            focusManager.clearFocus()
        }
        // While the keyboard is up the tabs make way for it, as in the service's app, so none can be tapped from
        // above it and leave it stuck there.
        val ime = WindowInsets.ime
        val keyboardUp by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Blazix.colors.ground)
                // Where each press lands, before anything takes it, for a computer's menus to open beside.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) {
                                event.changes.firstOrNull()?.let { com.blazify.video.ui.blocks.lastPress = it.position }
                                // A click anywhere takes the typing out of a box, as in a browser, so the keys are the
                                // player's again; a click in a box puts it straight back.
                                if (menuWide) {
                                    com.blazify.video.ui.blocks.boxHasTheKeys = false
                                    focusManager.clearFocus()
                                }
                            }
                            // A button clicked keeps no hold on the keys either, or Space would press it again rather
                            // than pause the video. A moment later, once a box clicked has had time to take the keys.
                            if (event.type == PointerEventType.Release && menuWide) {
                                clicks.launch {
                                    delay(CLICK_SETTLES_MS)
                                    if (!com.blazify.video.ui.blocks.boxHasTheKeys) focusManager.clearFocus()
                                }
                            }
                        }
                    }
                },
        ) {
            // With a computer's room, the app is laid out as the service's site: see [LocalWide]. A phone held
            // sideways is not one: it is too short, and its full-screen player keeps the phone's controls.
            val wide = maxWidth >= WIDE_MIN && (hasMouse || maxHeight >= WIDE_MIN_HEIGHT) && !pictureInPicture
            SideEffect { menuWide = wide }
            var guideOpen by remember { mutableStateOf(true) }
            // Over a video's page, or where the window is too narrow for it to stay open, the guide slides in over everything.
            var guideOver by remember { mutableStateOf(false) }
            val pageShowing = navigator.player.video != null && navigator.player.expanded
            val guideFits = maxWidth >= GUIDE_FULL_MIN
            val fullGuide = wide && guideOpen && maxWidth >= GUIDE_FULL_MIN
            val columns = Blazix.appearance.gridColumns
            val wideGrid = if (wide) wideColumns(maxWidth - (if (fullGuide) GUIDE_FULL else GUIDE_MINI) - 40.dp) else null
            LaunchedEffect(columns, wideGrid) { gridColumns.value = wideGrid ?: if (columns in 2..MAX_COLUMNS) columns else DEFAULT_COLUMNS }
            val look = Blazix.appearance
            // The floating mini player rests over the foot of the page, unless it was moved to the top; on a computer
            // a song goes to the music bar instead, which has its own room.
            val away = navigator.player.video
            val floatingOver = away != null && prefs.miniPlayer == MiniPlayer.Floating && !navigator.player.floatAtTop && !(wide && away.isSong)
            val miniRoom = if (floatingOver) com.blazify.video.ui.play.floatingRoom(maxWidth, wide) else 0.dp
            val screens: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier) {
                    AnimatedContent(
                        targetState = navigator.current,
                        transitionSpec = {
                            if (look.motion == MotionLevel.Off) {
                                EnterTransition.None.togetherWith(ExitTransition.None)
                            } else {
                                (fadeIn(tween(BlazixMotion.ENTER_MS / 2)) +
                                    slideInVertically(tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) { it / 40 })
                                    .togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS)))
                            }
                        },
                        label = "screen",
                    ) { entry ->
                        CompositionLocalProvider(LocalEntry provides entry, LocalMiniRoom provides miniRoom) {
                            if (wide) WideRoute(entry.screen) { Route(entry.screen, navigator) } else Route(entry.screen, navigator)
                        }
                    }
                }
            }
            // Wide, feeds are a grid of cards whatever the phones' layout is set to.
            CompositionLocalProvider(LocalWide provides wide, LocalAppearance provides if (wide) look.copy(cards = CardLayout.Grid) else look) {
            HiddenWhile(pictureInPicture && !shortInWindow) {
            if (wide) {
                Column(Modifier.fillMaxSize().notDrawnWhile { navigator.player.video != null && navigator.player.fullscreen }) {
                    // Short videos in full screen have the window to themselves.
                    val bare = navigator.shortsFullscreen
                    if (!bare) WideTopBar(navigator, onGuide = { if (pageShowing || !guideFits) guideOver = !guideOver else guideOpen = !guideOpen })
                    Row(Modifier.weight(1f).notDrawnWhile { navigator.player.video != null && navigator.player.expanded && navigator.player.collapse.value <= 0f }) {
                        if (!bare) SideGuide(navigator, open = fullGuide)
                        screens(Modifier.weight(1f).fillMaxHeight())
                    }
                    // Room for the music bar across the foot while a song plays, or for the docked mini player.
                    when {
                        navigator.player.video?.isSong == true -> Spacer(Modifier.height(com.blazify.video.ui.play.MusicBarHeight))
                        navigator.player.video != null && prefs.miniPlayer == MiniPlayer.Docked -> Spacer(Modifier.height(MiniRoom))
                    }
                }
            } else {
            Column(Modifier.fillMaxSize().notDrawnWhile { navigator.player.video != null && navigator.player.expanded && navigator.player.collapse.value <= 0f }) {
                screens(Modifier.weight(1f).then(if (shortInWindow) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars)))
                if (!shortInWindow) {
                    // Room for the mini player bar, so it never covers the end of a list. The floating one needs none.
                    if (navigator.player.video != null && prefs.miniPlayer == MiniPlayer.Docked) Spacer(Modifier.height(MiniRoom))
                    // A tab taken out of the bar while open gives way to Home.
                    val hiddenTabs = Blazix.appearance.hiddenTabs
                    LaunchedEffect(hiddenTabs) {
                        if (navigator.tab.name in hiddenTabs && navigator.tab !in ALWAYS_SHOWN) navigator.select(Tab.Home)
                    }
                    if (!keyboardUp) {
                        BottomBar(
                            selected = navigator.tab,
                            onSelect = navigator::select,
                            modifier = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                        )
                    }
                }
            }
            }
            }
            PlayerOverlay(navigator, if (wide || keyboardUp) 0.dp else barHeight, pictureInPicture = pictureInPicture)
            if (wide) GuideDrawer(navigator, guideOver, onClose = { guideOver = false })
            if (wide) com.blazify.video.ui.play.HoverPreviews(navigator)
            // Locked, the app is covered; the floating window of picture in picture never is.
            // With no lock left on the phone to ask for, the app can't be locked, so it never shuts its person out.
            if (AppLock.locked && !pictureInPicture) LockCover(services.unlock.takeIf { services.canLock() })
            }
        }
        // Outside the frame's own layout, so told whether the window is wide: a computer's menu opens beside the pointer.
        menu?.let { video -> CompositionLocalProvider(LocalWide provides menuWide) { ItemMenu(video, navigator, onClose = { menu = null }) } }
        com.blazify.video.ui.play.CastChooserHost()
        // A newer version, offered in a popup as the app finds it; held back while a video fills the screen, behind the
        // lock and in the picture-in-picture window, and shown once the person is back.
        services.updates?.let { updates ->
            val watching = navigator.player.video != null && navigator.player.expanded
            com.blazify.video.ui.blocks.UpdatePromptHost(updates, services.meteredNetwork, hold = watching || AppLock.locked || pictureInPicture)
        }
        // Now and then a star on GitHub is asked for, never over a video.
        services.starPrompt?.let { ask ->
            val watching = navigator.player.video != null && navigator.player.expanded
            com.blazify.video.ui.blocks.StarPromptHost(ask, services.updates, { services.playback.state.value.playing }, hold = watching || AppLock.locked || pictureInPicture)
        }
        com.blazify.video.ui.screens.ShortsAheadLoader(navigator)
        }
    }
}

/**
 * [content], kept with everything it remembers but neither laid out nor drawn while [hidden]: the
 * screens under the picture-in-picture window, which would otherwise all be laid out again at the
 * window's small size before it could show the video.
 */
@Composable
private fun HiddenWhile(hidden: Boolean, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
        if (hidden) {
            layout(constraints.maxWidth, constraints.maxHeight) {}
        } else {
            val shown = measurables.map { it.measure(constraints) }
            layout(constraints.maxWidth, constraints.maxHeight) { shown.forEach { it.place(0, 0) } }
        }
    }
}

/**
 * A screen in a wide window, shaped as the service's site shapes it: the feeds, pages of cards and short videos
 * use the whole width, and lists and settings keep to a column of a width that
 * reads well, in the middle.
 */
@Composable
private fun WideRoute(screen: Screen, content: @Composable () -> Unit) {
    val shorts = (screen is Screen.Root && screen.tab == Tab.Shorts) || screen is Screen.Shorts
    // Look & feel too: its laptop beside the choices needs the room. Search too: its results keep to a column in the middle.
    // The saved lists, playlists and downloads too, laid out as Home is, in a grid across the window.
    val whole = shorts || screen is Screen.Channel || screen is Screen.TopicPage || screen is Screen.Shelf ||
        (screen is Screen.Root && screen.tab == Tab.Home) || screen is Screen.Music || screen is Screen.MusicMood || screen is Screen.MusicMore ||
        screen == Screen.LookAndFeel || screen == Screen.Playlists || (screen is Screen.Root && screen.tab == Tab.Offline) ||
        (screen is Screen.Saved && screen.list != SavedList.History) || (screen is Screen.Root && screen.tab == Tab.Explore)
    // A playlist, the You page and history start where the guide ends, as on the service's site, as wide as it lets them.
    val page = (screen is Screen.Root && screen.tab == Tab.Library) || screen == Screen.Saved(SavedList.History) || screen is Screen.Playlist
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            // Short videos lay themselves out on a computer: upright in the middle, their buttons beside them.
            shorts || whole -> content()
            page -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) { Box(Modifier.widthIn(max = WIDE_PAGE).fillMaxSize()) { content() } }
            else -> Box(Modifier.widthIn(max = WIDE_READING).fillMaxSize()) { content() }
        }
    }
}

/** How long after a click a box clicked is sure to have taken the keys. */
private const val CLICK_SETTLES_MS = 80L

/** The widest a list or a page of settings runs in a wide window. */
private val WIDE_READING = 960.dp

/** The widest a channel or the You page runs, as on the service's site. */
internal val WIDE_PAGE = 1284.dp

/** How often, at most, the account's whole library is read again, and its history alone. */
private const val ACCOUNT_SYNC_MS = 10 * 60_000L
private const val HISTORY_SYNC_MS = 20_000L

@Composable
private fun Route(screen: Screen, navigator: Navigator) {
    when (screen) {
        is Screen.Root -> when (screen.tab) {
            Tab.Home -> HomeScreen(navigator)
            Tab.Shorts -> ShortsScreen(startId = null, navigator)
            Tab.Explore -> ExploreScreen(navigator)
            Tab.Offline -> OfflineScreen(navigator)
            Tab.Library -> LibraryScreen(navigator)
        }
        is Screen.Watch -> Unit
        is Screen.Shorts -> ShortsScreen(screen.startId, navigator, screen.fixed, screen.ends)
        is Screen.Channel -> ChannelScreen(screen.id, screen.name, navigator, screen.startTab)
        is Screen.Sound -> SoundScreen(screen, navigator)
        Screen.SavedSounds -> SavedSoundsScreen(navigator)
        is Screen.Playlist -> PlaylistScreen(screen.id, screen.title, navigator)
        is Screen.TopicPage -> TopicScreen(screen.topic, navigator)
        is Screen.Shelf -> ShelfScreen(screen.reason, screen.title, screen.items, navigator)
        is Screen.Saved -> SavedScreen(screen.list, navigator)
        is Screen.MyPlaylist -> MyPlaylistScreen(screen.id, navigator)
        Screen.Account -> AccountScreen(navigator)
        Screen.Settings -> SettingsScreen(navigator)
        Screen.Playlists -> PlaylistsScreen(navigator)
        is Screen.SettingsPage -> SettingsScreen(navigator, screen.section)
        Screen.SignIn -> SignInScreen(navigator)
        Screen.LookAndFeel -> LookAndFeel(services.appearance, services.wallpaperAvailable, onBack = { navigator.back() })
        Screen.Music -> MusicScreen(navigator)
        Screen.Moments -> MomentsScreen(navigator)
        Screen.Reminders -> RemindersScreen(navigator)
        Screen.Notifications -> NotificationsScreen(navigator)
        is Screen.MusicAlbum -> MusicAlbumScreen(screen.id, screen.title, navigator)
        is Screen.MusicArtist -> MusicArtistScreen(screen.id, screen.name, navigator)
        is Screen.MusicPlaylist -> MusicPlaylistScreen(screen.id, screen.title, navigator)
        is Screen.MusicMood -> MusicMoodScreen(screen.mood, navigator)
        is Screen.MusicMore -> MusicMoreScreen(screen.browseId, screen.title, navigator)
    }
}

/** The most columns the grid can be given. */
private const val MAX_COLUMNS = 4
