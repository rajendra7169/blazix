package com.blazify.video.ui.screens

import com.blazify.video.ui.blocks.SideRow
import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.ReportAbout
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.browse.SkipKind
import com.blazify.video.core.library.AutoBackups
import com.blazify.video.core.library.Backups
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.net.Trouble
import com.blazify.video.core.settings.LeaveAction
import com.blazify.video.core.settings.MiniPlayer
import com.blazify.video.core.settings.Preferences
import com.blazify.video.core.settings.Quality
import com.blazify.video.core.settings.QuietHours
import androidx.compose.foundation.lazy.rememberLazyListState
import com.blazify.video.ui.blocks.Chip
import com.blazify.video.ui.blocks.Choice
import com.blazify.video.ui.blocks.ChoiceCards
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.NameDialog
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.SectionHeader
import com.blazify.video.ui.blocks.SettingIcon
import com.blazify.video.ui.blocks.ToggleRow
import com.blazify.video.ui.blocks.offScreen
import com.blazify.video.ui.frame.ComputerText
import com.blazify.video.ui.frame.ComputerToggle
import com.blazify.video.ui.frame.hourText
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.blocks.UpdatePrompt
import com.blazify.video.ui.blocks.updateHelp
import com.blazify.video.ui.frame.rememberKept
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.play.speedLabel
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.blazify.video.ui.frame.rememberAccount
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.painterResource
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.developer_photo
import com.blazify.video.ui.blocks.DeveloperApps

/** A choice with several answers, picked in a sheet. */
private class Picker<T>(val title: String, val options: List<Choice<T>>, val selected: T, val onPick: (T) -> Unit)

/**
 * Every setting, grouped by what it is about, each row saying what it does
 * and showing its current value. Changes are kept at once.
 */
