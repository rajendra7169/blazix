package com.blazify.video

import android.app.Application
import com.blazify.video.core.Engine
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.DataUsageStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.core.video.PlaybackWish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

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

    /** What videos fetched over mobile data this month, for the data budget. */
    val dataUsage by lazy { DataUsageStore { java.time.YearMonth.now().toString() } }

    /** Downloads, in the app's own folder, at what this device plays and the download settings ask for. */
    val downloads by lazy {
        engine.downloads(java.io.File(filesDir, "downloads").path) {
            PlaybackWish(videoCodecs = deviceVideoCodecs(), decodeLimits = deviceDecodeLimits())
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Downloads keep going with the app closed, with their progress in a notification.
        DownloadService.follow(this)
        // The look for new videos is made sure of, as stopping the app from the system's settings cancels it.
        MainScope().launch(Dispatchers.Default) { if (preferences.current.uploadAlerts) UploadAlerts.schedule(this@BlazixApplication, true) }
    }
}

/** The app's long-lived parts, from any Android component. */
val android.content.Context.app: BlazixApplication get() = applicationContext as BlazixApplication
