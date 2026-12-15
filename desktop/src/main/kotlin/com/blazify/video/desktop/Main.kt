package com.blazify.video.desktop

import com.blazify.video.ui.blocks.weakComputer
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.Appearance
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import com.blazify.video.ui.blocks.clickable
import com.blazify.video.ui.icons.BlazixIcons
import java.awt.datatransfer.DataFlavor
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.WindowPosition
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerButton
import kotlinx.coroutines.flow.first
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import com.blazify.video.ui.play.SponsorSkip
import com.blazify.video.ui.play.PlayingNotes
import com.blazify.video.ui.play.AutoSpeedRunner
import com.blazify.video.core.library.Inbox
import com.blazify.video.core.library.ReminderStore
import com.blazify.video.core.together.WatchTogether
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.desktop.signin.SignInWindow
import com.blazify.video.desktop.signin.AppFolder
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
import com.blazify.video.core.video.VideoCodec
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.frame.BlazixApp
import com.blazify.video.ui.frame.ComputerText
import com.blazify.video.ui.frame.ComputerToggle
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.play.NoPlayback
import com.blazify.video.ui.play.Playback
import com.blazify.video.ui.theme.BlazixTheme
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import coil3.ImageLoader
import coil3.SingletonImageLoader
import org.jetbrains.skia.Image