@Composable
fun SettingsScreen(navigator: Navigator, section: String? = null) {
    val services = services
    val prefs = rememberPreferences()
    val list = rememberKept("list") { LazyListState() }
    var picker by remember { mutableStateOf<Picker<*>?>(null) }
    var reporting by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf<String?>(null) }
    var blocking by remember { mutableStateOf(false) }
    // What happened to the last backup, restore or import, said under Your data.
    var note by remember { mutableStateOf<String?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf<ComputerText?>(null) }
    var skipping by remember { mutableStateOf(false) }
    var unhiding by remember { mutableStateOf(false) }
    var quieting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    fun update(change: (Preferences) -> Preferences) = services.preferences.update(change)
    // A setting found by searching opens the page it is on.
    fun goTo(entry: SettingEntry) {
        query = ""
        if (entry.section in PAGES) navigator.open(Screen.SettingsPage(entry.section))
    }
    val account = rememberAccount()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(section?.let { SECTION_TITLES[it] } ?: "Settings", { navigator.back() })
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The first page: search over every setting, then a row for each page, under headings, as the
            // service's app lays its settings out, and the developer at the foot.
            if (section == null) item("search") { SearchSettings(query, { query = it }) }
            if (section == null && query.isBlank()) {
                item("watching") { SectionHeader("Watching") }
                item("watching-rows") {
                    Card {
                        PageRow(BlazixIcons.Play, "playing", "Quality, speed, captions and what leaving the app does", navigator)
                        PageRow(BlazixIcons.Home, "feeds", "Home, Shorts, previews, new video alerts and what's hidden", navigator)
                        PageRow(BlazixIcons.Offline, "downloads", "Download quality, mobile data and Offline picks", navigator)
                        PageRow(BlazixIcons.Shield, "community", "Skipping sponsors, dislike counts and clickbait-free titles", navigator)
                        PageRow(BlazixIcons.Eye, "focus", "Hide counts, comments and Up next", navigator)
                    }
                }
                item("you") { SectionHeader("You", Modifier.padding(top = 8.dp)) }
                item("you-rows") {
                    Card {
                        ValueRow(BlazixIcons.Person, "Account", null, help = account?.name ?: if (account != null) "Signed in" else "Not signed in") { navigator.open(Screen.Account) }
                        PageRow(BlazixIcons.Lock, "privacy", "History, searches and incognito", navigator)
                        PageRow(BlazixIcons.Timer, "wellbeing", "Time watched, breaks, bedtime and a limit for short videos", navigator)
                        PageRow(BlazixIcons.Save, "data", "Back up, restore and bring in subscriptions", navigator)
                    }
                }
                item("app") { SectionHeader("App", Modifier.padding(top = 8.dp)) }
                item("app-rows") {
                    Card {
                        ValueRow(BlazixIcons.Palette, "Look & feel", null, help = "Theme, colours, player, seek bar, layout and text") { navigator.open(Screen.LookAndFeel) }
                        services.linkSettings?.let { open -> ValueRow(BlazixIcons.Link, "Open video links here", null, help = "Let links from other apps play in Blazix", onClick = open) }
                    }
                }
                services.updates?.let { updates ->
                    item("about") { SectionHeader("About", Modifier.padding(top = 8.dp)) }
                    item("about-rows") { AboutRows(updates) }
                }
                if (services.computerSettings.isNotEmpty()) {
                    item("computer") { SectionHeader("This computer", Modifier.padding(top = 8.dp)) }
                    item("computer-rows") {
                        Card {
                            services.computerSettings.forEach { setting ->
                                when (setting) {
                                    is ComputerToggle -> {
                                        val on by setting.on.collectAsState()
                                        ToggleRow(setting.title, setting.help, on, setting.set, icon = setting.icon)
                                    }
                                    is ComputerText -> {
                                        val value by setting.value.collectAsState()
                                        ValueRow(setting.icon, setting.title, value.ifBlank { setting.empty }, help = setting.help) { typing = setting }
                                    }
                                }
                            }
                        }
                    }
                }
                item("developer") { SectionHeader("Know about the developer", Modifier.padding(top = 8.dp)) }
                item("developer-card") { DeveloperCard() }
                item("developer-apps") { DeveloperApps() }
                item("help") { SectionHeader("Help", Modifier.padding(top = 8.dp)) }
                item("help-rows") {
                    Card {
                        ValueRow(BlazixIcons.Info, "Report a bug", null, help = "Copy what went wrong, with the app, the phone and the recent log, to send when you want; nothing is ever sent by itself") {
                            reporting = true
                        }
                    }
                }
            }
            if (section == null && query.isNotBlank()) {
                val found = SETTINGS.filter { it.matches(query) && (it.title != CHECK_UPDATES || services.updates != null) }
                if (found.isEmpty()) {
                    item("found:none") { Text("No setting matches \u201c${query.trim()}\u201d.", style = Blazix.type.caption, modifier = Modifier.padding(4.dp)) }
                }
                items(found, key = { "found:" + it.section + ":" + it.title }) { entry ->
                    Column(
                        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).clickable { goTo(entry) }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(entry.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
                        Text(listOf(SECTION_TITLES.getValue(entry.section), entry.help).filter { it.isNotBlank() }.joinToString(" · "), style = Blazix.type.caption, maxLines = 2)
                    }
                }
            }
            if (section == "playing") item("playing-rows") {
                Card {
                    ToggleRow("Autoplay", "Play the next video when one ends", prefs.autoplay, { on -> update { it.copy(autoplay = on) } }, icon = BlazixIcons.Next)
                    ValueRow(BlazixIcons.Wifi, "Quality on Wi-Fi", prefs.qualityOnWifi.label) {
                        picker = Picker("Quality on Wi-Fi", QUALITIES, prefs.qualityOnWifi) { q -> update { it.copy(qualityOnWifi = q) } }
                    }
                    ValueRow(BlazixIcons.Signal, "Quality on mobile data", prefs.qualityOnMobile.label) {
                        picker = Picker("Quality on mobile data", QUALITIES, prefs.qualityOnMobile) { q -> update { it.copy(qualityOnMobile = q) } }
                    }
                    services.dataUsage?.let { usage ->
                        val month by usage.usage.collectAsState()
                        val used = sizeText(usage.thisMonth.takeIf { month.bytes >= 0 } ?: 0)
                        ValueRow(
                            BlazixIcons.Signal,
                            "Mobile data budget",
                            if (prefs.dataBudgetMb == 0) "Off" else "$used of ${budgetText(prefs.dataBudgetMb)}",
                            help = "Quality steps down as the month's mobile data runs out",
                        ) {
                            picker = Picker("Mobile data budget", BUDGETS, prefs.dataBudgetMb) { mb -> update { it.copy(dataBudgetMb = mb) } }
                        }
                    }
                    ToggleRow("HDR video", "Plays the service's HDR versions where this phone's screen can show them", prefs.hdrVideo, { on -> update { it.copy(hdrVideo = on) } }, icon = BlazixIcons.Sun)
                    ValueRow(BlazixIcons.Speed, "Speed", speedText(prefs.speed)) {
                        picker = Picker("Speed", SPEEDS.map { Choice(it, speedText(it), null) }, prefs.speed) { s -> update { it.copy(speed = s) } }
                    }
                    ToggleRow("Captions", "Show captions when a video has them", prefs.captions, { on -> update { it.copy(captions = on) } }, icon = BlazixIcons.Captions)
                    ToggleRow("Pick up where you left off", "Start videos you didn't finish from where you stopped", prefs.resume, { on -> update { it.copy(resume = on) } }, icon = BlazixIcons.Later)
                    ToggleRow("Original audio", "Play videos in the language they were made in, not a dubbed version", prefs.originalAudio, { on -> update { it.copy(originalAudio = on) } }, icon = BlazixIcons.Globe)
                    ToggleRow("Even volume", "Quieten videos mastered louder than the rest", prefs.evenVolume, { on -> update { it.copy(evenVolume = on) } }, icon = BlazixIcons.Volume)
                    ToggleRow("Skip silence", "Silent stretches and long pauses go by quicker, as in podcast players", prefs.skipSilence, { on -> update { it.copy(skipSilence = on) } }, icon = BlazixIcons.Skip)
                    ToggleRow("Save battery", "With the battery saver on and not charging, videos play at 720p at most", prefs.saveBattery, { on -> update { it.copy(saveBattery = on) } }, icon = BlazixIcons.Bolt)
                    ValueRow(BlazixIcons.Bolt, "Hold to speed up", speedText(prefs.holdSpeed)) {
                        picker = Picker("Hold to speed up", listOf(1.5f, 2f, 2.5f, 3f, 4f, 5f, 6f, 8f, 10f).map { Choice(it, speedText(it), null) }, prefs.holdSpeed) { s -> update { it.copy(holdSpeed = s) } }
                    }
                    ValueRow(BlazixIcons.Touch, "Double tap jumps", "${prefs.seekSeconds} seconds") {
                        picker = Picker("Double tap jumps", listOf(5, 10, 15, 30, 60).map { Choice(it, "$it seconds", null) }, prefs.seekSeconds) { s -> update { it.copy(seekSeconds = s) } }
                    }
                    ValueRow(BlazixIcons.PictureInPicture, "When you leave the app", LEAVE.first { it.value == prefs.onLeave }.title) {
                        picker = Picker("When you leave the app", LEAVE, prefs.onLeave) { a ->
                            update { it.copy(onLeave = a) }
                            if (a == LeaveAction.Popup && services.popupAllowed?.invoke() == false) services.allowPopup()
                        }
                    }
                    if (prefs.onLeave == LeaveAction.Background) {
                        ToggleRow(
                            "Only with headphones or a speaker",
                            "Without them, leaving the app pauses, so the sound never plays out loud by surprise",
                            prefs.backgroundOnlyWithHeadphones,
                            { on -> update { it.copy(backgroundOnlyWithHeadphones = on) } },
                            icon = BlazixIcons.Volume,
                        )
                    }
                    ToggleRow(
                        "Headphone buttons jump",
                        "Next and previous on headphones, a watch or in the car jump ${prefs.seekSeconds} seconds instead of changing video",
                        prefs.buttonsJump,
                        { on -> update { it.copy(buttonsJump = on) } },
                        icon = BlazixIcons.Touch,
                    )
                    ValueRow(BlazixIcons.ExitFullscreen, "Mini player", MINI_PLAYERS.first { it.value == prefs.miniPlayer }.title) {
                        picker = Picker("Mini player", MINI_PLAYERS, prefs.miniPlayer) { m -> update { it.copy(miniPlayer = m) } }
                    }
                    if (prefs.onLeave == LeaveAction.Popup && services.popupAllowed?.invoke() == false) {
                        ValueRow(BlazixIcons.PictureInPicture, "Allow the popup player", "Open") { services.allowPopup() }
                    }
                }
            }
            if (section == "feeds") item("feeds-rows") {
                Card {
                    ToggleRow("Continue watching on Home", "Show the videos you didn't finish at the top of Home. They're always in Library", prefs.homeContinueWatching, { on -> update { it.copy(homeContinueWatching = on) } }, icon = BlazixIcons.History)
                    ToggleRow("Shorts in feeds", "Mix short videos into Home. Off keeps them in the Shorts tab, and in a line of their own over search results", prefs.shortsInFeeds, { on -> update { it.copy(shortsInFeeds = on) } }, icon = BlazixIcons.Shorts)
                    ToggleRow("Previews", "Play a video silently in the feed when it stops scrolling", prefs.previews, { on -> update { it.copy(previews = on) } }, icon = BlazixIcons.Eye)
                    ToggleRow("Previews on mobile data", "Off saves data", prefs.previewsOnMobile, { on -> update { it.copy(previewsOnMobile = on) } }, icon = BlazixIcons.Signal)
                    ToggleRow("Hide members-only videos", "Leave out videos only a channel's paying members can watch", prefs.hideMembersOnly, { on -> update { it.copy(hideMembersOnly = on) } }, icon = BlazixIcons.Lock)
                    ToggleRow("Hide watched videos", "Leave out videos you have already watched to the end", prefs.hideWatched, { on -> update { it.copy(hideWatched = on) } }, icon = BlazixIcons.Check)
                    ToggleRow("Short videos move on", "When a short video ends, the next one plays, instead of the same one again", prefs.shortsAutoAdvance, { on -> update { it.copy(shortsAutoAdvance = on) } }, icon = BlazixIcons.Shorts)
                    ToggleRow("Original titles", "Show titles as their makers wrote them, not translated", prefs.originalTitles, { on -> update { it.copy(originalTitles = on) } }, icon = BlazixIcons.Globe)
                    services.uploadAlerts?.let { alerts ->
                        ToggleRow("New video alerts", "A notification when a channel you follow puts out a video, looked for about every hour", prefs.uploadAlerts, { on ->
                            update { it.copy(uploadAlerts = on) }
                            alerts(on)
                        }, icon = BlazixIcons.Bell)
                        if (prefs.uploadAlerts) {
                            ValueRow(
                                BlazixIcons.Moon,
                                "Quiet hours",
                                if (prefs.quietFrom < 0) "Off" else "${hourText(prefs.quietFrom)}\u2013${hourText(prefs.quietTo)}",
                                help = "Alerts wait until these hours end, then come together",
                            ) { quieting = true }
                        }
                    }
                    val library = rememberLibrary()
                    val hidden = library.hiddenVideos.size + library.hiddenChannels.size
                    if (hidden > 0) {
                        ValueRow(BlazixIcons.Eye, "Hidden from feeds", "$hidden", help = "Videos marked not interesting, channels not to recommend") { unhiding = true }
                    }
                    ValueRow(BlazixIcons.Block, "Blocked words", if (prefs.blockedWords.isEmpty()) "None" else prefs.blockedWords.joinToString(), help = "Videos, channels and comments with them are left out") { blocking = true }
                }
            }
            if (section == "community") item("community-rows") {
                Card {
                    ToggleRow("Skip sponsors", "Jump over parts that other viewers marked", prefs.skipSponsors, { on -> update { it.copy(skipSponsors = on) } }, icon = BlazixIcons.Skip)
                    if (prefs.skipSponsors) {
                        ValueRow(BlazixIcons.Tune, "What to skip", "${prefs.sponsorCategories.size} of ${SkipKind.entries.size}") { skipping = true }
                        ValueRow(
                            BlazixIcons.Timer,
                            "Ignore parts shorter than",
                            SHORTEST_PARTS.first { it.value == prefs.sponsorMinSeconds }.title,
                            help = "Very short parts play through, with no skip or button",
                        ) {
                            picker = Picker("Ignore parts shorter than", SHORTEST_PARTS, prefs.sponsorMinSeconds) { s -> update { it.copy(sponsorMinSeconds = s) } }
                        }
                    }
                    ToggleRow("Dislike counts", "Show how many disliked a video, as other viewers estimate it", prefs.dislikes, { on -> update { it.copy(dislikes = on) } }, icon = BlazixIcons.ThumbDown)
                    ToggleRow(
                        "Clickbait-free titles and pictures",
                        "Titles other viewers gave videos in place of the uploader's, and a frame from the moment they picked, from DeArrow",
                        prefs.dearrow,
                        { on -> update { it.copy(dearrow = on) } },
                        icon = BlazixIcons.Shield,
                    )
                    ToggleRow("Calm ALL-CAPS titles", "Titles shouting in capitals written normally, keeping initials such as NASA", prefs.calmTitles, { on -> update { it.copy(calmTitles = on) } }, icon = BlazixIcons.Edit)
                }
            }
            if (section == "downloads") item("downloads-rows") {
                Card {
                    ValueRow(BlazixIcons.Quality, "Download quality", if (prefs.downloadQuality == Quality.Automatic) "Best available" else prefs.downloadQuality.label) {
                        picker = Picker("Download quality", QUALITIES.map { if (it.value == Quality.Automatic) Choice(Quality.Automatic, "Best available", "The highest quality this device plays") else it }, prefs.downloadQuality) { q ->
                            update { it.copy(downloadQuality = q) }
                        }
                    }
                    ToggleRow("Download on mobile data", "Off waits for Wi-Fi", prefs.downloadOnMobile, { on -> update { it.copy(downloadOnMobile = on) } }, icon = BlazixIcons.Signal)
                    services.offlinePicks?.let { picks ->
                        ToggleRow(
                            "Offline picks",
                            "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection",
                            prefs.offlinePicks,
                            { on ->
                                update { it.copy(offlinePicks = on) }
                                picks(on || prefs.offlineShortPicks)
                            },
                            icon = BlazixIcons.Sparkle,
                        )
                        if (prefs.offlinePicks) {
                            ValueRow(BlazixIcons.Rows, "How many picks", "${prefs.offlinePicksCount} videos") {
                                picker = Picker("How many picks", PICK_COUNTS, prefs.offlinePicksCount) { n ->
                                    update { it.copy(offlinePicksCount = n) }
                                    services.refreshPicks?.invoke()
                                }
                            }
                        }
                        ToggleRow(
                            "Offline Shorts",
                            "Shorts picked for you that you haven't watched, downloaded ahead to swipe through with no connection",
                            prefs.offlineShortPicks,
                            { on ->
                                update { it.copy(offlineShortPicks = on) }
                                picks(on || prefs.offlinePicks)
                            },
                            icon = BlazixIcons.Shorts,
                        )
                        if (prefs.offlineShortPicks) {
                            ValueRow(BlazixIcons.Rows, "How many Shorts", "${prefs.offlineShortPicksCount} Shorts") {
                                picker = Picker("How many Shorts", SHORT_PICK_COUNTS, prefs.offlineShortPicksCount) { n ->
                                    update { it.copy(offlineShortPicksCount = n) }
                                    services.refreshPicks?.invoke()
                                }
                            }
                        }
                        // Videos and Shorts come at one quality, and on the same networks.
                        if (prefs.anyOfflinePicks) {
                            ValueRow(BlazixIcons.Quality, "Picks quality", "${prefs.offlinePicksHeight}p") {
                                picker = Picker("Picks quality", PICK_HEIGHTS, prefs.offlinePicksHeight) { h ->
                                    update { it.copy(offlinePicksHeight = h) }
                                    // Picks still on their way come at the new quality too.
                                    services.downloads?.retargetPicks(h)
                                }
                            }
                            ToggleRow("Picks only on Wi-Fi", "Off lets them download on mobile data too", prefs.offlinePicksWifiOnly, { on ->
                                update { it.copy(offlinePicksWifiOnly = on) }
                                picks(true)
                            }, icon = BlazixIcons.Wifi)
                        }
                    }
                }
            }
            // Focus: what can be left out, so a video is watched for itself.
            if (section == "focus") item("focus-rows") {
                Card {
                    ToggleRow("Hide counts", "No view, like or subscriber numbers, in feeds, on videos or on channels", prefs.hideCounts, { on -> update { it.copy(hideCounts = on) } }, icon = BlazixIcons.Chart)
                    ToggleRow("Hide comments", "No comments under videos", prefs.hideComments, { on -> update { it.copy(hideComments = on) } }, icon = BlazixIcons.Comment)
                    ToggleRow("Hide Up next", "No list of videos to watch next under a video; autoplay still goes on to one", prefs.hideUpNext, { on -> update { it.copy(hideUpNext = on) } }, icon = BlazixIcons.Queue)
                    ValueRow(BlazixIcons.Eye, "Video pictures", THUMBNAILS.first { it.value == prefs.thumbnails }.title) {
                        picker = Picker("Video pictures", THUMBNAILS, prefs.thumbnails) { mode -> update { it.copy(thumbnails = mode) } }
                    }
                }
            }
            if (section == "privacy") item("privacy-rows") {
                Card {
                    ToggleRow("Incognito", "Nothing you watch or search is kept, and no places are saved, until you turn it off", prefs.incognito, { on -> update { it.copy(incognito = on) } }, icon = BlazixIcons.Eye)
                    ToggleRow("Pause history", "Don't keep what you watch while this is on", prefs.pauseHistory, { on -> update { it.copy(pauseHistory = on) } }, icon = BlazixIcons.History)
                    ToggleRow("Keep searches", "Remember what you search for, to find it again", prefs.keepSearches, { on -> update { it.copy(keepSearches = on) } }, icon = BlazixIcons.Search)
                    ValueRow(BlazixIcons.Trash, "Clear history", null) { clearing = "history" }
                    ValueRow(BlazixIcons.Trash, "Clear searches", null) { clearing = "searches" }
                    services.unlock?.let { unlock ->
                        val canLock = services.canLock()
                        ToggleRow(
                            "Lock Blazix",
                            if (canLock) "Ask for your face, fingerprint or screen lock to open the app" else "Set a screen lock on this phone first",
                            prefs.appLock && canLock,
                            { on ->
                                // Turning it on asks once first, so it is never turned on by someone who can't open it.
                                if (!on) update { it.copy(appLock = false) } else if (canLock) unlock { ok -> if (ok) update { it.copy(appLock = true) } }
                            },
                            icon = BlazixIcons.Lock,
                        )
                        if (prefs.appLock) {
                            ValueRow(BlazixIcons.Timer, "Lock again after", LOCK_AFTER.first { it.value == prefs.lockAfter }.title) {
                                picker = Picker("Lock again after", LOCK_AFTER, prefs.lockAfter) { m -> update { it.copy(lockAfter = m) } }
                            }
                        }
                    }
                }
            }
            if (section == "wellbeing") {
                item("wellbeing-charts") { TimeWatched() }
                item("wellbeing-tools-title") { SectionHeader("Tools to watch less", Modifier.padding(top = 8.dp)) }
                item("wellbeing-rows") {
                    Card {
                        ValueRow(BlazixIcons.Timer, "Remind me to take a break", if (prefs.breakMinutes == 0) "Off" else "Every ${prefs.breakMinutes} min") {
                            picker = Picker("Remind me to take a break", BREAKS, prefs.breakMinutes) { m -> update { it.copy(breakMinutes = m) } }
                        }
                        ValueRow(
                            BlazixIcons.Shorts,
                            "Daily limit for short videos",
                            if (prefs.shortsLimitMinutes == 0) "Off" else "${prefs.shortsLimitMinutes} min",
                            help = "Short videos pause and ask once you reach it",
                        ) {
                            picker = Picker("Daily limit for short videos", SHORTS_LIMITS, prefs.shortsLimitMinutes) { m -> update { it.copy(shortsLimitMinutes = m) } }
                        }
                        ValueRow(
                            BlazixIcons.Moon,
                            "Bedtime reminder",
                            if (prefs.bedtime < 0) "Off" else hourText(prefs.bedtime),
                            help = "Pauses once a night, from then until morning",
                        ) {
                            picker = Picker("Bedtime reminder", BEDTIMES, prefs.bedtime) { h -> update { it.copy(bedtime = h) } }
                        }
                    }
                }
            }
            if (section == "data") item("data-rows") {
                Column {
                    Card {
                        services.saveFile?.let { save ->
                            ValueRow(BlazixIcons.ExportFile, "Back up everything", null, help = "History, likes, follows, playlists, settings and look, in one file") {
                                val text = Backups.export(services.library, services.preferences, services.appearance, nowMillis())
                                save("blazix-backup.json", text) { saved ->
                                    note = if (saved) "Backed up your history, likes, Watch later, follows, playlists, settings and look." else null
                                }
                            }
                        }
                        services.autoBackup?.let { auto ->
                            val status by auto.status.collectAsState()
                            ValueRow(BlazixIcons.Calendar, "Back up automatically", AutoBackups.periodText(prefs.autoBackupDays), help = status.ifEmpty { null }) {
                                val choices = BACKUP_EVERY + listOfNotNull(
                                    Choice(PICK_FOLDER, "Pick another folder", "Where the backups go from now on").takeIf { prefs.autoBackupDays > 0 },
                                )
                                picker = Picker("Back up automatically", choices, prefs.autoBackupDays) { days ->
                                    if (days == PICK_FOLDER) auto.pickFolder() else auto.every(days)
                                }
                            }
                        }
                        services.openFile?.let { open ->
                            ValueRow(BlazixIcons.ImportFile, "Restore a backup", null, help = "Joined with what is here, so nothing is lost") {
                                open { text ->
                                    if (text == null) return@open
                                    note = Backups.restore(text, services.library, services.preferences, services.appearance, merge = true)?.let {
                                        "Restored ${it.videos} videos, ${it.channels} channels and ${it.playlists} playlists, joined with what was here."
                                    } ?: "That file isn't a Blazix backup."
                                }
                            }
                            ValueRow(BlazixIcons.Bell, "Import subscriptions", null, help = "From another app, a feed reader, or the service's own data export") {
                                open { text -> if (text != null) scope.launch { note = followFrom(text, services) } }
                            }
                        }
                        services.saveFile?.let { save ->
                            ValueRow(BlazixIcons.Share, "Export subscriptions", null, help = "The channels you follow, as a file other apps and the service can read") {
                                val channels = services.library.current.subscriptions
                                if (channels.isEmpty()) {
                                    note = "You don't follow any channels yet."
                                    return@ValueRow
                                }
                                picker = Picker("Export subscriptions", EXPORTS, "") { format ->
                                    val csv = format == "csv"
                                    val text = if (csv) Backups.subscriptionsCsv(channels) else Backups.subscriptionsJson(channels)
                                    save(if (csv) "blazix-subscriptions.csv" else "blazix-subscriptions.json", text) { saved ->
                                        note = if (!saved) null else if (channels.size == 1) "Saved the channel you follow." else "Saved the ${channels.size} channels you follow."
                                    }
                                }
                            }
                        }
                        ValueRow(BlazixIcons.Link, "Follow channels by link", null, help = "Paste channel links or @handles") { pasting = true }
                    }
                    note?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent), modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
                }
            }
        }
    }

    picker?.let { open -> PickerSheet(open) { picker = null } }
    if (reporting) ReportSheet { reporting = false }
    if (unhiding) HiddenSheet(onClose = { unhiding = false })
    if (quieting) QuietHoursSheet(prefs, ::update, onClose = { quieting = false })
    if (skipping) {
        SkipSheet(prefs.sponsorCategories, prefs.sponsorAsk, { kinds, asking -> update { it.copy(sponsorCategories = kinds, sponsorAsk = asking) } }, onClose = { skipping = false })
    }
    typing?.let { setting ->
        NameDialog(setting.title, setting.value.value, "Save", onDone = { text ->
            val problem = setting.set(text)
            if (problem == null) typing = null else services.say(problem)
        }, onDismiss = { typing = null }, hint = setting.hint)
    }
    if (pasting) {
        NameDialog("Follow channels", "", "Follow", onDone = { text ->
            pasting = false
            scope.launch { note = followFrom(text, services) }
        }, onDismiss = { pasting = false })
    }
    if (blocking) BlockedWordsSheet(prefs.blockedWords, { words -> update { it.copy(blockedWords = words) } }, onClose = { blocking = false })
    clearing?.let { what ->
        ConfirmDialog(
            if (what == "history") "Clear history?" else "Clear searches?",
            if (what == "history") "Everything you watched goes, along with where you stopped." else "Your recent searches go.",
            "Clear",
            onConfirm = {
                if (what == "history") {
                    services.library.clearHistory()
                    services.engine.originalTitles.clear()
                } else {
                    services.library.clearSearches()
                }
                clearing = null
            },
            onDismiss = { clearing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PickerSheet(picker: Picker<T>, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(picker.title, style = Blazix.type.heading)
            ChoiceCards(picker.options, picker.selected, { picked ->
                picker.onPick(picked)
                onClose()
            })
        }
    }
}

/** A rounded card holding rows. */
@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) { content() }
}

