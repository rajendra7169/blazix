package com.blazify.video.ui.frame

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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.feedRules
import com.blazify.video.core.settings.MiniPlayer
import com.blazify.video.ui.blocks.BuildingBlocks
import com.blazify.video.ui.blocks.ItemMenu
import com.blazify.video.ui.blocks.LocalItemMenu
import com.blazify.video.ui.blocks.feedRules
import com.blazify.video.ui.blocks.hiddenChannels
import com.blazify.video.ui.blocks.hiddenVideos
import com.blazify.video.ui.blocks.hideWatched
import com.blazify.video.ui.blocks.watchedProgress
import com.blazify.video.ui.looks.LookAndFeel
import com.blazify.video.ui.play.MiniRoom
import com.blazify.video.ui.play.PlayerOverlay
import com.blazify.video.ui.screens.AccountScreen
import com.blazify.video.ui.screens.ChannelScreen
import com.blazify.video.ui.screens.ExploreScreen
import com.blazify.video.ui.screens.HomeScreen
import com.blazify.video.ui.screens.LibraryScreen
import com.blazify.video.ui.screens.MomentsScreen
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
import kotlin.math.abs

/**
 * The whole app inside its frame: the screen for the current tab, with the
 * bottom bar under it. Moving between screens fades the old one out while the
 * new one rises in.
 *
 * [devTools] is shown in the Library tab while the engine is being built, so
 * each platform can open its own test screen. In [pictureInPicture] only the
 * video shows, the same one as in the app, so the window opens without a gap.
 */
/** True while the app is the system's picture-in-picture window, where only the video shows. */
val LocalPictureInPicture = compositionLocalOf { false }

@Composable
fun BlazixApp(
    services: Services,
    navigator: Navigator = remember { Navigator() },
    devTools: (@Composable () -> Unit)? = null,
    pictureInPicture: Boolean = false,
) {
    CompositionLocalProvider(LocalServices provides services) {
        NoteProgress(services, navigator)
        // Feeds leave out what the person hid; the lists follow the library.
        val library = rememberLibrary()
        LaunchedEffect(library.hiddenVideos, library.hiddenChannels) {
            hiddenVideos.value = library.hiddenVideos.toSet()
            hiddenChannels.value = library.hiddenChannels.toSet()
        }
        val prefs = rememberPreferences()
        LaunchedEffect(prefs.blockedWords, prefs.hideMembersOnly) { feedRules.value = prefs.feedRules() }
        LaunchedEffect(prefs.hideWatched) { hideWatched.value = prefs.hideWatched }
        LaunchedEffect(library.history) {
            watchedProgress.value = library.history.mapNotNull { saved -> saved.progress?.let { saved.id to it.toFloat() } }.toMap()
        }
        WatchTime()
        var menu by remember { mutableStateOf<Item.Video?>(null) }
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
        // What plays is told to the account as it plays, as the service's own players do, so its history
        // and where each video was left are the same on every device: never while history is paused,
        // in incognito, with the sound off (as for previews in feeds) or on a TV, which tells it itself.
        LaunchedEffect(services) {
            services.playback.state.collect { now ->
                val allowed = services.engine.signedIn && services.preferences.current.keepsHistory && !now.muted && now.castTo == null
                services.engine.watching.update(now.id, now.positionMs, now.playing, allowed)
            }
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
        CompositionLocalProvider(
            LocalItemMenu provides { menu = it },
            LocalOpenChannel provides { id, name -> navigator.open(Screen.Channel(id, name)) },
            LocalPictureInPicture provides pictureInPicture,
        ) {
        Box(Modifier.fillMaxSize().background(Blazix.colors.ground)) {
            HiddenWhile(pictureInPicture && !shortInWindow) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).then(if (shortInWindow) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars))) {
                    AnimatedContent(
                        targetState = navigator.current,
                        transitionSpec = {
                            (fadeIn(tween(BlazixMotion.ENTER_MS / 2)) +
                                slideInVertically(tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) { it / 40 })
                                .togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS)))
                        },
                        label = "screen",
                    ) { entry ->
                        CompositionLocalProvider(LocalEntry provides entry) {
                            Route(entry.screen, navigator, devTools)
                        }
                    }
                }
                if (!shortInWindow) {
                    // Room for the mini player bar, so it never covers the end of a list. The floating one needs none.
                    if (navigator.player.video != null && prefs.miniPlayer == MiniPlayer.Docked) Spacer(Modifier.height(MiniRoom))
                    // A tab taken out of the bar while open gives way to Home.
                    val hiddenTabs = Blazix.appearance.hiddenTabs
                    LaunchedEffect(hiddenTabs) {
                        if (navigator.tab.name in hiddenTabs && navigator.tab !in ALWAYS_SHOWN) navigator.select(Tab.Home)
                    }
                    BottomBar(
                        selected = navigator.tab,
                        onSelect = navigator::select,
                        modifier = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                    )
                }
            }
            }
            PlayerOverlay(navigator, barHeight, pictureInPicture = pictureInPicture)
        }
        menu?.let { video -> ItemMenu(video, navigator, onClose = { menu = null }) }
        com.blazify.video.ui.play.CastChooserHost()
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

/** Notes where the person is in the open video, every few seconds, wherever they are in the app. */
@Composable
private fun NoteProgress(services: Services, navigator: Navigator) {
    LaunchedEffect(services) {
        var notedId: String? = null
        var noted = -1L
        services.playback.state.collect { now ->
            val id = navigator.player.video?.id?.value
            if (id == null || now.id != id || now.durationMs <= 0 || !services.preferences.current.keepsHistory) return@collect
            val seconds = now.positionMs / 1000
            if (id != notedId || abs(seconds - noted) >= NOTE_EVERY_SECONDS) {
                notedId = id
                noted = seconds
                services.library.progress(id, seconds, now.durationMs / 1000)
            }
        }
    }
}

private const val NOTE_EVERY_SECONDS = 5

/** How often, at most, the account's whole library is read again, and its history alone. */
private const val ACCOUNT_SYNC_MS = 10 * 60_000L
private const val HISTORY_SYNC_MS = 20_000L

@Composable
private fun Route(screen: Screen, navigator: Navigator, devTools: (@Composable () -> Unit)?) {
    when (screen) {
        is Screen.Root -> when (screen.tab) {
            Tab.Home -> HomeScreen(navigator)
            Tab.Shorts -> ShortsScreen(startId = null, navigator)
            Tab.Explore -> ExploreScreen(navigator)
            Tab.Offline -> OfflineScreen(navigator)
            Tab.Library -> LibraryScreen(navigator, devTools)
        }
        is Screen.Watch -> Unit
        is Screen.Shorts -> ShortsScreen(screen.startId, navigator, screen.fixed)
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
        Screen.SignIn -> SignInScreen(navigator)
        Screen.BuildingBlocks -> BuildingBlocks()
        Screen.LookAndFeel -> LookAndFeel(services.appearance, services.wallpaperAvailable, onBack = { navigator.back() })
        Screen.Music -> MusicScreen(navigator)
        Screen.Moments -> MomentsScreen(navigator)
        is Screen.MusicAlbum -> MusicAlbumScreen(screen.id, screen.title, navigator)
        is Screen.MusicArtist -> MusicArtistScreen(screen.id, screen.name, navigator)
        is Screen.MusicPlaylist -> MusicPlaylistScreen(screen.id, screen.title, navigator)
        is Screen.MusicMood -> MusicMoodScreen(screen.mood, navigator)
        is Screen.MusicMore -> MusicMoreScreen(screen.browseId, screen.title, navigator)
    }
}
