package com.blazify.video

import com.blazify.video.core.together.WatchTogether
import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.blazify.video.core.Engine
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.Inbox
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.library.ReminderStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.settings.DataUsageStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.ui.play.CastPlayback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.blazify.video.core.settings.SecretStorage
import com.blazify.video.ui.play.SponsorSkip
import com.blazify.video.ui.play.PlayingNotes
import com.blazify.video.ui.play.AutoSpeedRunner

/**
 * What lives as long as the app does, not just a screen: the engine, the
 * stores, and the one player, so a video keeps playing in the background, in
 * the popup player and on the lock screen after the screen is gone.
 */
class BlazixApplication : Application() {
    val account by lazy { AccountStore() }
    val engine by lazy { Engine(account).also { it.originalTitles.follow(preferences) } }
    val appearance by lazy { AppearanceStore() }

    /** Watching together, kept with the app so a room outlives the screens. */
    val together by lazy { WatchTogether() }

    /** The home screen icon's look, chosen in Look & feel and put on when the app is left. */
    val appIcons by lazy { AppIcons(this) }
    val library by lazy { LibraryStore() }

    /** The premieres and live broadcasts the person asked to be told about, each with its alarm. */
    val reminders by lazy { ReminderStore() }

    /** The bell on Home: every new video alert posted, kept to read again, and the account's unseen notification count. */
    val inbox by lazy { Inbox() }
    val preferences by lazy { PreferencesStore() }
    val playback by lazy { ExoPlayback(this, engine, preferences) }

    /** Playing to TVs and speakers, and finding them on the Wi-Fi. */
    val casting by lazy { engine.casting(CastFinder.remoteName(this), AndroidCastSockets) }
    val castFinder by lazy { CastFinder(this, casting) }

    /** The player the video's page uses: the phone's own, or a TV or speaker while one is connected. */
    val pagePlayback by lazy { CastPlayback(playback, casting, MainScope(), autoplay = { preferences.current.autoplay }) }

    /** Skips marked parts as videos play, for as long as the app plays, whether its window is open or not. */
    val sponsors by lazy { SponsorSkip(engine.community, pagePlayback, preferences.preferences, MainScope()) }

    /** Notes where the open video is and tells the account what plays, whether the app's window is open or not. */
    val notes by lazy { PlayingNotes(engine, pagePlayback, library, preferences, MainScope()) }

    /** Plays the open video at the speed its captions call for, while auto speed is on. */
    val autoSpeed by lazy { AutoSpeedRunner(engine.captions, pagePlayback, preferences, MainScope()) }

    /** Whether the phone can reach the internet now, followed as networks come and go. */
    val connected: StateFlow<Boolean> by lazy {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        fun online(): Boolean = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)?.let {
            it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } == true
        val state = MutableStateFlow(online())
        connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                state.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            override fun onLost(network: Network) {
                // Asked as the network goes, the system can still name it as the one in use, which left the app
                // thinking it was online with Wi-Fi turned off: the network lost never counts.
                state.value = connectivity.activeNetwork?.takeIf { it != network } != null && online()
            }
        })
        state
    }

    /**
     * Whether the network in use may cost money, as mobile data, followed as networks come and go, so asking is a
     * glance rather than a question to the system each time a screen is drawn.
     */
    val metered: StateFlow<Boolean> by lazy {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val state = MutableStateFlow(connectivity?.isActiveNetworkMetered ?: false)
        connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            // Asked of the system only as the network changes, the same question as before.
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                state.value = connectivity.isActiveNetworkMetered
            }

            override fun onLost(network: Network) {
                state.value = connectivity.isActiveNetworkMetered
            }
        })
        state
    }

    /** Newer versions of Blazix, looked for once a day and installed when the person says so; null in a build without the updater. */
    val updater: AppUpdater? by lazy { if (BuildConfig.UPDATER) AppUpdater(this) else null }

    /** Asking for a star on GitHub now and then. */
    val starPrompt: StarPrompt by lazy { StarPrompt(this) }

    /** What videos fetched over mobile data this month, for the data budget. */
    val dataUsage by lazy { DataUsageStore { java.time.YearMonth.now().toString() } }

    /** Downloads, in the app's own folder, at what this device plays and the download settings ask for. */
    val downloads by lazy {
        engine.downloads(java.io.File(filesDir, "downloads").path) {
            PlaybackWish(videoCodecs = deviceVideoCodecs(), decodeLimits = deviceDecodeLimits())
        }.also { downloads ->
            // Offline picks wait for Wi-Fi when the person wants that, and carry on as the network changes.
            downloads.mayFetch = { item -> OfflinePicksWork.mayFetch(this, item.picked) }
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = downloads.nudge()
            })
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Secret storage first, before anything reads the sign-in.
        SecretStorage.use(this)
        // Everything that goes wrong is noted from here on, for Settings, Report a problem.
        Diagnostics.keepIn(filesDir.path, "Blazix ${versionName()} on Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        val main = Handler(Looper.getMainLooper())
        // Only while the app is in front: started by the system for a job, as looking for new videos, the
        // screen isn't asked after every second. The window coming to the front says so, the first time too.
        Diagnostics.startsUnseen()
        Diagnostics.watchFreezes { main.post(it) }
        // A test build also writes each note to the system log, for phones that keep the app's files closed.
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            MainScope().launch {
                var after = System.currentTimeMillis()
                Diagnostics.entries.collect { notes ->
                    notes.filter { it.atMs >= after }.forEach { android.util.Log.i("Blazix", "${it.level} ${it.area}: ${it.text}") }
                    notes.lastOrNull()?.let { after = it.atMs + 1 }
                }
            }
        }
        // Downloads keep going with the app closed, with their progress in a notification.
        DownloadService.follow(this)
        // The home screen widgets follow the video to continue: another one, or none left.
        MainScope().launch {
            library.library.map { state -> state.unfinished.firstOrNull { it.title.isNotBlank() }?.id }.distinctUntilChanged().drop(1).collect {
                HomeWidgets.refresh(this@BlazixApplication)
            }
        }
        // Every reminder has its alarm, set again as the app starts, after the phone restarts as well.
        ReminderAlarms.follow(this)
        // The look for new videos is made sure of, as stopping the app from the system's settings cancels it.
        MainScope().launch(Dispatchers.Default) {
            // The app keeps an icon in the launcher, should the one chosen before an update be gone from it. The
            // update itself starts the app, for its reminders, so this runs before the person looks for it.
            runCatching { appIcons.keepOneOn() }.onFailure { Diagnostics.warn("look", "the app's icon couldn't be checked: ${it.message}") }
            if (preferences.current.uploadAlerts) UploadAlerts.schedule(this@BlazixApplication, true)
            if (preferences.current.anyOfflinePicks) OfflinePicksWork.schedule(this@BlazixApplication, true, again = false)
            if (preferences.current.autoBackupDays > 0) AutoBackupWork.schedule(this@BlazixApplication, true)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Only when the system is about to end apps for memory, not the usual trim on leaving the screen.
        @Suppress("DEPRECATION")
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE) Diagnostics.warn("app", "the phone is short of memory (level $level)")
    }

    /** This build's version code, for the problem report. */
    fun versionCode(): Long = runCatching { packageManager.getPackageInfo(packageName, 0).longVersionCode }.getOrDefault(0L)

    /** This build's version name, for the problem report. */
    fun versionName(): String = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
}

/** The app's long-lived parts, from any Android component. */
val android.content.Context.app: BlazixApplication get() = applicationContext as BlazixApplication