/** A setting that opens a choice: its name, and its current value on the right. */
@Composable
private fun ValueRow(icon: ImageVector, title: String, value: String?, help: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            help?.let { Text(it, style = Blazix.type.caption) }
        }
        // The value is short, such as "720p"; a long one, such as a list of words, is cut so the name keeps its room.
        value?.let { Text(it, style = Blazix.type.label.copy(color = Blazix.colors.accent), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) }
    }
}

/** How many Offline picks to keep ready, and the heights to download them at, with what each costs. */
private val PICK_COUNTS = listOf(
    Choice(5, "5 videos", "About 0.5 GB at 480p"),
    Choice(10, "10 videos", "About 1 GB at 480p"),
    Choice(20, "20 videos", "About 2 GB at 480p"),
    Choice(30, "30 videos", "About 3 GB at 480p"),
)
private val SHORT_PICK_COUNTS = listOf(
    Choice(10, "10 Shorts", "About 100 MB at 480p"),
    Choice(20, "20 Shorts", "About 200 MB at 480p"),
    Choice(30, "30 Shorts", "About 300 MB at 480p"),
    Choice(50, "50 Shorts", "About 500 MB at 480p"),
)
private val PICK_HEIGHTS = listOf(
    Choice(360, "360p", "The smallest, for small screens and little room"),
    Choice(480, "480p", "Clear on a phone, a good balance"),
    Choice(720, "720p", "HD, twice the room"),
    Choice(1080, "1080p", "Full HD, the most room"),
)

