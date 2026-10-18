package com.blazify.video

import android.app.Application
import com.blazify.video.core.Engine
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.PreferencesStore

/**
 * What lives as long as the app does, not just a screen: the engine, the
 * stores, and the one player, so a video keeps playing in the background, in
 * the popup player and on the lock screen after the screen is gone.
 */
class BlazixApplication : Application() {
    val account by lazy { AccountStore() }
    val engine by lazy { Engine(account) }
    val appearance by lazy { AppearanceStore() }
    val library by lazy { LibraryStore() }
    val preferences by lazy { PreferencesStore() }
    val playback by lazy { ExoPlayback(this, engine, preferences) }
}

/** The app's long-lived parts, from any Android component. */
val android.content.Context.app: BlazixApplication get() = applicationContext as BlazixApplication
