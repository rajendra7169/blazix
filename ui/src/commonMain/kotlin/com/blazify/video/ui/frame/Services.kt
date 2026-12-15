package com.blazify.video.ui.frame

import com.blazify.video.core.music.SongAnswer
import androidx.compose.ui.graphics.vector.ImageVector
import com.blazify.video.core.together.WatchTogether
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import com.blazify.video.core.Engine
import com.blazify.video.core.account.Account
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.cast.Casting
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.download.Downloads
import com.blazify.video.core.library.Inbox
import com.blazify.video.core.library.InboxAlert
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.library.Reminder
import com.blazify.video.core.library.ReminderStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.DataUsageStore
import com.blazify.video.core.settings.Preferences
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.ui.play.Playback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.blazify.video.ui.play.SponsorSkip
import com.blazify.video.ui.play.PlayingNotes
import com.blazify.video.ui.play.AutoSpeedRunner

/** What every screen needs from the platform: the engine, the stores and the player. */
@Stable
class Services(
    val engine: Engine,
    val appearance: AppearanceStore,
    val library: LibraryStore,
    val account: AccountStore,
    val preferences: PreferencesStore,
    val playback: Playback,
    /** Skips marked parts as the player plays; kept with the player, so it outlives the screen. */
    val sponsors: SponsorSkip? = null,
    /** Notes where the open video is and tells the account what plays; kept with the player too. */
    val notes: PlayingNotes? = null,
    /** Sets the speed from the captions while auto speed is on; kept with the player too. */
    val autoSpeed: AutoSpeedRunner? = null,
    /** True where the system offers wallpaper colours (Android 12 and later). */
    val wallpaperAvailable: Boolean = false,
    /**
     * The service's own sign-in page, where the platform can show one. It
     * hands back the cookies the page left once the person has signed in.
     */
    val signInPage: (@Composable (onSignedIn: (cookies: String) -> Unit, onCancel: () -> Unit) -> Unit)? = null,
    /** Forgets the sign-in page's own cookies when the person signs out. */
    val forgetSignIn: () -> Unit = {},
    /** Offers [text] to other apps, through the system's share sheet. */
    val share: (text: String) -> Unit = {},
    /** Keeps the frame the video shows now in the phone's photos, named after [title]; null where it can't. */
    val saveFrame: ((title: String?) -> Unit)? = null,
    /** Saves a finished download as a copy in the phone's own videos or music, to play or send anywhere; null where it can't. */
    val saveToPhone: ((id: String) -> Unit)? = null,
    /** Turns the device sideways and hides the system bars for full screen, or back. */
    val fullscreen: (on: Boolean) -> Unit = {},
    /** Whether the popup player may show over other apps; null where there is no popup player. */
    val popupAllowed: (() -> Boolean)? = null,
    /** Takes the person to where they allow the popup player. */
    val allowPopup: () -> Unit = {},
    /** True on a network that may cost money, such as mobile data. */
    val meteredNetwork: () -> Boolean = { false },
    /** Whether the device can reach the internet now, as it changes; always true where the platform doesn't say. */
    val connected: StateFlow<Boolean> = MutableStateFlow(true),
    /** Whether the app is on screen now, as the person leaves it and comes back; always true where the platform doesn't say. */
    val showing: StateFlow<Boolean> = MutableStateFlow(true),
    /** Starts or stops Offline picks keeping themselves fresh, starting with a refresh now; null where the platform can't. */
    val offlinePicks: ((on: Boolean) -> Unit)? = null,
    /** Lets go of watched picks and picks new ones now. */
    val refreshPicks: (() -> Unit)? = null,
    /** Playing to TVs and speakers, where the platform can find them; null where it can't. */
    val casting: Casting? = null,
    /** What the platform says about the app and the device, for the problem report: version, model, system, screen, storage. */
    val deviceAbout: () -> Map<String, String> = { emptyMap() },
    /** Looks again for TVs and speakers on the network, as when the cast list opens. */
    val searchCast: (() -> Unit)? = null,
    /** Opens the system's choice of where the sound plays: speakers, headphones or a TV; null where there is none. */
    val outputPicker: (() -> Unit)? = null,
    /** What videos fetched over mobile data this month, where the platform counts it, for the data budget. */
    val dataUsage: DataUsageStore? = null,
    /** Downloads to watch offline, where the platform keeps them. */
    val downloads: Downloads? = null,
    /** Listens for spoken words and hands back what was said, where the platform can. */
    val listen: ((onHeard: (String) -> Unit) -> Unit)? = null,
    /** Listens through the microphone for the song playing nearby and names it, where the platform can; null where it can't. */
    val identifySong: (suspend () -> SongAnswer)? = null,
    /** Changes the screen's brightness by a fraction and gives back the new level, 0 to 1, where the platform allows it. */
    val brightness: ((change: Float) -> Float)? = null,
    /** Changes the volume by a fraction and gives back the new level, 0 to 1, where the platform allows it. */
    val volume: ((change: Float) -> Float)? = null,
    /** Takes the person to where the system lets links to the service open in this app, where it asks for that. */
    val linkSettings: (() -> Unit)? = null,
    /** Told where the video rests in the window whenever that changes, so a picture-in-picture window can grow out of it. */
    val pictureMoved: ((Rect) -> Unit)? = null,
    /**
     * Starts or stops looking for new videos from the channels followed on this device, asking
     * to show notifications where the system needs that; null where the platform can't.
     */
    val uploadAlerts: ((on: Boolean) -> Unit)? = null,
    /** Lets the person pick a file and hands back its text, or null when none was picked; null where the platform can't. */
    val openFile: ((onRead: (String?) -> Unit) -> Unit)? = null,
    /** Saves [text] as a file the person names and places, starting from [name], and says whether it was saved. */
    val saveFile: ((name: String, text: String, onDone: (Boolean) -> Unit) -> Unit)? = null,
    /** The app's icon on the home screen, where the platform lets it change; null where it can't. */
    val appIcon: AppIcon? = null,
    /** Asks for the phone's own lock, face, fingerprint or passcode, and says whether it was passed; null where it can't. */
    val unlock: ((onDone: (Boolean) -> Unit) -> Unit)? = null,
    /** Whether the phone has a lock of its own to ask for. */
    val canLock: () -> Boolean = { false },
    /** Hands [url], a video's picture and sound, to another player app the person picks, titled [title]; null where it can't. */
    val openElsewhere: ((url: String, title: String?) -> Unit)? = null,
    /** On a computer: whether the video can go into a small window of its own, over every other window. */
    val canPopOut: Boolean = false,
    /** Says a few words over the app for a moment, such as a playlist made, wherever the person is by then. */
    val say: (words: String) -> Unit = {},
    /** Backing up everything by itself, every day or every week, where the platform can; null where it can't. */
    val autoBackup: AutoBackup? = null,
    /**
     * The premieres and live broadcasts the person asked to be told about, which the platform sets an
     * alarm for, each telling them when it starts; null where the platform can't tell them.
     */
    val reminders: ReminderStore? = null,
    /**
     * The bell on Home: every new video alert the platform posted, kept to read again, and the count of the
     * signed-in account's unseen notifications on the service; null where the platform keeps none.
     */
    val inbox: Inbox? = null,
    /** Asks to show notifications, where the system needs that, as when a reminder is set. */
    val askToNotify: () -> Unit = {},
    /** Watching together with others in a room; kept with the app, so a room outlives the screens. Null where it can't. */
    val together: WatchTogether? = null,
    /** Settings only a computer has, such as starting with it, shown together under This computer. */
    val computerSettings: List<ComputerSetting> = emptyList(),
    /** Newer versions, fetched and installed by the app itself, where the platform can; null where it can't. */
    val updates: AppUpdates? = null,
    /** Asking for a star on GitHub now and then, where the platform keeps count of the asks; null where it never asks. */
    val starPrompt: StarAsk? = null,
)

/** A setting only a computer has, shown under This computer in Settings. */
sealed interface ComputerSetting

/** Turned on and off. */
class ComputerToggle(val title: String, val help: String, val icon: ImageVector, val on: StateFlow<Boolean>, val set: (Boolean) -> Unit) : ComputerSetting

/**
 * Typed, such as an address: [empty] shows while it is blank, [hint] in the empty field, and [set] says what's
 * wrong with what was typed, or null once it's kept.
 */
class ComputerText(
    val title: String,
    val help: String,
    val icon: ImageVector,
    val hint: String,
    val empty: String,
    val value: StateFlow<String>,
    val set: (String) -> String?,
) : ComputerSetting

/** Backing up everything by itself into a folder the person picked, every day or every week. */
interface AutoBackup {
    /** What its row says under it: when it last backed up and where, or that the folder can't be reached. */
    val status: StateFlow<String>

    /** Backs up every [days] days, 0 never; with no folder that can be reached, the person picks one first, and a backup is made at once. */
    fun every(days: Int)

    /** Lets the person pick another folder for the backups, and backs up into it at once. */
    fun pickFolder()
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

/**
 * One part of the library, worked out by [part], redrawing whatever reads it only when that part changes: the
 * library changes every few seconds while a video plays, as where it is gets noted, and a screen that read all of
 * it was built again each time. Give as [keys] whatever [part] uses besides the library, such as a video's id.
 */
@Composable
fun <T> rememberLibraryPart(vararg keys: Any?, part: (LibraryState) -> T): State<T> {
    val library = services.library.library.collectAsState()
    return remember(*keys) { derivedStateOf { part(library.value) } }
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

/** Whether the device is online now, redrawn as that changes. */
@Composable
fun rememberConnected(): Boolean {
    val connected by services.connected.collectAsState()
    return connected
}

/** The reminders set on this device, soonest first, redrawing whatever reads them when they change. */
@Composable
fun rememberReminders(): List<Reminder> {
    val store = services.reminders ?: return emptyList()
    val reminders by store.reminders.collectAsState()
    return reminders
}

/** The downloads, redrawing whatever reads them when they change. */
@Composable
fun rememberDownloads(): List<DownloadItem> {
    val downloads = services.downloads ?: return emptyList()
    val items by downloads.items.collectAsState()
    return items
}

/** The new video alerts kept for the bell, newest first, redrawing whatever reads them when they change. */
@Composable
fun rememberInboxAlerts(): List<InboxAlert> {
    val inbox = services.inbox ?: return emptyList()
    val alerts by inbox.alerts.collectAsState()
    return alerts
}

/** What the bell on Home counts: alerts not yet read, and while signed in the account's notifications new since last looked at. */
@Composable
fun rememberBellCount(): Int {
    val inbox = services.inbox ?: return 0
    val alerts by inbox.alerts.collectAsState()
    val unseen by inbox.serviceUnseen.collectAsState()
    val signedIn = rememberAccount() != null
    return alerts.count { !it.read } + if (signedIn) unseen else 0
}