/** How short a marked part can be and still be skipped, in seconds; 0 skips them all. */
private val SHORTEST_PARTS = listOf(Choice(0, "Skip all", "Every marked part is skipped or offered, however short")) +
    listOf(1, 2, 3, 5).map { Choice(it, "$it s", "Parts under $it ${if (it == 1) "second" else "seconds"} play through") }

/** How often everything can be backed up by itself, in days. */
private val BACKUP_EVERY = listOf(
    Choice(0, "Off", "Back up only when you ask"),
    Choice(1, "Every day", "The newest five are kept in the folder you pick"),
    Choice(7, "Every week", "The newest five are kept in the folder you pick"),
)

/** The choice that picks another folder for backups, beside how often. */
private const val PICK_FOLDER = -1

/** The ways the channels followed can be saved: the list other apps read, or the service's own table. */
private val EXPORTS = listOf(
    Choice("json", "As a list for other apps (JSON)", "Most video apps that bring in subscriptions read it"),
    Choice("csv", "As the service's own export (CSV)", "The same table the service's data export gives"),
)

/** Monthly mobile data budgets, in megabytes. */
private val BUDGETS = listOf(
    Choice(0, "Off", "Quality follows your settings, however much data videos use"),
    Choice(1024, "1 GB", "About 10 hours of 360p, or 3 of 720p"),
    Choice(2048, "2 GB", null),
    Choice(5120, "5 GB", null),
    Choice(10240, "10 GB", null),
    Choice(20480, "20 GB", null),
    Choice(51200, "50 GB", null),
)