/**
 * Blazix for Windows and Linux: the same screens as the phones, on the same
 * engine, in a window. Escape steps back. Videos play through VLC.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    Computer.fewerMemoryPools()
    // A Blazix already running takes what this one was given, a link from another app, and this one goes.
    if (SingleInstance.handOver(args)) return
    // What goes wrong is kept on disk, as on the phones, so Report a problem holds what came before a restart too.
    Diagnostics.keepIn(AppFolder.dir.path, "Blazix ${System.getProperty("jpackage.app-version") ?: "from source"} on ${System.getProperty("os.name")}")
    Runtime.getRuntime().addShutdownHook(Thread(Computer::makeStartupFile, "startup-file"))
    weakComputer = Computer.weak
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components { add(SmoothPictures.Factory()) }
            // One picture read at a time on a weak computer, leaving the rest of the processor to scrolling and the video.
            .apply { if (Computer.weak) decoderCoroutineContext(Dispatchers.Default.limitedParallelism(1)) }
            .build()
    }
    Computer.drawWithoutWaiting()
    SingleInstance.listen()
    Thread({ LinkHandler.register() }, "links").apply { isDaemon = true }.start()
    // The proxy named in Settings, or the computer's own, followed by every request the app makes.
    AppProxy.install()
    hearSidewaysScroll()
    blazix(args)
}

@OptIn(ExperimentalComposeUiApi::class)
private fun blazix(args: Array<String>) = application {
    val account = remember { AccountStore() }
    val engine = remember { Engine(account) }
    val appearance = remember { AppearanceStore() }
    val preferences = remember { PreferencesStore() }
    // VLC's engine plays the videos: inside the app on Windows, brought by apt on Linux. Without it, the player says so.
    val playback = remember { VlcPlayback.createOrNull(engine, preferences) }
    val navigator = remember { Navigator() }
    // The picture of the video picked, for the player to show while it starts: its card's when that is large enough
    // to look sharp there. Its larger pictures are asked for at once, ahead of the page's small ones, which otherwise
    // took their turns first and left the player blurry.
    LaunchedEffect(playback) {
        snapshotFlow { navigator.player.video }.collect { video ->
            val vlc = playback ?: return@collect
            vlc.cover = video?.thumbnails?.firstOrNull()?.takeIf { (it.width ?: 0) >= SHARP_COVER_WIDTH }?.let { video.id.value to it.url }
            video?.let { VlcPlayback.covers(it.id.value).forEach(::fetchPicture) }
        }
    }
    val library = remember { LibraryStore() }
    // What the phones do around the player, done here too: where each video was left and the account's history,
    // skipping sponsors, the speed that follows speech, reminders and watching together.
    val scope = remember { MainScope() }
    val pagePlayback: Playback = playback ?: WithoutVlc
    val sponsors = remember {
        SponsorSkip(engine.community, pagePlayback, preferences.preferences, scope).also { skip ->
            skip.skipsIn = { id -> id != navigator.shortPlaying && navigator.player.video?.channelId !in preferences.current.sponsorOffChannels }
        }
    }
    val notes = remember { PlayingNotes(engine, pagePlayback, library, preferences, scope) }
    val autoSpeed = remember { AutoSpeedRunner(engine.captions, pagePlayback, preferences, scope) }
    val reminders = remember { ReminderStore() }
    // The bell on Home: every new video alert told here, kept to read again, and the account's unseen notification count.
    val inbox = remember { Inbox() }
    // Videos and their sound kept on this computer, in the app's own folder, played from there by VLC.
    val downloads = remember {
        engine.downloads(java.io.File(com.blazify.video.desktop.signin.AppFolder.dir, "downloads").path) {
            PlaybackWish(videoCodecs = listOf(VideoCodec.VP9, VideoCodec.H264, VideoCodec.AV1))
        }.also { kept -> playback?.onDevice = kept::local }
    }
    val together = remember { WatchTogether() }
    // A line said for a moment over the window, as a phone's toast: a frame saved, a backup written.
    var said by remember { mutableStateOf<String?>(null) }
    // The list of the computer's sound outputs showing, to choose speakers or headphones.
    var pickingOutput by remember { mutableStateOf(false) }
    // Whether the window shows: closed while something plays, it goes to the tray and the sound plays on.
    // Started with the computer, it waits in the tray rather than opening a window, where there is a tray to wait in.
    var shown by remember { mutableStateOf("--tray" !in args || !runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false)) }
    // A link pasted, dropped on the window, or given when it starts, opens: a video plays, a playlist or channel shows.
    fun openGiven(text: String?): Boolean {
        val link = text?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val opened = if (link.startsWith("blazix://")) navigator.openPlace(link, appearance.appearance.value.hiddenTabs) else navigator.openLink(link)
        if (!opened) said = "That isn't a link to a video, playlist or channel"
        return opened
    }
    // Asks the window to come to the front, a count, as a later start handing over does.
    var raised by remember { mutableStateOf(0) }
    fun isLink(text: String) = text.startsWith("blazix://") || text.contains("youtu")
    LaunchedEffect(Unit) {
        args.firstOrNull(::isLink)?.let(::openGiven)
        for (given in SingleInstance.handed) {
            shown = true
            raised++
            given.firstOrNull(::isLink)?.let(::openGiven)
        }
    }
    // The way to send videos from the browser, shown from Settings' Open video links here.
    var linksShown by remember { mutableStateOf(false) }
    // The tray icon, where the computer has a tray: notifications go through it where notify-send can't be had.
    val tray = remember { runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false) }
    val trayIcon = remember { mark() }
    val trayState = rememberTrayState()
    // The video a notification said, opened when it is clicked, as the tray icon tells only of the click.
    var toldOf by remember { mutableStateOf<String?>(null) }
    fun openVideo(id: String) {
        shown = true
        // An alert clicked is read, in the bell's list too.
        inbox.markRead(id)
        navigator.openLink("https://www.youtube.com/watch?v=$id")
    }
    val alerts = remember {
        DesktopAlerts(engine, library, reminders, preferences, inbox, scope, onOpen = ::openVideo).also { found ->
            if (found.needsTray && tray && trayIcon != null) {
                found.trayTell = { title, body, id ->
                    toldOf = id
                    trayState.sendNotification(Notification(title, body))
                }
            }
            found.start()
        }
    }
    // What plays, as the status friends see on Discord, while the person has it on.
    val discord = remember { DiscordStatus(navigator, pagePlayback, preferences, scope).also { it.start() } }
    // A new version, as the website says, offered to download.
    val updates = remember { UpdateCheck(scope).also { it.start() } }
    val startsWithComputer = remember { MutableStateFlow(StartWithComputer.on) }
    fun startWithComputer(on: Boolean) {
        StartWithComputer.set(on)
        startsWithComputer.value = StartWithComputer.on
    }
    val services = remember {
        Services(
            engine,
            appearance,
            library,
            account,
            preferences,
            pagePlayback,
            sponsors = sponsors,
            notes = notes,
            autoSpeed = autoSpeed,
            // Sharing on the desktop copies the link, ready to paste anywhere.
            share = { text -> Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) },
            // Signing in goes through a browser on the computer, on a profile only the app uses.
            signInPage = { onSignedIn, onCancel -> DesktopSignIn(onSignedIn, onCancel) },
            // Adding another account starts from an empty profile, so Google asks who rather than carrying on as the last one.
            forgetSignIn = SignInWindow::forget,
            saveFrame = playback?.let { vlc ->
                { title ->
                    scope.launch {
                        val file = DesktopFiles.frameFile(title)
                        val saved = withContext(Dispatchers.IO) { vlc.saveFrame(file) }
                        said = if (saved) "Frame saved to Pictures › Blazix" else "Couldn't save the frame"
                    }
                }
            },
            openElsewhere = { url, title -> if (!OtherPlayers.open(url, title)) said = "No other video player is installed, such as mpv or VLC" },
            canPopOut = playback != null,
            // What the computer says about the app, for the problem report: the same lines as the phones give.
            deviceAbout = ::computerAbout,
            linkSettings = { linksShown = true },
            outputPicker = playback?.let { { pickingOutput = true } },
            openFile = DesktopFiles::open,
            saveFile = DesktopFiles::save,
            say = { words -> said = words },
            reminders = reminders,
            inbox = inbox,
            together = together,
            downloads = downloads,
            uploadAlerts = alerts.takeIf { it.available }?.let { found -> { on: Boolean -> if (on) found.lookNow() } },
            computerSettings = buildList {
                if (StartWithComputer.supported) {
                    add(ComputerToggle("Start with the computer", "Blazix waits in the tray from the moment you sign in, ready to play", BlazixIcons.Bolt, startsWithComputer, ::startWithComputer))
                }
                add(ComputerToggle("Show what you watch on Discord", "Friends see the video's title, channel and picture under your name while Discord is open; never in incognito", BlazixIcons.Share, discord.on, discord::set))
                add(ComputerToggle("Look for updates", "Says when a new Blazix is out, from the website or wherever else it is published, and opens its download", BlazixIcons.Refresh, updates.on, updates::set))
                add(
                    ComputerText(
                        "Proxy",
                        "Everything goes through it, videos too, such as Tor at socks5://127.0.0.1:9050. Empty follows the computer's own settings",
                        BlazixIcons.Globe,
                        hint = "socks5://127.0.0.1:9050",
                        empty = "The computer's own",
                        value = AppProxy.address,
                        set = AppProxy::set,
                    ),
                )
            },
        )
    }
    // Signed out, the sign-in window's profile goes too: it holds the Google session itself.
    DisposableEffect(account) {
        val watching = account.watch { now -> if (now == null) SignInWindow.forget() }
        onDispose { watching.close() }
    }
    // A computer's window, laid out as the service's site; narrowed to a phone's width, it becomes the phone app.
    // It opens filling the screen, as a browser with the service's site would, or as it was last left.
    val memory = remember { WindowMemory() }
    // A size too small to use isn't brought back: one was left a pixel wide, so Blazix opened with nothing to see.
    // The window then fills the screen, as it does the first time.
    val keptSize = memory.int("width")?.let { width -> memory.int("height")?.let { height -> width to height } }
        ?.takeIf { (width, height) -> usable(width, height) }
    val window = rememberWindowState(
        placement = if (memory.flag("maximized") == false && keptSize != null) WindowPlacement.Floating else WindowPlacement.Maximized,
        position = memory.int("x")?.takeIf { keptSize != null }?.let { x -> memory.int("y")?.let { y -> WindowPosition(x.dp, y.dp) } } ?: WindowPosition.PlatformDefault,
        width = (keptSize?.first ?: 1280).dp,
        height = (keptSize?.second ?: 800).dp,
    )
    LaunchedEffect(Unit) {
        memory.flag("theater")?.let { navigator.player.theater = it }
        memory.flag("record")?.let { navigator.player.record = it }
        memory.float("volume")?.let { navigator.player.setLoudness(it, services.playback) }
        // Kept as it changes, a little after, so dragging the window writes once rather than all the way.
        snapshotFlow {
            val floating = window.placement == WindowPlacement.Floating && usable(window.size.width.value.toInt(), window.size.height.value.toInt())
            listOfNotNull(
                "maximized" to (window.placement == WindowPlacement.Maximized),
                ("width" to window.size.width.value.toInt()).takeIf { floating },
                ("height" to window.size.height.value.toInt()).takeIf { floating },
                (window.position as? WindowPosition.Absolute)?.let { "x" to it.x.value.toInt() }?.takeIf { floating },
                (window.position as? WindowPosition.Absolute)?.let { "y" to it.y.value.toInt() }?.takeIf { floating },
                "theater" to navigator.player.theater,
                "record" to navigator.player.record,
                "volume" to navigator.player.volume,
            ).toMap()
        }.collectLatest { values ->
            if (window.placement == WindowPlacement.Fullscreen) return@collectLatest
            delay(KEEP_AFTER_MS)
            withContext(Dispatchers.IO) { memory.keep(values) }
        }
    }
    // The player in full screen fills the whole screen, as a video player on a computer does; leaving it gives
    // the window back as it was, filling the screen still if it did, rather than shrinking it.
    val fullscreen = navigator.player.fullscreen || navigator.shortsFullscreen
    var before by remember { mutableStateOf(WindowPlacement.Maximized) }
    lateinit var controls: MediaControls
    fun quit() {
        // Left on purpose, so the next start doesn't take this for a crash.
        Diagnostics.left()
        controls.stop()
        discord.stop()
        // VLC is given two seconds to let go: one whose sound output stopped answering would hold quitting too.
        playback?.let { vlc -> Thread(vlc::close, "vlc-close").apply { isDaemon = true; start() }.join(2_000) }
        // The library is written away from the window's thread; whatever is still waiting is written now.
        library.saveNow()
        engine.close()
        exitApplication()
    }
    controls = remember { MediaControls(navigator, services.playback, scope, onRaise = { shown = true }, onQuit = ::quit).also { it.start() } }
    // The keyboard's media keys on Windows, heard behind other windows, as MPRIS hears them on Linux.
    remember {
        WindowsMediaKeys { key ->
            scope.launch(Dispatchers.Main) {
                when (key) {
                    WindowsMediaKeys.Key.PlayPause -> if (navigator.player.video != null) services.playback.toggle()
                    WindowsMediaKeys.Key.Next -> if (navigator.player.next != null) navigator.player.advance()
                    WindowsMediaKeys.Key.Previous -> if (navigator.player.hasPrevious) navigator.player.previous() else services.playback.seekTo(0)
                    WindowsMediaKeys.Key.Stop -> services.playback.pause()
                }
            }
        }.also { it.start() }
    }
    // In the tray: back to the window, play and pause, the next video, and quitting for good.
    val now by services.playback.state.collectAsState()
    var toldTray by remember { mutableStateOf(false) }
    val startsOn by startsWithComputer.collectAsState()
    if (tray && trayIcon != null) {
        Tray(
            icon = trayIcon,
            state = trayState,
            tooltip = navigator.player.video?.title?.let { "Blazix · $it" } ?: "Blazix",
            // A click on the icon, or on a notification it showed, which opens the video it told of.
            onAction = {
                shown = true
                toldOf?.let(::openVideo)
                toldOf = null
            },
            menu = {
                Item("Show Blazix", onClick = { shown = true })
                if (navigator.player.video != null) {
                    Item(if (now.playing) "Pause" else "Play", onClick = { services.playback.toggle() })
                    if (navigator.player.next != null) Item("Next", onClick = { navigator.player.advance() })
                }
                Separator()
                if (StartWithComputer.supported) {
                    CheckboxItem("Start with the computer", checked = startsOn, onCheckedChange = ::startWithComputer)
                }
                Item("Quit Blazix", onClick = ::quit)
            },
        )
    }
    // Closing the small window closes the video, in one go, as the small player's own cross does. A main window put
    // away in the tray comes back, so the app doesn't seem to have gone with it.
    fun closePopOut() {
        navigator.player.poppedOut = false
        services.playback.stop()
        navigator.player.close()
        if (!shown) {
            shown = true
            raised++
        }
    }
    // Picture in picture: the video in a small window of its own, kept over every other, at the screen's corner.
    if (navigator.player.poppedOut && navigator.player.video != null) {
        val corner = rememberWindowState(placement = WindowPlacement.Floating, position = WindowPosition(Alignment.BottomEnd), width = 480.dp, height = 270.dp)
        LaunchedEffect(Unit) {
            navigator.player.minimize()
            // A video's page opened in the main window, as for another video, takes the video back: it never shows twice.
            snapshotFlow { navigator.player.expanded }.first { it }
            navigator.player.poppedOut = false
        }
        Window(
            onCloseRequest = ::closePopOut,
            state = corner,
            title = navigator.player.video?.title ?: "Blazix",
            icon = trayIcon,
            alwaysOnTop = true,
            onKeyEvent = { event ->
                event.type == KeyEventType.KeyDown && when {
                    // Made big, by its title bar or its own button, Escape puts it back in its corner, as it leaves full screen.
                    event.key == Key.Escape && corner.placement != WindowPlacement.Floating -> {
                        corner.placement = WindowPlacement.Floating
                        true
                    }
                    else -> keys(event, navigator, services.playback)
                }
            },
        ) {
            BlazixTheme(appearance = appearance.appearance.collectAsState().value.forThisComputer(), systemIsDark = isSystemInDarkTheme()) {
                PopOutPlayer(
                    services.playback,
                    onBack = {
                        navigator.player.poppedOut = false
                        shown = true
                        raised++
                        navigator.player.expand()
                    },
                    onClose = ::closePopOut,
                )
            }
        }
    }
    Window(
        onCloseRequest = {
            // Closed while something plays, the sound goes on from the tray, as a music app does; else it quits.
            if (tray && trayIcon != null && now.playing) {
                shown = false
                if (!toldTray) {
                    alerts.tell("Blazix is still playing", if (Computer.windows) "It's in the tray by the clock. Quit from there." else "It's in the tray at the top of the screen. Quit from there.")
                    toldTray = true
                }
            } else {
                quit()
            }
        },
        visible = shown,
        title = "Blazix",
        icon = remember { mark() },
        state = window,
        onKeyEvent = { event ->
            event.type == KeyEventType.KeyDown && when {
                // Ctrl+V with no box to type in opens the link copied.
                event.key == Key.V && event.isCtrlPressed -> openGiven(runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String }.getOrNull())
                else -> keys(event, navigator, services.playback)
            }
        },
    ) {
        val look by appearance.appearance.collectAsState()
        BlazixTheme(appearance = look.forThisComputer(), systemIsDark = isSystemInDarkTheme()) {
            // The mouse's own back button steps back, as in a browser.
            // Brought to the front when a later start hands over a link.
            LaunchedEffect(raised) {
                if (raised == 0) return@LaunchedEffect
                if (window.isMinimized) window.isMinimized = false
                // The window itself, not its state, which shares its name here.
                this@Window.window.toFront()
                this@Window.window.requestFocus()
            }
            // Never drawn smaller than can be used, however the desktop sizes it.
            LaunchedEffect(Unit) { this@Window.window.minimumSize = java.awt.Dimension(SMALLEST_WIDTH, SMALLEST_HEIGHT) }
            LaunchedEffect(fullscreen) {
                if (fullscreen) {
                    if (window.placement != WindowPlacement.Fullscreen) before = window.placement
                    window.placement = WindowPlacement.Fullscreen
                } else if (window.placement == WindowPlacement.Fullscreen) {
                    // Compose lets go of full screen only on its way to a floating window: going back to filling
                    // the screen, it would stay over everything with its title bar gone, so it lets go here first.
                    val device = this@Window.window.graphicsConfiguration?.device
                    if (device?.fullScreenWindow == this@Window.window) device.fullScreenWindow = null
                    window.placement = before
                }
            }
            val dropped = remember {
                object : DragAndDropTarget {
                    override fun onDrop(event: DragAndDropEvent): Boolean =
                        openGiven(runCatching { event.awtTransferable.getTransferData(DataFlavor.stringFlavor) as String }.getOrNull())
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .onPointerEvent(PointerEventType.Press) { event -> if (event.button?.index == MOUSE_BACK) navigator.back() }
                    // A link dragged from a browser and let go over the window opens.
                    .dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropped),
            ) {
                // A computer's screen is read from further off than a phone's, so every word is a little larger here.
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides remember(density) { Density(density.density, density.fontScale * LARGER_WORDS) }) {
                    BlazixApp(services, navigator)
                }
                said?.let { words -> Said(words) { said = null } }
                if (pickingOutput && playback != null) OutputDialog(playback) { pickingOutput = false }
                if (linksShown) LinksDialog(onCopy = {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(LinkHandler.BOOKMARK), null)
                    said = "Copied: make a bookmark with it as the address"
                }) { linksShown = false }
                val update by updates.found.collectAsState()
                update?.let { found ->
                    ConfirmDialog(
                        "Blazix ${found.version} is out",
                        found.notes.ifBlank { "A new version is ready to download." },
                        "Download",
                        onConfirm = {
                            openInBrowser(found.download)
                            updates.later()
                        },
                        onDismiss = updates::later,
                        dismiss = "Later",
                    )
                }
            }
        }
    }
}

/** Starts fetching the picture at [url] into the pictures kept, so it shows at once when it's asked for. */
private fun fetchPicture(url: String) {
    val context = coil3.PlatformContext.INSTANCE
    // At its own size, as the player asks for it, so the player finds this copy rather than reading it again.
    coil3.SingletonImageLoader.get(context).enqueue(coil3.request.ImageRequest.Builder(context).data(url).size(coil3.size.Size.ORIGINAL).build())
}

