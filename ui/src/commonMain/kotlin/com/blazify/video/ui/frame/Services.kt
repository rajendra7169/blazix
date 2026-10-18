package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.blazify.video.core.Engine
import com.blazify.video.core.browse.Item
import com.blazify.video.core.account.Account
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.Preferences
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.ui.play.Playback

/** What every screen needs from the platform: the engine, the stores and the player. */
@Stable
class Services(
    val engine: Engine,
    val appearance: AppearanceStore,
    val library: LibraryStore,
    val account: AccountStore,
    val preferences: PreferencesStore,
    val playback: Playback,
    /** True where the system offers wallpaper colours (Android 12 and later). */
    val wallpaperAvailable: Boolean = false,
    /**
     * The service's own sign-in page, where the platform can show one. It
     * hands back the cookies the page left once the person has signed in.
     */
    val signInPage: (@Composable (onSignedIn: (cookies: String) -> Unit, onCancel: () -> Unit) -> Unit)? = null,
    /** Forgets the sign-in page's own cookies when the person signs out. */
    val forgetSignIn: () -> Unit = {},
) {
    /** The video opened last, which keeps playing in the mini player after its page is left. */
    var watching: Item.Video? by mutableStateOf(null)
}

val LocalServices = staticCompositionLocalOf<Services> { error("BlazixApp provides the services") }

/** The services, from inside any screen. */
val services: Services @Composable get() = LocalServices.current

/** The library, redrawing whatever reads it when it changes. */
@Composable
fun rememberLibrary(): LibraryState {
    val library by services.library.library.collectAsState()
    return library
}

/** The signed-in account, or null, redrawing whatever reads it when it changes. */
@Composable
fun rememberAccount(): Account? {
    val account by services.account.account.collectAsState()
    return account
}

/** The settings, redrawing whatever reads them when they change. */
@Composable
fun rememberPreferences(): Preferences {
    val preferences by services.preferences.preferences.collectAsState()
    return preferences
}