/** 5120 MB as "5 GB". */
private fun budgetText(mb: Int): String = if (mb % 1024 == 0) "${mb / 1024} GB" else "$mb MB"

private val QUALITIES = listOf(
    Choice(Quality.Automatic, "Auto", "The best this device plays smoothly"),
    Choice(Quality.P2160, "2160p", "4K"),
    Choice(Quality.P1440, "1440p", null),
    Choice(Quality.P1080, "1080p", "Full HD"),
    Choice(Quality.P720, "720p", "HD, a good balance for mobile data"),
    Choice(Quality.P480, "480p", "Saves data"),
    Choice(Quality.P360, "360p", "Saves the most data"),
)

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f, 5f, 6f, 8f, 10f)

fun speedText(speed: Float): String = speedLabel(speed)

private val LEAVE = listOf(
    Choice(LeaveAction.Popup, "Popup player", "A small player over other apps, with controls, that you can drag anywhere"),
    Choice(LeaveAction.PictureInPicture, "Picture in picture", "The system's floating video window"),
    Choice(LeaveAction.Background, "Keep playing the sound", "With controls on the lock screen"),
    Choice(LeaveAction.Pause, "Pause", "Stop when you leave"),
)

/**
 * Words and names whose videos, channels and playlists never show: typed in and
 * added, tapped to take away again. Every feed follows at once.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BlockedWordsSheet(words: List<String>, onChange: (List<String>) -> Unit, onClose: () -> Unit) {
    val colors = Blazix.colors
    var typed by remember { mutableStateOf("") }
    fun add() {
        val word = typed.trim()
        if (word.isNotEmpty() && words.none { it.equals(word, ignoreCase = true) }) onChange(words + word)
        typed = ""
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Blocked words", style = Blazix.type.heading)
            Text("Videos, channels and playlists with these in their name never show, nor comments with them. Tap one to take it away.", style = Blazix.type.caption)
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(BlazixShapes.pill).background(colors.raised).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (typed.isEmpty()) Text("A word or a channel's name", style = Blazix.type.body.copy(color = colors.faint))
                    BasicTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        textStyle = Blazix.type.body,
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
                    )
                }
                PrimaryButton("Add", onClick = ::add)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEach { word -> Chip("$word  ×", selected = true, onClick = { onChange(words - word) }) }
            }
        }
    }
}

private val BREAKS = listOf(Choice(0, "Off", "Never pause for a break")) +
    listOf(15, 30, 45, 60, 90, 120).map { Choice(it, "Every $it minutes", "Pause and ask after $it minutes of watching") }

/** How long the app can be away before it asks to be unlocked again, in minutes. */
private val LOCK_AFTER = listOf(
    Choice(0, "Right away", "Every time the app is opened or comes back"),
    Choice(1, "1 minute", null),
    Choice(5, "5 minutes", null),
    Choice(15, "15 minutes", null),
)

/** Daily limits for short videos, in minutes. */
private val SHORTS_LIMITS = listOf(Choice(0, "Off", "Short videos play for as long as you like")) +
    listOf(15, 30, 45, 60, 90, 120).map { Choice(it, "$it minutes a day", null) }

