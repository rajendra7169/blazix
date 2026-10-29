package com.blazify.video.desktop

import com.blazify.video.desktop.signin.SignInWindow
import com.blazify.video.desktop.signin.DesktopSignIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import com.blazify.video.ui.play.PlayerState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.window.rememberWindowState
import com.blazify.video.core.Engine
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.ui.frame.BlazixApp
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.play.NoPlayback
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.theme.BlazixTheme
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import org.jetbrains.skia.Image

/**
 * Blazix for Windows and Linux: the same screens as the phones, on the same
 * engine, in a window. Escape steps back. Videos play through VLC.
 */
fun main() = application {
    val account = remember { AccountStore() }
    val engine = remember { Engine(account) }
    val appearance = remember { AppearanceStore() }
    val preferences = remember { PreferencesStore() }
    // VLC on the computer plays the videos; without it, the player says how to get it.
    val playback = remember { VlcPlayback.createOrNull(engine, preferences) }
    val services = remember {
        Services(
            engine,
            appearance,
            LibraryStore(),
            account,
            preferences,
            playback ?: WithoutVlc,
            // Sharing on the desktop copies the link, ready to paste anywhere.
            share = { text -> Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) },
            // Signing in goes through a browser on the computer, on a profile only the app uses.
            signInPage = { onSignedIn, onCancel -> DesktopSignIn(onSignedIn, onCancel) },
        )
    }
    // Signed out, the sign-in window's profile goes too: it holds the Google session itself.
    DisposableEffect(account) {
        val watching = account.watch { now -> if (now == null) SignInWindow.forget() }
        onDispose { watching.close() }
    }
    val navigator = remember { Navigator() }
    // A computer's window, laid out as the service's site; narrowed to a phone's width, it becomes the phone app.
    // It opens filling the screen, as a browser with the service's site would.
    val window = rememberWindowState(placement = WindowPlacement.Maximized, width = 1280.dp, height = 800.dp)
    // The player in full screen fills the whole screen, as a video player on a computer does; leaving it gives
    // the window back as it was, filling the screen still if it did, rather than shrinking it.
    val fullscreen = navigator.player.fullscreen
    var before by remember { mutableStateOf(WindowPlacement.Maximized) }
    LaunchedEffect(fullscreen) {
        if (fullscreen) {
            if (window.placement != WindowPlacement.Fullscreen) before = window.placement
            window.placement = WindowPlacement.Fullscreen
        } else if (window.placement == WindowPlacement.Fullscreen) {
            window.placement = before
        }
    }
    Window(
        onCloseRequest = {
            playback?.close()
            engine.close()
            exitApplication()
        },
        title = "Blazix",
        icon = remember { mark() },
        state = window,
        onKeyEvent = { event -> event.type == KeyEventType.KeyDown && keys(event.key, navigator, services.playback) },
    ) {
        val look by appearance.appearance.collectAsState()
        BlazixTheme(appearance = look, systemIsDark = isSystemInDarkTheme()) {
            BlazixApp(services, navigator)
        }
    }
}

/**
 * The keys a video player answers on a computer, as the service's site has them: Space or K plays and pauses,
 * the arrows jump five seconds and J and L ten, F goes full screen, T to theater mode and back, M mutes; Escape
 * leaves full screen, or steps back. A key typed into a search box never reaches here.
 */
private fun keys(key: Key, navigator: Navigator, playback: Playback): Boolean {
    val sheet = navigator.player
    if (key == Key.Escape) {
        if (sheet.fullscreen) sheet.fullscreen = false else navigator.back()
        return true
    }
    if (sheet.video == null) return false
    val now = playback.state.value
    when (key) {
        Key.Spacebar, Key.K -> playback.toggle()
        Key.DirectionLeft -> playback.seekTo(now.positionMs - SMALL_JUMP_MS)
        Key.DirectionRight -> playback.seekTo(now.positionMs + SMALL_JUMP_MS)
        Key.J -> playback.seekTo(now.positionMs - BIG_JUMP_MS)
        Key.L -> playback.seekTo(now.positionMs + BIG_JUMP_MS)
        Key.F -> sheet.fullscreen = !sheet.fullscreen
        Key.T -> if (!sheet.fullscreen) sheet.theater = !sheet.theater
        Key.M -> playback.setMuted(!now.muted)
        else -> return false
    }
    return true
}

private const val SMALL_JUMP_MS = 5_000L
private const val BIG_JUMP_MS = 10_000L

/** The flame and play, for the title bar, the task bar and the window switcher. */
private fun mark(): Painter? =
    Thread.currentThread().contextClassLoader?.getResourceAsStream("icons/blazix.png")
        ?.use { BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }

/** The player when VLC isn't on the computer: everything else works, and the player says how to get VLC. */
private object WithoutVlc : Playback by NoPlayback {
    private val missing = MutableStateFlow(PlayerState(problem = "Blazix plays videos through VLC. Install VLC, then open Blazix again."))
    override val state: StateFlow<PlayerState> = missing

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        missing.value = missing.value.copy(id = id)
    }

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        Box(modifier, contentAlignment = Alignment.Center) { Text(missing.value.problem.orEmpty(), textAlign = TextAlign.Center) }
    }
}
