package com.blazify.video.ui.frame

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.blazify.video.ui.blocks.BuildingBlocks
import com.blazify.video.ui.looks.LookAndFeel
import com.blazify.video.ui.play.MiniPlayer
import com.blazify.video.ui.screens.AccountScreen
import com.blazify.video.ui.screens.ChannelScreen
import com.blazify.video.ui.screens.ExploreScreen
import com.blazify.video.ui.screens.HomeScreen
import com.blazify.video.ui.screens.LibraryScreen
import com.blazify.video.ui.screens.MyPlaylistScreen
import com.blazify.video.ui.screens.OfflineScreen
import com.blazify.video.ui.screens.PlaylistScreen
import com.blazify.video.ui.screens.SavedScreen
import com.blazify.video.ui.screens.SettingsScreen
import com.blazify.video.ui.screens.ShelfScreen
import com.blazify.video.ui.screens.ShortsScreen
import com.blazify.video.ui.screens.SignInScreen
import com.blazify.video.ui.screens.TopicScreen
import com.blazify.video.ui.screens.WatchScreen
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import kotlin.math.abs

/**
 * The whole app inside its frame: the screen for the current tab, with the
 * bottom bar under it. Moving between screens fades the old one out while the
 * new one rises in.
 *
 * [devTools] is shown in the Library tab while the engine is being built, so
 * each platform can open its own test screen.
 */
@Composable
fun BlazixApp(
    services: Services,
    navigator: Navigator = remember { Navigator() },
    devTools: (@Composable () -> Unit)? = null,
) {
    CompositionLocalProvider(LocalServices provides services) {
        NoteProgress(services)
        Column(Modifier.fillMaxSize().background(Blazix.colors.ground)) {
            Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.statusBars)) {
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
            Mini(services, navigator)
            BottomBar(selected = navigator.tab, onSelect = navigator::select)
        }
    }
}

/**
 * The mini player over the tabs, whenever the video opened last is still
 * playing and its page isn't showing. Short videos take the player over, so it
 * steps aside for them.
 */
@Composable
private fun Mini(services: Services, navigator: Navigator) {
    val state by services.playback.state.collectAsState()
    val watching = services.watching
    val screen = navigator.current.screen
    val onItsPage = screen is Screen.Watch && screen.video.id == watching?.id
    val shown = watching != null && state.id == watching.id.value && state.problem == null && !onItsPage
    var last by remember { mutableStateOf(watching) }
    if (watching != null) last = watching
    AnimatedVisibility(
        visible = shown,
        enter = slideInVertically(tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) { it } + fadeIn(tween(BlazixMotion.QUICK_MS)),
        exit = slideOutVertically(tween(BlazixMotion.ENTER_MS / 2)) { it } + fadeOut(tween(BlazixMotion.QUICK_MS)),
    ) {
        last?.let { video ->
            MiniPlayer(
                video,
                state,
                services.playback,
                onOpen = { navigator.open(Screen.Watch(video)) },
                onClose = {
                    services.playback.pause()
                    services.watching = null
                },
            )
        }
    }
}

/** Notes where the person is in the video they opened, every few seconds, wherever they are in the app. */
@Composable
private fun NoteProgress(services: Services) {
    LaunchedEffect(services) {
        var notedId: String? = null
        var noted = -1L
        services.playback.state.collect { now ->
            val id = services.watching?.id?.value
            if (id == null || now.id != id || now.durationMs <= 0) return@collect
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
        is Screen.Watch -> WatchScreen(screen.video, navigator)
        is Screen.Shorts -> ShortsScreen(screen.startId, navigator)
        is Screen.Channel -> ChannelScreen(screen.id, screen.name, navigator)
        is Screen.Playlist -> PlaylistScreen(screen.id, screen.title, navigator)
        is Screen.TopicPage -> TopicScreen(screen.topic, navigator)
        is Screen.Shelf -> ShelfScreen(screen.reason, screen.title, screen.items, navigator)
        is Screen.Saved -> SavedScreen(screen.list, navigator)
        is Screen.MyPlaylist -> MyPlaylistScreen(screen.id, navigator)
        Screen.Account -> AccountScreen(navigator)
        Screen.Settings -> SettingsScreen(navigator)
        Screen.SignIn -> SignInScreen(navigator)
        Screen.BuildingBlocks -> BuildingBlocks()
        Screen.LookAndFeel -> LookAndFeel(services.appearance, services.wallpaperAvailable)
    }
}
