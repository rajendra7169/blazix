package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.blazify.video.core.Engine
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.ui.play.Playback

/** What every screen needs from the platform: the engine, the stores and the player. */
class Services(
    val engine: Engine,
    val appearance: AppearanceStore,
    val library: LibraryStore,
    val playback: Playback,
    /** True where the system offers wallpaper colours (Android 12 and later). */
    val wallpaperAvailable: Boolean = false,
)

val LocalServices = staticCompositionLocalOf<Services> { error("BlazixApp provides the services") }

/** The services, from inside any screen. */
val services: Services @Composable get() = LocalServices.current

/** The library, redrawing whatever reads it when it changes. */
@Composable
fun rememberLibrary(): LibraryState {
    val library by services.library.library.collectAsState()
    return library
}
