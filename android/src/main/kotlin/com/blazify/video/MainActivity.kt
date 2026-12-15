package com.blazify.video

import com.blazify.video.ui.frame.AppFront
import com.blazify.video.core.net.Diagnostics
import android.Manifest
import com.blazify.video.core.music.SongAnswer
import com.blazify.video.core.music.SongOutcome
import com.blazify.video.recognition.SongListener
import kotlinx.coroutines.CompletableDeferred
import android.app.PictureInPictureParams
import com.blazify.video.ui.frame.AppLock
import android.os.CancellationSignal
import android.hardware.biometrics.BiometricPrompt
import android.hardware.biometrics.BiometricManager
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.media.MediaRouter2
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.OrientationEventListener
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.compose.PlayerSurface
import com.blazify.video.core.Engine
import com.blazify.video.core.service.DoorAttempt
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.streams
import com.blazify.video.core.settings.LeaveAction
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.ui.frame.AutoBackup
import com.blazify.video.ui.frame.BlazixApp
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixTheme
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.blazify.video.ui.blocks.rememberPictureSeed
import com.blazify.video.core.look.ColorSource
import android.media.AudioDeviceInfo
import com.blazify.video.ui.frame.Tab

class MainActivity : ComponentActivity() {

    private val playback get() = app.playback
    private val navigator = Navigator()
    private var inPictureInPicture by mutableStateOf(false)
    private var session: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // How the screen may turn follows what is showing: a video's page, full screen, or the rest of the app.
        lifecycleScope.launch {
            snapshotFlow { Triple(navigator.player.video != null, navigator.player.expanded, navigator.player.fullscreen) }.collect { (_, _, full) ->
                fullscreen(full)
            }
        }
        // Opened from a link: the video, playlist or channel opens over Home. Only once, not again after a rotation.
        if (savedInstanceState == null) openLinkIn(intent)
        AppLock.opened(app.preferences.current)
        val app = app
        lifecycleScope.launch(Dispatchers.Default) { app.engine.warmUp() }
        // A newer Blazix, looked for once a day, a little after opening so it never slows the first screen.
        app.updater?.let { updater ->
            lifecycleScope.launch {
                delay(UPDATE_LOOK_DELAY_MS)
                updater.lookIfDue()
            }
        }
        // Whether leaving opens the picture-in-picture window depends on something playing.
        lifecycleScope.launch { playback.state.map { it.playing }.distinctUntilChanged().collect { refreshPictureInPicture() } }
        // The screen stays on while a video plays with its sound, as it should for watching; a silent preview doesn't hold it.
        lifecycleScope.launch {
            playback.state.map { it.playing && !it.muted }.distinctUntilChanged().collect { watching ->
                if (watching) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        lifecycleScope.launch { snapshotFlow { shortShowing }.collect { refreshPictureInPicture() } }
        // A video closed: the home screen widgets show where it was left, or what is next to continue.
        lifecycleScope.launch {
            snapshotFlow { navigator.player.video != null }.distinctUntilChanged().drop(1).collect { open -> if (!open) HomeWidgets.refresh(this@MainActivity) }
        }
        // A fresh start opens on the tab chosen in Look & feel, unless a link says where to go.
        if (savedInstanceState == null && intent?.data == null) {
            val start = Tab.entries.firstOrNull { it.name == app.preferences.current.startTab }
            if (start != null && start != Tab.Home && start.name !in app.appearance.current.hiddenTabs) navigator.select(start)
        }
        setContent {
            val wallpaper = remember { wallpaperSeed(this) }
            val look by app.appearance.appearance.collectAsState()
            // Colours from what's playing: the video's picture gives them, kept while short videos are swiped
            // through so they don't flash at every one, and the accent again once nothing plays.
            val playingId by remember { playback.state.map { it.id }.distinctUntilChanged() }.collectAsState(null)
            var artworkId by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(playingId) {
                val id = playingId
                if (id == null) artworkId = null else if (id != navigator.shortPlaying) artworkId = id
            }
            val artwork = rememberPictureSeed(artworkId?.takeIf { look.colorSource == ColorSource.Artwork }?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" })
            LaunchedEffect(artwork) { artwork?.let { Diagnostics.info("look", "colours from the playing video: #${(it and 0xFFFFFF).toString(16).padStart(6, '0')}") } }
            BlazixTheme(appearance = look, artworkSeed = artwork, wallpaperSeed = wallpaper) {
                SystemBarIcons(dark = Blazix.colors.isDark)
                BackHandler(enabled = navigator.canGoBack) { navigator.back() }
                // Locked, going back leaves the app rather than moving about under the cover.
                BackHandler(enabled = AppLock.locked) { moveTaskToBack(true) }
                run {
                    val services = remember {
                        Services(
                            app.engine, app.appearance, app.library, app.account, app.preferences, app.pagePlayback,
                            sponsors = app.sponsors.also { skip ->
                                skip.skipsIn = { id ->
                                    id != navigator.shortPlaying && navigator.player.video?.channelId !in app.preferences.current.sponsorOffChannels
                                }
                            },
                            notes = app.notes,
                            autoSpeed = app.autoSpeed,
                            wallpaperAvailable = wallpaper != null,
                            signInPage = { onSignedIn, _ -> SignInPage(onSignedIn) },
                            forgetSignIn = ::forgetSignInPage,
                            share = ::share,
                            saveToPhone = { id ->
                                val item = app.downloads.items.value.firstOrNull { it.id == id }
                                if (item != null) {
                                    Toast.makeText(this, "Saving a copy to your phone…", Toast.LENGTH_SHORT).show()
                                    lifecycleScope.launch {
                                        val saved = DownloadExport.save(this@MainActivity, item)
                                        val where = if (item.audioOnly) "Music › Blazix" else "Movies › Blazix"
                                        Toast.makeText(this@MainActivity, if (saved) "Saved to $where" else "Couldn't save a copy of this download", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            saveFrame = { title ->
                                FrameSaver.save(this, title) { saved ->
                                    Toast.makeText(this, if (saved) "Frame saved to Pictures › Blazix" else "Couldn't save the frame", Toast.LENGTH_SHORT).show()
                                }
                            },
                            fullscreen = ::fullscreen,
                            popupAllowed = { PopupService.allowed(this) },
                            allowPopup = ::allowPopup,
                            downloads = app.downloads,
                            dataUsage = app.dataUsage,
                            listen = ::listen,
                            identifySong = ::identifySong,
                            brightness = ::changeBrightness,
                            volume = ::changeVolume,
                            linkSettings = ::openLinkSettings.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                            pictureMoved = ::pictureMoved,
                            openFile = ::openFile,
                            saveFile = ::saveFile,
                            say = { words -> Toast.makeText(this, words, Toast.LENGTH_SHORT).show() },
                            autoBackup = object : AutoBackup {
                                override val status = AutoBackupWork.status
                                override fun every(days: Int) = backUpEvery(days)
                                override fun pickFolder() = pickBackupFolder(app.preferences.current.autoBackupDays)
                            },
                            appIcon = app.appIcons,
                            unlock = ::unlock,
                            canLock = { getSystemService(KeyguardManager::class.java).isDeviceSecure },
                            openElsewhere = ::openElsewhere,
                            together = app.together,
                            uploadAlerts = ::uploadAlerts,
                            reminders = app.reminders,
                            inbox = app.inbox,
                            askToNotify = ::askToNotifyIfNeeded,
                            outputPicker = ::pickOutput,
                            casting = app.casting,
                            searchCast = app.castFinder::search,
                            offlinePicks = { on ->
                                OfflinePicksWork.schedule(this, on)
                                if (on) lifecycleScope.launch { OfflinePicksWork.refresh(this@MainActivity) }
                            },
                            refreshPicks = { lifecycleScope.launch { OfflinePicksWork.refresh(this@MainActivity) } },
                            meteredNetwork = { app.metered.value },
                            connected = app.connected,
                            showing = onScreen,
                            deviceAbout = ::deviceAbout,
                            updates = app.updater,
                            starPrompt = app.starPrompt,
                        )
                    }
                    // In the system's floating window only the video shows: the same one, so it never goes black.
                    BlazixApp(services, navigator, pictureInPicture = inPictureInPicture)
                }
            }
        }
    }

    /**
     * Asks for the phone's own lock: face or fingerprint where it has them, the screen lock
     * otherwise, and says whether it was passed.
     */
    private fun unlock(onDone: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val ask = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Unlock Blazix", null)
                ?: return onDone(true)
            unlocking = onDone
            confirmLock.launch(ask)
            return
        }
        val prompt = BiometricPrompt.Builder(this).setTitle("Unlock Blazix")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            prompt.setDeviceCredentialAllowed(true)
        }
        // Should the phone refuse to ask at all, the app stays as it was rather than closing.
        runCatching {
            prompt.build().authenticate(
                CancellationSignal(),
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onDone(true)
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onDone(false)
                },
            )
        }.onFailure { onDone(false) }
    }

    /** Offers the video to the player apps on the phone, through the system's own choice of app. */
    private fun openElsewhere(url: String, title: String?) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*").putExtra(Intent.EXTRA_TITLE, title).putExtra("title", title)
        runCatching { startActivity(Intent.createChooser(view, "Open with")) }
            .onFailure { Toast.makeText(this, "There's no other player on this phone", Toast.LENGTH_SHORT).show() }
    }

    private var unlocking: ((Boolean) -> Unit)? = null
    private val confirmLock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        unlocking?.invoke(result.resultCode == RESULT_OK)
        unlocking = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLinkIn(intent)
    }

    /** When a home screen widget or shortcut last asked for one of the app's places, which the player then keeps out of the way of. */
    private var placeAskedAt = 0L
    private val placeJustAsked: Boolean get() = System.currentTimeMillis() - placeAskedAt < PLACE_ASKED_MS

    /**
     * Opens the link another app sent, whether opened as a link or shared as words with one in them,
     * or one of the app's own places, from a shortcut or widget on the home screen.
     */
    private fun openLinkIn(intent: Intent?) {
        // A new video alert tapped is read, in the bell's list too.
        intent?.getStringExtra(UploadAlerts.FROM_ALERT)?.let(app.inbox::markRead)
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        if (navigator.openPlace(text, app.appearance.current.hiddenTabs)) {
            // A place rather than a video, such as Search from a widget: the player steps down so the place
            // shows, and stays down as the app comes back from the floating window.
            if (!text.startsWith("blazix://watch")) {
                placeAskedAt = System.currentTimeMillis()
                navigator.player.minimize()
            }
            return
        }
        val link = Regex("""https?://\S+""").find(text)?.value ?: text
        if (!navigator.openLink(link)) {
            Toast.makeText(this, "There's no video link in that", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        // With the lock on, the list of recent apps shows the app blank rather than what was on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!app.preferences.current.appLock)
        // Back in the app, all of it shows again, should a window it asked for never have opened.
        if (!isInPictureInPictureMode) inPictureInPicture = false
        // The popup permission or the setting may have changed while away.
        refreshPictureInPicture()
        // Back from letting Blazix install apps, the update carries on.
        app.updater?.cameBack()
        takingTouches = true
        followHolding()
    }

    override fun onPause() {
        takingTouches = false
        followHolding()
        super.onPause()
    }

    /** Whether the app is in front and taking touches, between [onResume] and [onPause]. */
    private var takingTouches = false
    private var holdingFollowed = false

    /**
     * Follows how the phone is held only while it can change something: in full screen, or after full screen was
     * left by hand while sideways ([held]). The rest of the time the motion sensor is left alone.
     */
    private fun followHolding() {
        val wanted = takingTouches && (navigator.player.fullscreen || keepUpright) && turning.canDetectOrientation()
        if (wanted == holdingFollowed) return
        holdingFollowed = wanted
        if (wanted) turning.enable() else turning.disable()
    }

    /** Tablets turn freely; phones stay upright outside a video, as the app is laid out for them. */
    private val tablet: Boolean get() = resources.configuration.smallestScreenWidthDp >= 600

    /**
     * In full screen, the phone's own turning decides: turning it upright leaves full screen. True when
     * turning it sideways went full screen, or, after the button or a swipe did, once it is held sideways
     * with the phone's auto-rotate on. Otherwise full screen stays sideways until it is left by hand.
     */
    private var followTurning = false

    /**
     * Full screen was left by hand while the phone was held sideways: the screen stays upright until the
     * phone is held upright too, or it would go straight back to full screen.
     */
    private var keepUpright = false

    /**
     * Asks for the way the screen may turn now, as the service's own app does. On a video's page it turns
     * as the phone's auto-rotate setting and the system's own reading of how the phone is held say, so it
     * never turns with auto-rotate off or for a phone lying flat; turned sideways there, the video goes full
     * screen ([onConfigurationChanged]). Full screen from the button or a swipe is sideways whatever the
     * setting. The rest of the app stays upright on phones.
     */
    private fun turnScreen() {
        val player = navigator.player
        val wanted = when {
            tablet -> if (player.fullscreen) ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            player.fullscreen -> if (followTurning) ActivityInfo.SCREEN_ORIENTATION_USER else ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
            player.video != null && player.expanded && !keepUpright -> ActivityInfo.SCREEN_ORIENTATION_USER
            else -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
        }
        if (requestedOrientation != wanted) requestedOrientation = wanted
        followHolding()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isInPictureInPictureMode || tablet) return
        val player = navigator.player
        val sideways = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        when {
            // The system turned the screen sideways on a video's page: the video takes the whole screen.
            sideways && !player.fullscreen && player.video != null && player.expanded -> {
                followTurning = true
                player.fullscreen = true
            }
            // And turned back upright: back to the page.
            !sideways && player.fullscreen && followTurning -> player.fullscreen = false
        }
    }

    private enum class Held { Upright, Sideways }

    // How the phone is held, and the check that it is still held so a moment later.
    private var heldNow: Held? = null
    private var holdCheck: Job? = null

    /**
     * Only lets the system's turning take over again, never turns the screen itself: after full screen from
     * the button, once the phone is held sideways; after full screen is left by hand, once it is upright.
     * A phone lying flat has no reading, and a way of holding it only counts once kept for [HOLD_MS]. The
     * system says only when the angle changes, so a steady hand is checked again after that wait.
     */
    private val turning by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                val now = when (degrees) {
                    ORIENTATION_UNKNOWN -> null
                    in 0..30, in 330..359 -> Held.Upright
                    in 60..120, in 240..300 -> Held.Sideways
                    else -> return
                }
                if (now == heldNow) return
                heldNow = now
                holdCheck?.cancel()
                if (now == null) return
                holdCheck = lifecycleScope.launch {
                    delay(HOLD_MS)
                    if (heldNow == now) held(now)
                }
            }
        }
    }

    private fun held(way: Held) {
        val player = navigator.player
        when (way) {
            Held.Sideways -> if (player.fullscreen && !followTurning && rotationAllowed()) {
                followTurning = true
                turnScreen()
            }
            Held.Upright -> if (keepUpright) {
                keepUpright = false
                turnScreen()
            }
        }
    }

    private fun rotationAllowed() = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    /** Whether the app's window is on screen, for what reads only while the person can see it, such as a live chat. */
    private val onScreen = kotlinx.coroutines.flow.MutableStateFlow(false)

    override fun onStart() {
        super.onStart()
        onScreen.value = true
        AppLock.cameBack(app.preferences.current, System.currentTimeMillis())
        // Back in the app: the popup player gives way to the app's own, and the picture comes back, unless
        // on-the-go mode is open, which plays the sound only.
        // Back from the popup player, the video carries on in the full player too.
        if (PopupService.hide(this) && navigator.player.video != null && !placeJustAsked) navigator.player.expand()
        if (!navigator.player.onTheGo && !navigator.player.soundOnly) playback.soundOnly(false)
        // A video paused while away, its links grown too old meanwhile, is found afresh, still paused.
        playback.cameBack()
        // TVs and speakers on the Wi-Fi are followed while the app is in front.
        app.castFinder.start()
        Diagnostics.back()
        AppFront.cameBack()
        // A backup by itself is made when one is due, and its row says how it went.
        lifecycleScope.launch(Dispatchers.Default) {
            AutoBackupWork.refresh(this@MainActivity)
            AutoBackupWork.backUp(this@MainActivity)
        }
        // Connecting to the playback service starts it, so playing carries on when the app is left.
        if (session == null) {
            session = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        }
    }

    /** The person pressed Home or switched apps: the video goes where Settings say. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if ((navigator.player.video == null && !shortShowing) || !playback.state.value.playing) return
        when (app.preferences.current.onLeave) {
            LeaveAction.Popup -> if (PopupService.allowed(this)) PopupService.show(this) else enterPictureInPicture()
            LeaveAction.PictureInPicture -> enterPictureInPicture()
            LeaveAction.Background, LeaveAction.Pause -> Unit
        }
    }

    private fun enterPictureInPicture() {
        // From Android 12 the system starts the window itself as the app is left, growing it out of the
        // video, when it was told to in time; otherwise, and always from the mini player, the app asks here.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && autoEntering) return
        // Only the video from here on, before the window is made small: the system can size the app to the
        // window before saying it is one, and the app would draw its first frame there as the full app.
        inPictureInPicture = true
        val entered = runCatching { enterPictureInPictureMode(pictureInPictureParams()) }.getOrDefault(false)
        if (!entered) inPictureInPicture = false
    }

    /** Whether the system was last told to open picture in picture by itself when the app is left. */
    private var autoEntering = false

    /** Where the video rests in the window, kept for the next picture-in-picture window to grow out of. */
    private var pictureRect: Rect? = null

    private fun pictureMoved(bounds: androidx.compose.ui.geometry.Rect) {
        val rect = Rect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
        if (rect == pictureRect) return
        pictureRect = rect
        refreshPictureInPicture()
    }

    /** A short video plays on the screen of short videos, with no other video open. */
    private val shortShowing: Boolean get() = navigator.player.video == null && navigator.shortPlaying != null

    /** The video is put away as the mini player, rather than open on its page or full screen, or a short video. */
    private val tucked: Boolean get() = !navigator.player.expanded && !navigator.player.fullscreen && !shortShowing

    /**
     * Where the window grows out of: the video, at its own shape, where it rests. The system only grows the
     * window out of a part of the screen bigger than the window, and the mini player is smaller, so from
     * there the window isn't grown as the app is left: that shows the app's icon on a blank window, or a
     * slice of whatever is in the middle of the screen, until the video draws. The app goes away as it
     * always does instead, and the window opens a moment later with the video already in it.
     */
    private fun pictureSource(): Rect? =
        if (shortShowing) window.decorView.takeIf { it.width > 0 && it.height > 0 }?.let { videoIn(Rect(0, 0, it.width, it.height)) }
        else pictureRect?.let(::videoIn)

    /** The part of [area] the video covers when shown whole in it, at the video's own shape. */
    private fun videoIn(area: Rect): Rect {
        val size = playback.player.videoSize
        if (size.width <= 0 || size.height <= 0 || area.isEmpty) return area
        val ratio = size.width * size.pixelWidthHeightRatio / size.height
        return if (ratio > area.width().toFloat() / area.height()) {
            val height = (area.width() / ratio).roundToInt()
            val top = area.top + (area.height() - height) / 2
            Rect(area.left, top, area.right, top + height)
        } else {
            val width = (area.height() * ratio).roundToInt()
            val left = area.left + (area.width() - width) / 2
            Rect(left, area.top, left + width, area.bottom)
        }
    }

    /** True when leaving the app should open the picture-in-picture window. */
    private fun wantsPictureInPicture(): Boolean {
        if ((navigator.player.video == null && !shortShowing) || !playback.state.value.playing) return false
        return when (app.preferences.current.onLeave) {
            LeaveAction.PictureInPicture -> true
            LeaveAction.Popup -> !PopupService.allowed(this)
            LeaveAction.Background, LeaveAction.Pause -> false
        }
    }

    /** The window's shape and where it starts from: the video's own place, so it opens without a jump. */
    private fun pictureInPictureParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
        val rect = pictureSource()?.takeIf { it.width() > 0 && it.height() > 0 }
        val ratio = rect?.let { it.width().toFloat() / it.height() }?.coerceIn(MIN_PIP_RATIO, MAX_PIP_RATIO) ?: (16f / 9f)
        builder.setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
        rect?.let { builder.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            autoEntering = wantsPictureInPicture() && !tucked
            builder.setAutoEnterEnabled(autoEntering)
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    /** Hands the system the latest window settings: whenever playing starts or stops, or the video settles somewhere new. */
    private fun refreshPictureInPicture() {
        runCatching { setPictureInPictureParams(pictureInPictureParams()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture = isInPictureInPictureMode
        // The floating window was closed rather than opened back into the app.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) playback.pause()
        // Opened back into the app, the video comes back in the full player, as in the service's app,
        // not the mini player it may have been in.
        if (!isInPictureInPictureMode && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && navigator.player.video != null && !placeJustAsked) {
            navigator.player.expand()
        }
    }

    /** The app and the device, for the problem report. */
    private fun deviceAbout(): Map<String, String> {
        val metrics = resources.displayMetrics
        val stat = android.os.StatFs(filesDir.path)
        val memory = android.app.ActivityManager.MemoryInfo().also { getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(it) }
        return linkedMapOf(
            "App" to "Blazix ${app.versionName()} (build ${app.versionCode()}, ${packageName})",
            "Device" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Screen" to "${metrics.widthPixels}×${metrics.heightPixels} px at ${metrics.densityDpi} dpi",
            "Storage free" to "${stat.availableBytes shr 20} MB",
            "Memory" to "${memory.availMem shr 20} MB free of ${memory.totalMem shr 20} MB${if (memory.lowMemory) ", low" else ""}",
            "Language and region" to "${java.util.Locale.getDefault()}",
            "Video decoders" to deviceVideoCodecs().joinToString { it.name },
            "HDR" to deviceHdrCodecs(this).let { codecs -> if (codecs.isEmpty()) "no HDR on this phone" else "plays on this phone, in ${codecs.joinToString { it.name }}" },
        )
    }

    override fun onStop() {
        onScreen.value = false
        app.castFinder.stop()
        if (!isChangingConfigurations) AppLock.left(System.currentTimeMillis())
        // A new home screen icon goes on only once the app is out of sight, as changing it closes the app.
        if (!isChangingConfigurations && !isInPictureInPictureMode) app.appIcons.applyChosen()
        if (!isChangingConfigurations) AppShortcuts.refresh(this, app.library.current)
        // The library is written away from the screen's thread; whatever is still waiting is written now.
        if (!isChangingConfigurations) app.library.saveNow()
        // The home screen widgets show where the video was left, as the person goes back to them.
        if (!isChangingConfigurations) HomeWidgets.refresh(this)
        if (!isChangingConfigurations) Diagnostics.left()
        if (app.preferences.current.onLeave == LeaveAction.Pause && !isChangingConfigurations) playback.pause()
        // Left to keep playing the sound, with no window showing the picture: only the sound is fetched. Asked
        // to play on only with headphones or a speaker, and with none connected, it pauses instead.
        if (app.preferences.current.onLeave == LeaveAction.Background && !isChangingConfigurations && !isInPictureInPictureMode) {
            if (app.preferences.current.backgroundOnlyWithHeadphones && !listeningPrivately()) {
                if (playback.state.value.playing) Diagnostics.info("player", "paused on leaving: no headphones or speaker connected")
                playback.pause()
            } else {
                playback.soundOnly(true)
            }
        } else if (!isChangingConfigurations && !isInPictureInPictureMode && !PopupService.open && !screenOn()) {
            // The screen turned off or locked over the app's own player, with no small window to show the picture
            // either: only the sound is fetched until the app is seen again, as [onStart] turns the picture back on.
            playback.soundOnly(true)
        }
        super.onStop()
    }

    /** Whether the screen is on, as opposed to turned off or gone to sleep. */
    private fun screenOn(): Boolean = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false

    /** Whether the sound goes to headphones, a car, a speaker or another device, rather than the phone's own speaker. */
    private fun listeningPrivately(): Boolean {
        val audio = getSystemService(AudioManager::class.java) ?: return false
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in ELSEWHERE }
    }

    override fun onDestroy() {
        session?.let(MediaController::releaseFuture)
        session = null
        super.onDestroy()
    }

    private fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    /** Full screen turns the device sideways and hides the system bars; leaving it puts both back. */
    /** Whether the system bars were last hidden for full screen. */
    private var barsHidden = false

    /** Full screen on or off, however it came: the screen's turning and the system bars follow. */
    private fun fullscreen(on: Boolean) {
        if (on == barsHidden) {
            turnScreen()
            return
        }
        barsHidden = on
        if (!on) {
            // Left by hand while the screen is sideways: upright until the phone is too, or it would go straight
            // back to full screen. Left by turning the phone upright, the screen already is.
            keepUpright = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && !tablet
            followTurning = false
        }
        turnScreen()
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Changes this window's brightness, starting from the system's own level. */
    private fun changeBrightness(change: Float): Float {
        val now = window.attributes.screenBrightness.takeIf { it >= 0 }
            ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        val next = (now + change).coerceIn(0.01f, 1f)
        window.attributes = window.attributes.apply { screenBrightness = next }
        return next
    }

    /** Changes the media volume, in the steps the device has. */
    private fun changeVolume(change: Float): Float {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        // The fine level is kept only within one swipe, so volume buttons pressed in between are respected.
        val now = System.currentTimeMillis()
        if (now - volumeAt > SWIPE_GAP_MS) volumeLevel = null
        volumeAt = now
        volumeLevel = ((volumeLevel ?: (audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / most)) + change).coerceIn(0f, 1f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volumeLevel!! * most).roundToInt(), 0)
        return volumeLevel!!
    }

    private var volumeLevel: Float? = null
    private var volumeAt = 0L

    private var heard: ((String) -> Unit)? = null
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { words -> heard?.invoke(words) }
    }

    private var microphoneAnswer: CompletableDeferred<Boolean>? = null
    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneAnswer?.complete(granted)
    }

    /** Names the song playing nearby through the microphone, asking first for the microphone when it isn't allowed yet. */
    private suspend fun identifySong(): SongAnswer {
        val allowed = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED || run {
            val answer = CompletableDeferred<Boolean>()
            microphoneAnswer = answer
            runCatching { askMicrophone.launch(Manifest.permission.RECORD_AUDIO) }.onFailure { answer.complete(false) }
            answer.await()
        }
        if (!allowed) return SongAnswer(SongOutcome.Unheard)
        return SongListener(app.engine.songs).listen()
    }

    /** The system's own speech recogniser, for searching by voice. */
    private fun listen(onHeard: (String) -> Unit) {
        heard = onHeard
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search")
        runCatching { speech.launch(ask) }
    }

    private var picked: ((String?) -> Unit)? = null
    /** The system's own panel of where the sound plays: this phone, headphones, speakers, or a TV where the system can. */
    private fun pickOutput() {
        if (Build.VERSION.SDK_INT >= 34 && MediaRouter2.getInstance(this).showSystemOutputSwitcher()) return
        val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
            .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", packageName)
        runCatching { startActivity(panel) }.onFailure { runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
    }

    /** Starts or stops the hourly look for new videos, asking first to show notifications where Android needs that. */
    private fun uploadAlerts(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        UploadAlerts.schedule(this, on)
    }

    private val askToNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Asks to show notifications, where the system needs that and hasn't been told yet, as when a reminder is set. */
    private fun askToNotifyIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private val opener = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val done = picked ?: return@registerForActivityResult
        picked = null
        if (uri == null) return@registerForActivityResult done(null)
        lifecycleScope.launch {
            done(withContext(Dispatchers.IO) { runCatching { readPicked(uri) }.getOrNull() })
        }
    }

    /** The text of a picked file; from a ZIP, such as the service's own data export, the file in it about subscriptions. */
    private fun readPicked(uri: Uri): String? {
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                var entry = zip.nextEntry
                var fallback: String? = null
                while (entry != null) {
                    val name = entry.name.lowercase()
                    if (!entry.isDirectory && (name.endsWith(".csv") || name.endsWith(".json") || name.endsWith(".opml") || name.endsWith(".xml"))) {
                        val text = zip.readBytes().decodeToString()
                        if ("subscription" in name) return text
                        if (fallback == null) fallback = text
                    }
                    entry = zip.nextEntry
                }
                return fallback
            }
        }
        return bytes.decodeToString()
    }

    /** The system's file picker: hands back the picked file's text. */
    private fun openFile(onRead: (String?) -> Unit) {
        picked = onRead
        runCatching { opener.launch(arrayOf("*/*")) }.onFailure { picked = null; onRead(null) }
    }

    /** Told whether the file being saved was saved; gone with the screen should the system close the app while its save dialog is open. */
    private var saving: ((Boolean) -> Unit)? = null

    // The kind of file follows its name, so a table or a list of links isn't saved with ".json" put after it.
    private val saver = registerForActivityResult(object : ActivityResultContracts.CreateDocument("application/json") {
        override fun createIntent(context: android.content.Context, input: String): Intent = super.createIntent(context, input).setType(kindOf(input))
    }) { uri ->
        val done = saving
        saving = null
        val waiting = java.io.File(cacheDir, SAVING_FILE)
        if (uri == null) {
            waiting.delete()
            return@registerForActivityResult done?.invoke(false) ?: Unit
        }
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val text = waiting.readBytes()
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text) } != null
                }.getOrDefault(false).also { waiting.delete() }
            }
            // With the app closed by the system while the dialog was open, the screen that asked is gone, so a word says how it went.
            if (done != null) done(saved) else Toast.makeText(this@MainActivity, if (saved) "Saved" else "Couldn't save the file", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * The system's save dialog: the person picks where [text] goes, starting from the name [name]. The words
     * wait in a file of the app's own while the dialog is open, so they are saved even when the system closes
     * the app meanwhile, as it may on a phone short of memory.
     */
    private fun saveFile(name: String, text: String, onDone: (Boolean) -> Unit) {
        if (runCatching { java.io.File(cacheDir, SAVING_FILE).writeText(text) }.isFailure) return onDone(false)
        saving = onDone
        runCatching { saver.launch(name) }.onFailure { saving = null; onDone(false) }
    }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder == null) return@registerForActivityResult
        AutoBackupWork.useFolder(this, folder)
        turnBackups(AutoBackupWork.asked(this), now = true)
    }

    /** Backs up by itself every [days] days, 0 never; the folder is picked first when none can be reached. */
    private fun backUpEvery(days: Int) {
        if (days > 0 && !AutoBackupWork.reachable(this)) pickBackupFolder(days) else turnBackups(days, now = false)
    }

    /** The system's folder picker, for backups made every [days] days. */
    private fun pickBackupFolder(days: Int) {
        AutoBackupWork.ask(this, days)
        runCatching { folderPicker.launch(AutoBackupWork.folder(this)) }
    }

    private fun turnBackups(days: Int, now: Boolean) {
        app.preferences.update { it.copy(autoBackupDays = days) }
        AutoBackupWork.schedule(this, days > 0)
        AutoBackupWork.refresh(this)
        if (days > 0) lifecycleScope.launch { AutoBackupWork.backUp(this@MainActivity, now) }
    }

    /** Since Android 12, links open in an app only once the person allows it, on this system page. */
    private fun openLinkSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching { startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:$packageName"))) }
    }

    private fun allowPopup() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }
}