/** Hours to be reminded of bedtime at. */
private val BEDTIMES = listOf(Choice(-1, "Off", "Never pause for bedtime")) +
    listOf(21, 22, 23, 0, 1).map { Choice(it, hourText(it), "Until 05:00") }

private val MINI_PLAYERS = listOf(
    Choice(MiniPlayer.Floating, "Floating", "A small window you can move anywhere; drop it on the tabs to close it"),
    Choice(MiniPlayer.Docked, "Above the tabs", "A bar with the title, play and close"),
)

/**
 * Follows the channels named in [text], a file from another app or links pasted,
 * and fills in the names of any known only by their id. What to tell the person.
 */
internal suspend fun followFrom(text: String, services: Services): String {
    val listed = offScreen { Backups.channelsIn(text) }
    val handles = Backups.handlesIn(text).mapNotNull { handle -> services.engine.channels.idOf(handle)?.let { SavedChannel(it, it) } }
    val all = (listed + handles).distinctBy { it.id }
    if (all.isEmpty()) return "No channels found there."
    val added = services.library.follow(all)
    // Those known only by their id get their names and pictures from their pages.
    val bare = all.filter { it.name == it.id }.take(NAMES_LOOKED_UP)
    if (bare.isNotEmpty()) services.library.describeChannels(bare.map { services.engine.channels.describe(it) })
    return when (added) {
        0 -> "You already follow ${if (all.size == 1) "that channel" else "all ${all.size} of those channels"}."
        1 -> "Following 1 new channel."
        else -> "Following $added new channels."
    }
}

/** How many channels known only by id have their names looked up after an import. */
private const val NAMES_LOOKED_UP = 60

@OptIn(kotlin.time.ExperimentalTime::class)
private fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/**
 * What happens to each kind of marked part: skipped by itself, a button offered to skip it as it plays,
 * or left alone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkipSheet(chosen: List<String>, asking: List<String>, onChange: (List<String>, List<String>) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("What to skip", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Parts of videos other viewers marked: skipped as they come up, or a button to skip them, or left to play.", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            LazyColumn {
                items(SkipKind.entries) { kind ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(kind.title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
                        Text(kind.help, style = Blazix.type.caption)
                        val now = when (kind.key) {
                            !in chosen -> SKIP_OFF
                            in asking -> SKIP_ASK
                            else -> SKIP_AUTO
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(SKIP_AUTO to "Skip", SKIP_ASK to "Ask", SKIP_OFF to "Off").forEach { (mode, words) ->
                                Chip(words, now == mode, {
                                    onChange(
                                        if (mode == SKIP_OFF) chosen - kind.key else (chosen - kind.key) + kind.key,
                                        if (mode == SKIP_ASK) (asking - kind.key) + kind.key else asking - kind.key,
                                    )
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Quiet hours for new video alerts: on or off, and from which hour until which, an hour at a time. Alerts
 * found in them wait, and come together once they end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietHoursSheet(prefs: Preferences, update: ((Preferences) -> Preferences) -> Unit, onClose: () -> Unit) {
    val on = prefs.quietFrom >= 0
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Quiet hours", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                "New video alerts found in these hours wait, and come together once they end, as one alert saying how many when there are several.",
                style = Blazix.type.caption,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            ToggleRow(
                "Quiet hours",
                if (on) "From ${hourText(prefs.quietFrom)} until ${hourText(prefs.quietTo)}" else "Alerts show as soon as they are found",
                on,
                { now -> update { it.copy(quietFrom = if (now) QuietHours.FROM else -1, quietTo = if (now) QuietHours.TO else it.quietTo) } },
                Modifier.padding(horizontal = 6.dp),
                icon = BlazixIcons.Moon,
            )
            if (on) {
                HourChips("From", prefs.quietFrom, except = prefs.quietTo) { hour -> update { it.copy(quietFrom = hour) } }
                HourChips("Until", prefs.quietTo, except = prefs.quietFrom) { hour -> update { it.copy(quietTo = hour) } }
            }
        }
    }
}

/** The hours of the day as chips in a row, starting near [hour], which is picked; [except] can't be, so the two ends never meet. */
@Composable
private fun HourChips(title: String, hour: Int, except: Int, onPick: (Int) -> Unit) {
    val hours = (0..23).filter { it != except }
    val row = rememberLazyListState(initialFirstVisibleItemIndex = (hours.indexOf(hour) - 2).coerceAtLeast(0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), modifier = Modifier.padding(horizontal = 20.dp))
        SideRow(state = row, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(hours) { each -> Chip(hourText(each), each == hour, { onPick(each) }) }
        }
    }
}

/** What feeds leave out at the person's word, each with a way to show it again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiddenSheet(onClose: () -> Unit) {
    val services = services
    val library = rememberLibrary()
    val names by produceState(emptyMap<String, String>(), library.hiddenChannels) {
        value = library.hiddenChannels.take(30).associateWith { id -> offScreen { services.engine.channels.get(id)?.name } ?: id }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hidden from feeds", style = Blazix.type.heading, modifier = Modifier.weight(1f))
                    Text("Show all", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable {
                        services.library.unhideAll()
                        onClose()
                    }.padding(10.dp, 6.dp))
                }
            }
            if (library.hiddenChannels.isNotEmpty()) item("channels") { Text("Channels", style = Blazix.type.title) }
            items(library.hiddenChannels, key = { "c:$it" }) { id ->
                HiddenRow(null, names[id] ?: id) { services.library.unhideChannel(id) }
            }
            if (library.hiddenVideos.isNotEmpty()) item("videos") { Text("Videos", style = Blazix.type.title, modifier = Modifier.padding(top = 6.dp)) }
            items(library.hiddenVideos, key = { "v:$it" }) { id ->
                HiddenRow("https://i.ytimg.com/vi/$id/mqdefault.jpg", null) { services.library.unhideVideo(id) }
            }
        }
    }
}

@Composable
private fun HiddenRow(picture: String?, name: String?, onShow: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (picture != null) {
            AsyncImage(picture, null, contentScale = ContentScale.Crop, modifier = Modifier.width(112.dp).aspectRatio(16f / 9f).clip(BlazixShapes.small).background(Blazix.colors.raised))
        }
        Text(name.orEmpty(), style = Blazix.type.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Show again", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onShow).padding(10.dp, 6.dp))
    }
}

/**
 * The whole bug report: what the person picked and wrote, the app and the phone, what went wrong by area, the
 * important notes, then the recent log. From Diagnostics, with no cookies, account names, search words or blocked words.
 */
@Composable
internal fun rememberProblemReport(): (kind: String?, happened: String) -> String {
    val services = services
    return { kind, happened ->
        val prefs = services.preferences.current
        val library = services.library.current
        val downloads = services.downloads?.current.orEmpty()
        val casting = services.casting
        val about = LinkedHashMap<String, String>()
        about.putAll(services.deviceAbout())
        about["Connection now"] = when {
            !services.connected.value -> "offline"
            services.meteredNetwork() -> "mobile data or a metered network"
            else -> "Wi-Fi or unmetered"
        }
        about["Signed in"] = if (services.account.current != null) "yes" else "no"
        about["Settings"] = ReportAbout.settings(prefs)
        about["Look"] = ReportAbout.look(services.appearance.current)
        about["Library"] = ReportAbout.library(library)
        about["Downloads"] = ReportAbout.downloads(downloads)
        casting?.let { about["Casting"] = ReportAbout.casting(it) }
        Diagnostics.report(about, kind, happened)
    }
}