/** The card picture wide enough to stand in for the video in a big player without looking blurry. */
private const val SHARP_COVER_WIDTH = 640

/** Opens [url] in the computer's browser, through the desktop's own opener where Java can't. */
private fun openInBrowser(url: String) {
    val opened = runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }.isSuccess
    if (!opened && Computer.linux) Computer.run("xdg-open", url)
}

/** How to send videos from the browser to Blazix: a bookmark to make, and its address to copy. */
@Composable
private fun LinksDialog(onCopy: () -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        androidx.compose.foundation.layout.Column(
            Modifier.width(520.dp).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            Text("Open videos from your browser", style = Blazix.type.heading)
            Text(
                "Browsers keep YouTube's links to themselves, so add a button to your browser instead. Copy it below, " +
                    "make a new bookmark in your browser's bookmarks bar, and paste it as the bookmark's address. Name it Open in Blazix.",
                style = Blazix.type.body.copy(color = Blazix.colors.muted),
            )
            Text(
                "Then, on any video or short on youtube.com, click it: the video pauses there and opens in Blazix from the same moment. " +
                    "The first time, the browser asks whether to open Blazix; tick Always.",
                style = Blazix.type.body.copy(color = Blazix.colors.muted),
            )
            Text("You can also paste a link with Ctrl+V, or drag one onto Blazix.", style = Blazix.type.caption)
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.End), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Text("Close", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onClose).padding(horizontal = 14.dp, vertical = 10.dp))
                Text("Copy the button", style = Blazix.type.label.copy(color = Blazix.colors.ground), modifier = Modifier.clip(BlazixShapes.pill).background(Blazix.colors.accent).clickable(onClick = onCopy).padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

/** The computer's sound outputs to choose from, the one in use ticked. */
@Composable
private fun OutputDialog(playback: VlcPlayback, onClose: () -> Unit) {
    val outputs = remember { playback.outputs() }
    var using by remember { mutableStateOf(playback.output()) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        androidx.compose.foundation.layout.Column(
            Modifier.width(440.dp).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(vertical = 16.dp),
        ) {
            Text("Sound output", style = Blazix.type.heading, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            if (outputs.isEmpty()) Text("No sound outputs were found.", style = Blazix.type.caption, modifier = Modifier.padding(20.dp))
            outputs.forEach { (id, name) ->
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().clickable {
                        playback.useOutput(id)
                        using = id
                        onClose()
                    }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = Blazix.type.body.copy(color = Blazix.colors.text), modifier = Modifier.weight(1f))
                    if (id == using) androidx.compose.material3.Icon(BlazixIcons.Check, "In use", tint = Blazix.colors.accent)
                }
            }
        }
    }
}

/** [words] in a dark pill at the foot of the window for a few seconds, then gone. */
@Composable
private fun BoxScope.Said(words: String, onGone: () -> Unit) {
    LaunchedEffect(words) {
        delay(SAID_MS)
        onGone()
    }
    Text(
        words,
        style = Blazix.type.label.copy(color = Color.White),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).clip(BlazixShapes.pill)
            .background(Color(0xE6202020)).padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

private const val SAID_MS = 3000L

/** How much larger words are on a computer than the sizes the shared screens name. */
private const val LARGER_WORDS = 1.12f

/** The look chosen, with nothing moving between screens on a weak computer. */
private fun Appearance.forThisComputer(): Appearance = if (Computer.weak) copy(motion = MotionLevel.Off) else this

/** How long after the window or the player last changed it is kept. */
private const val KEEP_AFTER_MS = 800L

/** The smallest window, a phone's width across, that is kept and that the window can be made: less shows nothing useful. */
private const val SMALLEST_WIDTH = 360
private const val SMALLEST_HEIGHT = 320

private fun usable(width: Int, height: Int) = width >= SMALLEST_WIDTH && height >= SMALLEST_HEIGHT

/**
 * The keys a video player answers on a computer, as the service's site has them: Space or K plays and pauses,
 * the arrows jump five seconds and J and L ten, Ctrl with the arrows to the chapter before or after, , and . a
 * picture at a time, < and > the speed, 0 to 9 a share of the way through, Home and End, ↑ and ↓ the sound, F full
 * screen, T theater mode, I the small player, C captions, M sound off, Shift with N or P the next or the one before,
 * and the keyboard's own media keys. On the Shorts screen ↑ and ↓ move to the previous short and the next. / goes to
 * the search and ? lists the keys; Escape leaves full screen, or steps back. A key typed into a box stays there: see
 * keepsTypedKeys.
 */
private fun keys(event: KeyEvent, navigator: Navigator, playback: Playback): Boolean {
    val sheet = navigator.player
    val key = event.key
    when {
        key == Key.Slash && event.isShiftPressed -> navigator.keysShown = true
        key == Key.Slash -> navigator.searchFocusAsked++
        key == Key.Escape && navigator.shortsFullscreen -> navigator.shortsFullscreen = false
        key == Key.Escape && sheet.fullComments -> sheet.fullComments = false
        key == Key.Escape -> if (sheet.fullscreen) sheet.fullscreen = false else navigator.back()
        // F over the short videos fills the screen with them, as it does with a video.
        key == Key.F && navigator.shortPlaying != null && !sheet.expanded -> navigator.shortsFullscreen = !navigator.shortsFullscreen
        else -> null
    }?.let { return true }
    // Over the short videos, with no video open on top of them, ↑ and ↓ go to the previous short and the next.
    if ((key == Key.DirectionUp || key == Key.DirectionDown) && !sheet.expanded && !sheet.fullscreen &&
        navigator.arrowToShorts(if (key == Key.DirectionUp) -1 else 1)
    ) {
        return true
    }
    if (sheet.video == null) return false
    val now = playback.state.value
    val length = now.durationMs
    // Keys that would mean something else elsewhere act on the video only while it is open.
    val open = sheet.expanded || sheet.fullscreen
    when {
        key == Key.Spacebar || key == Key.K || key == Key.MediaPlayPause -> playback.toggle()
        key == Key.MediaPlay -> playback.play()
        key == Key.MediaPause || key == Key.MediaStop -> playback.pause()
        key == Key.MediaNext || (key == Key.N && event.isShiftPressed) -> if (sheet.next != null) sheet.advance() else return false
        key == Key.MediaPrevious || (key == Key.P && event.isShiftPressed) -> if (sheet.hasPrevious) sheet.previous() else playback.seekTo(0)
        key == Key.DirectionLeft && event.isCtrlPressed -> sheet.chapters.lastOrNull { it.startMs < now.positionMs - CHAPTER_GRACE_MS }?.let { playback.seekTo(it.startMs) } ?: playback.seekTo(0)
        key == Key.DirectionRight && event.isCtrlPressed -> sheet.chapters.firstOrNull { it.startMs > now.positionMs }?.let { playback.seekTo(it.startMs) } ?: return false
        key == Key.DirectionLeft -> playback.seekTo(now.positionMs - SMALL_JUMP_MS)
        key == Key.DirectionRight -> playback.seekTo(now.positionMs + SMALL_JUMP_MS)
        key == Key.J -> playback.seekTo(now.positionMs - BIG_JUMP_MS)
        key == Key.L -> playback.seekTo(now.positionMs + BIG_JUMP_MS)
        key == Key.Comma && event.isShiftPressed -> playback.setSpeed((now.speed - SPEED_STEP).coerceAtLeast(SLOWEST))
        key == Key.Period && event.isShiftPressed -> playback.setSpeed((now.speed + SPEED_STEP).coerceAtMost(FASTEST))
        key == Key.Comma && !now.playing -> playback.stepFrame(forward = false)
        key == Key.Period && !now.playing -> playback.stepFrame(forward = true)
        open && key in TENTHS && length > 0 -> playback.seekTo(length * TENTHS.indexOf(key) / 10)
        open && key == Key.MoveHome -> playback.seekTo(0)
        open && key == Key.MoveEnd && length > 0 -> playback.seekTo(length - END_MS)
        open && key == Key.DirectionUp -> sheet.setLoudness(sheet.volume + VOLUME_STEP, playback)
        open && key == Key.DirectionDown -> sheet.setLoudness(sheet.volume - VOLUME_STEP, playback)
        key == Key.F -> sheet.fullscreen = !sheet.fullscreen
        key == Key.T -> if (!sheet.fullscreen) sheet.theater = !sheet.theater
        key == Key.I -> if (sheet.expanded) sheet.minimize() else sheet.expand()
        key == Key.P && !event.isShiftPressed -> sheet.poppedOut = !sheet.poppedOut
        key == Key.C -> sheet.captions = !sheet.captions
        key == Key.M -> playback.setMuted(!now.muted)
        else -> return false
    }
    return true
}

/**
 * The mouse's own back button, by the number Java gives it. On Linux, scrolling sideways counts as two buttons ahead
 * of the side ones, so the side ones come two later, and the number the back button has elsewhere is a sideways
 * scroll there: a touchpad's scroll that drifted a little sideways stepped back, out of a search's results to Home.
 */
private val MOUSE_BACK = if (Computer.linux) 5 else PointerButton.Back.index

/** The digit keys, 0 to 9, each the share of the way through it jumps to. */
private val TENTHS = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private const val CHAPTER_GRACE_MS = 2_000L
private const val SPEED_STEP = 0.25f
private const val SLOWEST = 0.25f
private const val FASTEST = 2f
private const val END_MS = 5_000L
private const val VOLUME_STEP = 0.05f

private const val SMALL_JUMP_MS = 5_000L
private const val BIG_JUMP_MS = 10_000L

/** The flame and play, for the title bar, the task bar and the window switcher. */
private fun mark(): Painter? =
    Thread.currentThread().contextClassLoader?.getResourceAsStream("icons/blazix.png")
        ?.use { BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }

/** The player when VLC's engine is missing: everything else works, and the player says how to put it right. */
private object WithoutVlc : Playback by NoPlayback {
    private val missing = MutableStateFlow(PlayerState(problem = "The video player that comes with Blazix is missing. Install Blazix again."))
    override val state: StateFlow<PlayerState> = missing

    override fun load(id: String, startSeconds: Long, loop: Boolean) {
        missing.value = missing.value.copy(id = id)
    }

    @Composable
    override fun Picture(modifier: Modifier, fill: Boolean) {
        Box(modifier, contentAlignment = Alignment.Center) { Text(missing.value.problem.orEmpty(), textAlign = TextAlign.Center) }
    }
}

/** The app, the computer and the language, for the problem report. */
private fun computerAbout(): Map<String, String> =
    linkedMapOf(
        "App" to "Blazix ${System.getProperty("jpackage.app-version") ?: "from source"} (computer)",
        "Device" to "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})",
        "Java" to System.getProperty("java.version"),
        "Memory" to "${Runtime.getRuntime().maxMemory() shr 20} MB for Blazix",
        "Language and region" to java.util.Locale.getDefault().toString(),
    )