private const val SWIPE_GAP_MS = 600L

/** Where words being saved wait while the system's save dialog is open. */
private const val SAVING_FILE = "saving"

/** The kind of file a name says: a table for .csv, words for .txt, else JSON, as backups are. */
private fun kindOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "csv" -> "text/csv"
    "txt" -> "text/plain"
    else -> "application/json"
}

/** How long the phone must be held one way before that counts. */
private const val HOLD_MS = 350L

/** For this long after a widget or shortcut asked for a place, the player doesn't open over it. */
private const val PLACE_ASKED_MS = 2_000L

/** The system takes picture-in-picture windows between these shapes, width over height. */
private const val MIN_PIP_RATIO = 0.42f
private const val MAX_PIP_RATIO = 2.39f

/** The phase-1 test screen: paste a link, see which door answered, watch it play. */

private fun describe(resolution: Resolution?): String = when (resolution) {
    null -> "That isn't a video link."
    is Resolution.Playable -> buildString {
        appendLine("Playing \"${resolution.info.title}\" through the ${resolution.door.key} door")
        resolution.choice.streams().forEach { stream ->
            appendLine("  ${stream.kind.name.lowercase()}: itag ${stream.itag} ${stream.height?.let { "${it}p " }.orEmpty()}${stream.codecs.joinToString()}")
        }
        if (!resolution.wholeFile) appendLine("Warning: these links stop partway, so playback will end early.")
        append(attemptsText(resolution.attempts))
    }
    is Resolution.Live -> "Live: \"${resolution.info.title}\" through the ${resolution.door.key} door\n" + attemptsText(resolution.attempts)
    is Resolution.Refused -> "Refused: ${resolution.reason}\n" + attemptsText(resolution.attempts)
    is Resolution.NothingWorked -> "No door worked.\n" + attemptsText(resolution.attempts)
}

private fun attemptsText(attempts: List<DoorAttempt>) =
    attempts.joinToString("\n") { "  ${it.door}: ${it.outcome}" }

/** Where sound goes other than the phone's own speaker: headphones, cars, speakers and hearing aids. */
private val ELSEWHERE = setOf(
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE,
    AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST,
)

/** How long after opening the app looks for a newer version, once the first screen and its feed are in. */
private const val UPDATE_LOOK_DELAY_MS = 8_000L
