package com.blazify.video.desktop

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
import com.blazify.video.ui.theme.BlazixTheme
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import org.jetbrains.skia.Image

/**
 * Blazix for Windows and Linux: the same screens as the phones, on the same
 * engine, in a window. Escape steps back. Playing videos on the desktop comes
 * in a later step; until then the player says so.
 */
fun main() = application {
    val account = remember { AccountStore() }
    val engine = remember { Engine(account) }
    val appearance = remember { AppearanceStore() }
    val services = remember {
        Services(
            engine,
            appearance,
            LibraryStore(),
            account,
            PreferencesStore(),
            NoPlayback,
            // Sharing on the desktop copies the link, ready to paste anywhere.
            share = { text -> Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) },
        )
    }
    val navigator = remember { Navigator() }
    Window(
        onCloseRequest = {
            engine.close()
            exitApplication()
        },
        title = "Blazix",
        icon = remember { mark() },
        state = rememberWindowState(width = 480.dp, height = 900.dp),
        onKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) navigator.back() else false
        },
    ) {
        val look by appearance.appearance.collectAsState()
        BlazixTheme(appearance = look, systemIsDark = isSystemInDarkTheme()) {
            BlazixApp(services, navigator)
        }
    }
}

/** The flame and play, for the title bar, the task bar and the window switcher. */
private fun mark(): Painter? =
    Thread.currentThread().contextClassLoader?.getResourceAsStream("icons/blazix.png")
        ?.use { BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }
