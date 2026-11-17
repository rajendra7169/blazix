package com.blazify.video.core.settings

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens to a playing video when the person leaves the app. */
enum class LeaveAction {
    /** A small player floating over other apps, with controls, that can be dragged anywhere. */
    Popup,

    /** The system's picture-in-picture window. */
    PictureInPicture,

    /** The sound keeps playing, with controls on the lock screen. */
    Background,

    /** It pauses. */
    Pause,
}

/** The highest quality to play or download. Auto is the best this device plays smoothly. */
enum class Quality(val maxHeight: Int?) {
    // Kept as "Auto" in saved settings; named in full because "auto" is a reserved word for the iPhone app's side.
    @SerialName("Auto")
    Automatic(null),
    P2160(2160),
    P1440(1440),
    P1080(1080),
    P720(720),
    P480(480),
    P360(360),
    ;

    val label: String get() = maxHeight?.let { "${it}p" } ?: "Auto"
}

/** How the player looks when it is put away inside the app. */
enum class MiniPlayer {
    /** A small video window that can be moved anywhere and snaps to a corner. */
    Floating,

    /** A bar with the video's picture, title and buttons, sitting above the tabs. */
    Docked,
}

/** Every choice in Settings, apart from how the app looks, which lives in Look & Feel. */
@Serializable
data class Preferences(
    // Playing
    val autoplay: Boolean = true,
    val qualityOnWifi: Quality = Quality.Automatic,
    val qualityOnMobile: Quality = Quality.P720,
    val speed: Float = 1f,
    val captions: Boolean = false,
    val resume: Boolean = true,
    val seekSeconds: Int = 10,
    val onLeave: LeaveAction = LeaveAction.Popup,
    /** How the player looks when put away inside the app. */
    val miniPlayer: MiniPlayer = MiniPlayer.Floating,
    /** Play videos in the language they were made in, not a dubbed track. */
    val originalAudio: Boolean = true,
    /** Bring videos mastered louder than the rest down to an even level. */
    val evenVolume: Boolean = true,
    // Feeds
    val shortsInFeeds: Boolean = true,
    val previews: Boolean = true,
    val previewsOnMobile: Boolean = false,
    /** Words and names whose videos, channels and playlists never show. */
    val blockedWords: List<String> = emptyList(),
    /** Leave out videos only a channel's paying members can watch. */
    val hideMembersOnly: Boolean = true,
    // Help from the community
    val skipSponsors: Boolean = true,
    val sponsorCategories: List<String> = listOf("sponsor", "selfpromo", "interaction"),
    val dislikes: Boolean = true,
    // Downloads
    val downloadQuality: Quality = Quality.Automatic,
    val downloadOnMobile: Boolean = false,
    // Privacy
    val pauseHistory: Boolean = false,
    val keepSearches: Boolean = true,
    // Wellbeing
    /** After this many minutes of watching, pause and suggest a break; 0 never does. */
    val breakMinutes: Int = 0,
    /** Leave videos already watched to the end out of feeds. */
    val hideWatched: Boolean = false,
    /** A short video that ends moves on to the next one, instead of playing again. */
    val shortsAutoAdvance: Boolean = false,
    /** The speed a held finger plays at. */
    val holdSpeed: Float = 2f,
    /** The language captions are shown in when a video has it, such as "en"; null takes the video's own. */
    val captionLanguage: String? = null,
    /** A notification when a channel followed on this device puts out a video, where the platform can. */
    val uploadAlerts: Boolean = false,
    /** With the battery low or the battery saver on, and not charging, videos play at 480p at most. */
    val saveBattery: Boolean = true,
    /** A month's mobile data for videos, in megabytes; quality steps down as it runs out. 0 sets none. */
    val dataBudgetMb: Int = 0,
    /** Nothing watched or searched is kept, and no positions are saved, while this is on. */
    val incognito: Boolean = false,
    /** Videos picked for the person and not yet watched are downloaded ahead, to watch with no connection. */
    val offlinePicks: Boolean = false,
    /** How many picked videos are kept ready. */
    val offlinePicksCount: Int = 10,
    /** The tallest picture picks are downloaded at, by its shorter side. */
    val offlinePicksHeight: Int = 480,
    /** Picks download only on Wi-Fi, not on mobile data. */
    val offlinePicksWifiOnly: Boolean = true,
    /**
     * Show the videos started and not finished at the top of Home; Library always shows them. Off unless
     * the person turns it on. Kept under a new name, so the on that every phone saved before is let go.
     */
    @SerialName("continueOnHome")
    val homeContinueWatching: Boolean = false,
    /** Offline shows its videos in a list, small pictures beside their words, instead of Home's cards. */
    val offlineList: Boolean = false,
    /** Next and previous on headphones, a watch or in the car jump by the double-tap jump instead of changing video. */
    val buttonsJump: Boolean = false,
    /** Leaving the app keeps the sound playing only while headphones, a car or a speaker are connected; otherwise it pauses. */
    val backgroundOnlyWithHeadphones: Boolean = false,
    /** Channels whose videos always start at their own speed, by channel id. */
    val channelSpeeds: Map<String, Float> = emptyMap(),
    /** The speed follows how fast people talk, read from the captions, between normal and twice as fast. */
    val autoSpeed: Boolean = false,
    /** Kinds of marked parts that offer a Skip button as they play, instead of being skipped by themselves. */
    val sponsorAsk: List<String> = emptyList(),
    /** Channels whose videos play straight through, with no marked parts skipped, by channel id. */
    val sponsorOffChannels: List<String> = emptyList(),
    /** Titles and pictures other viewers gave videos in place of clickbait, from the open DeArrow project. */
    val dearrow: Boolean = false,
    /** Titles written in capitals shown normally, keeping well-known initials. */
    val calmTitles: Boolean = false,
    /** Silent stretches, pauses and gaps between words go by quicker, as podcast players do. */
    val skipSilence: Boolean = false,
    /** No view, like or subscriber counts anywhere, so a video is judged on itself. */
    val hideCounts: Boolean = false,
    /** No comments under videos. */
    val hideComments: Boolean = false,
    /** No list of videos to watch next under a video; autoplay still goes on to one. */
    val hideUpNext: Boolean = false,
    /** How video pictures show: "normal", "frame" (a frame from the middle of the video), "blur" or "hidden". */
    val thumbnails: String = "normal",
    /** The tab the app opens on: Home, Shorts, Explore, Offline or Library, by name. */
    val startTab: String = "Home",
    /** Minutes of short videos a day before they pause and ask; 0 has no limit. */
    val shortsLimitMinutes: Int = 0,
    /** The hour of the evening, 0 to 23, from which watching pauses once to say it's bedtime; -1 never does. */
    val bedtime: Int = -1,
    /** Opening the app asks for the phone's own lock: face, fingerprint or passcode. */
    val appLock: Boolean = false,
    /** Minutes the app can be away before it asks again; 0 asks every time. */
    val lockAfter: Int = 0,
    /** The voice's pitch rises and falls with the speed, like a record, instead of staying natural. */
    val pitchFollowsSpeed: Boolean = false,
    /** Semitones the sound is moved up or down, from -6 to 6, where the platform can. */
    val pitchSemitones: Int = 0,
    /** The hour, 0 to 23, from which new video alerts wait, to come together once quiet hours end; -1 never waits. */
    val quietFrom: Int = -1,
    /** The hour, 0 to 23, quiet hours end at. */
    val quietTo: Int = QuietHours.TO,
    /** How many days apart everything is backed up by itself: 1 every day, 7 every week, 0 never. */
    val autoBackupDays: Int = 0,
    /** Titles shown as their makers wrote them, where the service shows them translated and the original is known. */
    val originalTitles: Boolean = false,
    /** Marked parts shorter than this many seconds play through, neither skipped nor offered; 0 skips them all. */
    val sponsorMinSeconds: Int = 0,
    /** The name others in a watch-together room see; empty asks for one the first time. */
    val togetherName: String = "",
    /** Plays the service's HDR versions where this phone's screen shows them and its decoder handles them. */
    val hdrVideo: Boolean = true,
    /** Shorts picked for the person and not yet watched are downloaded ahead too, at the quality and on the network picks use. */
    val offlineShortPicks: Boolean = false,
    /** How many picked Shorts are kept ready. */
    val offlineShortPicksCount: Int = 20,
) {
    /** Whether Offline picks of either kind are on, so their regular refresh runs. */
    val anyOfflinePicks: Boolean get() = offlinePicks || offlineShortPicks

    /** Whether what is watched, and where it was left, is kept now. */
    val keepsHistory: Boolean get() = !pauseHistory && !incognito

    /** Whether what is searched for is kept now. */
    val keepsSearches: Boolean get() = keepSearches && !incognito
}

/** Keeps the person's settings, shared by every platform. */
class PreferencesStore(settings: Settings) {

    /** A store in the platform's own settings storage. */
    constructor() : this(appSettings())

    private val kept = Kept(settings, "preferences", Preferences.serializer()) { Preferences() }

    /** The settings as a flow, for platforms that collect flows. */
    val preferences: StateFlow<Preferences> = kept.flow

    val current: Preferences get() = kept.value

    fun update(change: (Preferences) -> Preferences) = kept.change(change)

    /** Calls [onChange] now and after every change, until the returned handle is closed. For the iPhone app. */
    fun watch(onChange: (Preferences) -> Unit): AutoCloseable = kept.watch(onChange)
}