/**
 * Report a bug: what the person picked and wrote, how much is noted, and the whole report to copy at once or share,
 * or the notes to clear. Everything stays on the device until the person sends it themselves.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReportSheet(onClose: () -> Unit) {
    val services = services
    val report = rememberProblemReport()
    val clipboard = LocalClipboardManager.current
    val notes by Diagnostics.entries.collectAsState()
    val problems = notes.count { it.level != Diagnostics.Level.Info }
    var kind by remember { mutableStateOf<String?>(null) }
    var happened by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Report a bug", style = Blazix.type.heading)
            Text(
                "Pick what went wrong, then say what happened if you like. The report also holds the app and phone versions, " +
                    "the language, what the app was doing, and the recent log: ${notes.size} notes, $problems of them problems. " +
                    "Nothing is ever sent by itself, and nothing private is in it.",
                style = Blazix.type.caption,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Diagnostics.PROBLEM_KINDS.forEach { label ->
                    val on = kind == label
                    Text(
                        label,
                        style = Blazix.type.label.copy(color = if (on) Blazix.colors.accent else Blazix.colors.muted),
                        modifier = Modifier
                            .clip(BlazixShapes.pill)
                            .border(1.dp, if (on) Blazix.colors.accent else Blazix.colors.line, BlazixShapes.pill)
                            .clickable {
                                kind = if (on) null else label
                                copied = false
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            BasicTextField(
                value = happened,
                onValueChange = {
                    happened = it
                    copied = false
                },
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(Blazix.colors.accent),
                minLines = 3,
                modifier = Modifier.keepsTypedKeys().fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.raised).padding(14.dp),
                decorationBox = { field ->
                    Box {
                        if (happened.isEmpty()) Text("What were you doing when it happened? (optional)", style = Blazix.type.body.copy(color = Blazix.colors.faint))
                        field()
                    }
                },
            )
            PrimaryButton(if (copied) "Copied" else "Copy report", {
                clipboard.setText(AnnotatedString(report(kind, happened)))
                copied = true
            })
            Text(
                "Share the report",
                style = Blazix.type.label.copy(color = Blazix.colors.accent),
                modifier = Modifier.clip(BlazixShapes.pill).clickable { services.share(report(kind, happened)) }.padding(vertical = 6.dp),
            )
            Text(
                "Clear the notes",
                style = Blazix.type.label.copy(color = Blazix.colors.muted),
                modifier = Modifier.clip(BlazixShapes.pill).clickable {
                    Diagnostics.clear()
                    copied = false
                }.padding(vertical = 6.dp),
            )
        }
    }
}

/** One setting as search finds it: its section, its name, its help line and other words people may use for it. */
private class SettingEntry(val section: String, val title: String, val help: String, val words: String) {
    fun matches(query: String): Boolean {
        val asked = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        val text = "$title $help $words".lowercase()
        return asked.all { it in text }
    }
}

/** The search field over the settings. */
@Composable
private fun SearchSettings(query: String, onQuery: (String) -> Unit) {
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = Blazix.type.body,
        cursorBrush = SolidColor(Blazix.colors.accent),
        modifier = Modifier.keepsTypedKeys().fillMaxWidth(),
        decorationBox = { field ->
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(BlazixShapes.pill).background(Blazix.colors.surface).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(BlazixIcons.Search, null, tint = Blazix.colors.muted, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search settings", style = Blazix.type.body.copy(color = Blazix.colors.faint))
                    field()
                }
                if (query.isNotEmpty()) IconButton(BlazixIcons.Close, "Clear", { onQuery("") }, tint = Blazix.colors.muted)
            }
        },
    )
}

/** The sections, in the order they come, each a header and then its rows. */
private val SECTIONS = listOf("playing", "feeds", "community", "focus", "downloads", "privacy", "wellbeing", "data", "more")

/** How video pictures can show, so a clickbait picture doesn't decide what is watched. */
private val THUMBNAILS = listOf(
    Choice("normal", "As the uploader made them", null),
    Choice("frame", "A frame from the video", "A still from the middle of each video instead of its picture"),
    Choice("blur", "Blurred", "Soft enough to read the title first"),
    Choice("hidden", "Hidden", "No pictures, only the words"),
)

/** The sections that are pages of their own; the rest sit on the first page. */
private val PAGES = SECTIONS - "more"

/** A row on the first page that opens one of the settings' pages. */
@Composable
private fun PageRow(icon: ImageVector, section: String, help: String, navigator: Navigator) {
    ValueRow(icon, SECTION_TITLES.getValue(section), null, help = help) { navigator.open(Screen.SettingsPage(section)) }
}

private val SECTION_TITLES = mapOf(
    "playing" to "Playing",
    "feeds" to "Feeds",
    "community" to "Help from the community",
    "focus" to "Focus",
    "downloads" to "Downloads",
    "privacy" to "Privacy",
    "wellbeing" to "Wellbeing",
    "data" to "Your data",
    "more" to "More",
)

/** Every setting, for search. */
private val SETTINGS = listOf(
    SettingEntry("playing", "Autoplay", "Play the next video when one ends", ""),
    SettingEntry("playing", "Quality on Wi-Fi", "", ""),
    SettingEntry("playing", "Quality on mobile data", "", ""),
    SettingEntry("playing", "Mobile data budget", "", "data saver allowance limit"),
    SettingEntry("playing", "HDR video", "Plays the service's HDR versions where this phone's screen can show them", "high dynamic range brightness colour color"),
    SettingEntry("playing", "Speed", "", ""),
    SettingEntry("playing", "Captions", "Show captions when a video has them", "subtitles"),
    SettingEntry("playing", "Pick up where you left off", "Start videos you didn't finish from where you stopped", ""),
    SettingEntry("playing", "Original audio", "Play videos in the language they were made in, not a dubbed version", ""),
    SettingEntry("playing", "Even volume", "Quieten videos mastered louder than the rest", ""),
    SettingEntry("playing", "Skip silence", "Silent stretches and long pauses go by quicker", "pauses quiet podcast"),
    SettingEntry("playing", "Save battery", "With the battery saver on and not charging, videos play at 720p at most", "power"),
    SettingEntry("playing", "Hold to speed up", "", ""),
    SettingEntry("playing", "Double tap jumps", "", ""),
    SettingEntry("playing", "When you leave the app", "", "background picture in picture popup"),
    SettingEntry("playing", "Mini player", "", ""),
    SettingEntry("playing", "Allow the popup player", "", ""),
    SettingEntry("playing", "Only with headphones or a speaker", "Without them, leaving the app pauses", "background bluetooth earphones"),
    SettingEntry("playing", "Headphone buttons jump", "Next and previous on headphones, a watch or in the car jump instead of changing video", "bluetooth car skip seek"),
    SettingEntry("feeds", "Continue watching on Home", "Show the videos you didn't finish at the top of Home. They're always in Library", ""),
    SettingEntry("feeds", "Shorts in feeds", "Mix short videos into Home. Off keeps them in the Shorts tab, and in a line of their own over search results", ""),
    SettingEntry("feeds", "Previews", "Play a video silently in the feed when it stops scrolling", ""),
    SettingEntry("feeds", "Previews on mobile data", "Off saves data", ""),
    SettingEntry("feeds", "Hide members-only videos", "Leave out videos only a channel's paying members can watch", ""),
    SettingEntry("feeds", "Hide watched videos", "Leave out videos you have already watched to the end", ""),
    SettingEntry("feeds", "Short videos move on", "When a short video ends, the next one plays, instead of the same one again", ""),
    SettingEntry("feeds", "Original titles", "Show titles as their makers wrote them, not translated", "language translated translation"),
    SettingEntry("feeds", "New video alerts", "A notification when a channel you follow puts out a video, looked for about every hour", "notifications"),
    SettingEntry("feeds", "Quiet hours", "Alerts wait until these hours end, then come together", "night sleep do not disturb notifications"),
    SettingEntry("feeds", "Hidden from feeds", "Videos marked not interesting, channels not to recommend", ""),
    SettingEntry("feeds", "Blocked words", "Videos, channels and comments with them are left out", ""),
    SettingEntry("community", "Skip sponsors", "Jump over parts that other viewers marked", "sponsorblock ads adverts"),
    SettingEntry("community", "What to skip", "", ""),
    SettingEntry("community", "Ignore parts shorter than", "Very short parts play through, with no skip or button", "sponsorblock minimum length short"),
    SettingEntry("community", "Dislike counts", "Show how many disliked a video, as other viewers estimate it", ""),
    SettingEntry("community", "Clickbait-free titles and pictures", "Titles other viewers gave videos in place of the uploader's, from DeArrow", "dearrow thumbnails"),
    SettingEntry("community", "Calm ALL-CAPS titles", "Titles shouting in capitals written normally", "capitals uppercase"),
    SettingEntry("focus", "Hide counts", "No view, like or subscriber numbers", "views likes subscribers numbers distraction"),
    SettingEntry("focus", "Hide comments", "No comments under videos", "distraction"),
    SettingEntry("focus", "Hide Up next", "No list of videos to watch next", "related recommendations distraction"),
    SettingEntry("focus", "Video pictures", "As made, a frame from the video, blurred or hidden", "thumbnails clickbait blur"),
    SettingEntry("downloads", "Download quality", "", ""),
    SettingEntry("downloads", "Offline picks", "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection", "smart auto downloads offline cache train bus"),
    SettingEntry("downloads", "Download on mobile data", "Off waits for Wi-Fi", ""),
    SettingEntry("privacy", "Incognito", "Nothing you watch or search is kept, and no places are saved, until you turn it off", "private secret"),
    SettingEntry("privacy", "Pause history", "Don't keep what you watch while this is on", ""),
    SettingEntry("privacy", "Keep searches", "Remember what you search for, to find it again", ""),
    SettingEntry("privacy", "Clear history", "", ""),
    SettingEntry("privacy", "Clear searches", "", ""),
    SettingEntry("wellbeing", "Remind me to take a break", "", "wellbeing screen time"),
    SettingEntry("wellbeing", "Time watched", "Charts of each day and week", "wellbeing screen time chart"),
    SettingEntry("wellbeing", "Daily limit for short videos", "", "wellbeing shorts limit"),
    SettingEntry("wellbeing", "Bedtime reminder", "", "wellbeing sleep night"),
    SettingEntry("privacy", "Lock Blazix", "Ask for your face, fingerprint or screen lock", "app lock password pin biometric"),
    SettingEntry("data", "Back up everything", "History, likes, follows, playlists, settings and look, in one file", ""),
    SettingEntry("data", "Back up automatically", "Every day or every week, into a folder you pick", "schedule auto daily weekly"),
    SettingEntry("data", "Restore a backup", "Joined with what is here, so nothing is lost", ""),
    SettingEntry("data", "Import subscriptions", "From another app, a feed reader, or the service's own data export", "takeout export"),
    SettingEntry("data", "Export subscriptions", "The channels you follow, as a file other apps and the service can read", "takeout share json csv"),
    SettingEntry("data", "Follow channels by link", "Paste channel links or @handles", ""),
    SettingEntry("more", "Look & feel", "Theme, colours, player, seek bar, layout and text", "theme dark light colour color accent captions tabs"),
    SettingEntry("more", "Open video links here", "Let links from other apps play in Blazix", ""),
    SettingEntry("more", "Account", "", ""),
    SettingEntry("more", "Report a bug", "Copy what went wrong, with the app, the phone and the recent log, to send when you want; nothing is ever sent by itself", "bug problem report log diagnostics crash error copy"),
    SettingEntry("more", CHECK_UPDATES, "Looks for a newer Blazix now", "update new version release upgrade download about"),
)

private const val CHECK_UPDATES = "Check for updates"

/**
 * Settings › About: the version running, and a look for a newer one now. A version found opens in the update popup,
 * which shows here even after Later.
 */
@Composable
private fun AboutRows(updates: AppUpdates) {
    val status by updates.status.collectAsState()
    Card {
        ValueRow(BlazixIcons.Refresh, CHECK_UPDATES, "Blazix ${updates.installed}", help = updateHelp(status)) { UpdatePrompt.open(updates) }
    }
}

/** What happens to a kind of marked part. */
private const val SKIP_AUTO = 0
private const val SKIP_ASK = 1
private const val SKIP_OFF = 2

/**
 * Who makes Blazix: a card with the developer's picture, name and a link to their work, which opens a little
 * more about them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeveloperCard() {
    val uri = LocalUriHandler.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).clickable { open = true }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(Res.drawable.developer_photo), null, Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(DEVELOPER, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1)
            Text("Developer, Kathmandu", style = Blazix.type.caption, maxLines = 1)
        }
        Row(
            Modifier.clip(BlazixShapes.pill).border(1.dp, Blazix.colors.line, BlazixShapes.pill).clickable { uri.openUri(DEVELOPER_GITHUB) }.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(BlazixIcons.Link, null, tint = Blazix.colors.text, modifier = Modifier.size(15.dp))
            Text("GitHub", style = Blazix.type.label)
        }
    }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Image(painterResource(Res.drawable.developer_photo), null, Modifier.size(96.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                Text(DEVELOPER, style = Blazix.type.title, modifier = Modifier.padding(top = 8.dp))
                Text("Builds Blazix, from Kathmandu", style = Blazix.type.caption)
                Text(
                    "I build Blazix on my own. It began because I wanted a video app that looked and felt the way I thought one should. What goes into each version is mostly what people tell me is broken or missing.",
                    style = Blazix.type.body.copy(color = Blazix.colors.muted),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Website", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable { uri.openUri(DEVELOPER_WEBSITE) }.padding(12.dp))
                    Text("GitHub", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable { uri.openUri(DEVELOPER_GITHUB) }.padding(12.dp))
                }
            }
        }
    }
}

private const val DEVELOPER = "Rajendra Pandey"
private const val DEVELOPER_WEBSITE = "https://rajendrapandey.info.np"
private const val DEVELOPER_GITHUB = "https://github.com/rajendra7169"
