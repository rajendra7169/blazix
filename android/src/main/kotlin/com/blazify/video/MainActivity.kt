package com.blazify.video

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.OrientationEventListener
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
import com.blazify.video.ui.frame.BlazixApp
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixTheme
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val playback get() = app.playback
    private val navigator = Navigator()
    private var inPictureInPicture by mutableStateOf(false)
    private var session: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (!navigator.player.fullscreen) requestedOrientation = upright
        // Opened from a link: the video, playlist or channel opens over Home. Only once, not again after a rotation.
        if (savedInstanceState == null) openLinkIn(intent)
        val app = app
        lifecycleScope.launch(Dispatchers.Default) { app.engine.warmUp() }
        // Whether leaving opens the picture-in-picture window depends on something playing.
        lifecycleScope.launch { playback.state.map { it.playing }.distinctUntilChanged().collect { refreshPictureInPicture() } }
        setContent {
            val wallpaper = remember { wallpaperSeed(this) }
            val look by app.appearance.appearance.collectAsState()
            BlazixTheme(appearance = look, wallpaperSeed = wallpaper) {
                SystemBarIcons(dark = Blazix.colors.isDark)
                var testing by remember { mutableStateOf(false) }
                BackHandler(enabled = testing || navigator.canGoBack) {
                    if (testing) testing = false else navigator.back()
                }
                if (testing) {
                    Surface(Modifier.fillMaxSize(), color = Blazix.colors.ground) { TestScreen(app.engine) }
                } else {
                    val services = remember {
                        Services(
                            app.engine, app.appearance, app.library, app.account, app.preferences, playback,
                            wallpaperAvailable = wallpaper != null,
                            signInPage = { onSignedIn, _ -> SignInPage(onSignedIn) },
                            forgetSignIn = ::forgetSignInPage,
                            share = ::share,
                            fullscreen = ::fullscreen,
                            popupAllowed = { PopupService.allowed(this) },
                            allowPopup = ::allowPopup,
                            downloads = app.downloads,
                            listen = ::listen,
                            brightness = ::changeBrightness,
                            volume = ::changeVolume,
                            linkSettings = ::openLinkSettings.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                            pictureMoved = ::pictureMoved,
                            meteredNetwork = { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered },
                        )
                    }
                    // In the system's floating window only the video shows: the same one, so it never goes black.
                    BlazixApp(services, navigator, pictureInPicture = inPictureInPicture, devTools = {
                        Button(onClick = { testing = true }) { Text("Open the engine test screen") }
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLinkIn(intent)
    }

    /** Opens the link another app sent, whether opened as a link or shared as words with one in them. */
    private fun openLinkIn(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val link = Regex("""https?://\S+""").find(text)?.value ?: text
        if (!navigator.openLink(link)) {
            Toast.makeText(this, "There's no video link in that", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        // Back in the app, all of it shows again, should a window it asked for never have opened.
        if (!isInPictureInPictureMode) inPictureInPicture = false
        // The popup permission or the setting may have changed while away.
        refreshPictureInPicture()
        if (turning.canDetectOrientation()) turning.enable()
    }

    override fun onPause() {
        turning.disable()
        super.onPause()
    }

    /** Phones stay upright outside full screen, as the app is laid out for them; tablets turn freely. */
    private val upright: Int
        get() = if (resources.configuration.smallestScreenWidthDp >= 600) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT

    private enum class Held { Unknown, Upright, Sideways }

    private var held = Held.Unknown

    /**
     * Turning the phone on its side while a video's page is open goes full screen, and
     * upright again leaves it. Only a turn counts, never how the phone is held at the
     * moment, so a video put into full screen by its button stays there until the phone
     * has been turned sideways and back; and only when the system lets the screen rotate.
     */
    private val turning by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val now = when (degrees) {
                    in 0..20, in 340..359 -> Held.Upright
                    in 70..110, in 250..290 -> Held.Sideways
                    // In between, nothing changes, so a tilted phone doesn't flick back and forth.
                    else -> return
                }
                if (now == held) return
                val before = held
                held = now
                if (before == Held.Unknown || !rotationAllowed()) return
                val player = navigator.player
                when (now) {
                    Held.Sideways -> if (player.video != null && player.expanded && !player.fullscreen) player.fullscreen = true
                    Held.Upright -> if (player.fullscreen) player.fullscreen = false
                    Held.Unknown -> Unit
                }
            }
        }
    }

    private fun rotationAllowed() = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    override fun onStart() {
        super.onStart()
        // Back in the app: the popup player gives way to the app's own.
        PopupService.hide(this)
        // Connecting to the playback service starts it, so playing carries on when the app is left.
        if (session == null) {
            session = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        }
    }

    /** The person pressed Home or switched apps: the video goes where Settings say. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (navigator.player.video == null || !playback.state.value.playing) return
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

    /** The video is put away as the mini player, rather than open on its page or full screen. */
    private val tucked: Boolean get() = !navigator.player.expanded && !navigator.player.fullscreen

    /**
     * Where the window grows out of: the video, at its own shape, where it rests. The system only grows the
     * window out of a part of the screen bigger than the window, and the mini player is smaller, so from
     * there the window isn't grown as the app is left: that shows the app's icon on a blank window, or a
     * slice of whatever is in the middle of the screen, until the video draws. The app goes away as it
     * always does instead, and the window opens a moment later with the video already in it.
     */
    private fun pictureSource(): Rect? = pictureRect?.let(::videoIn)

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
        if (navigator.player.video == null || !playback.state.value.playing) return false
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
    }

    override fun onStop() {
        if (app.preferences.current.onLeave == LeaveAction.Pause && !isChangingConfigurations) playback.pause()
        super.onStop()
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
    private fun fullscreen(on: Boolean) {
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else upright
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

    /** The system's own speech recogniser, for searching by voice. */
    private fun listen(onHeard: (String) -> Unit) {
        heard = onHeard
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search")
        runCatching { speech.launch(ask) }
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

/** The system takes picture-in-picture windows between these shapes, width over height. */
private const val MIN_PIP_RATIO = 0.42f
private const val MAX_PIP_RATIO = 2.39f

/** The phase-1 test screen: paste a link, see which door answered, watch it play. */
@Composable
private fun TestScreen(engine: Engine) {
    val context = LocalContext.current
    val player = remember { testPlayer(context) }
    DisposableEffect(player) { onDispose { player.release() } }
    val scope = rememberCoroutineScope()
    val codecs = remember { deviceVideoCodecs() }
    val limits = remember { deviceDecodeLimits() }

    var link by remember { mutableStateOf("") }
    var report by remember {
        mutableStateOf(
            "Hardware video codecs: " + codecs.joinToString { codec ->
                limits[codec]?.let { "$codec (${it.maxHeight}p, ${it.maxHeightAtHighFrameRate}p at 60 fps)" } ?: "$codec"
            },
        )
    }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var pressedAt by remember { mutableStateOf(0L) }
    var startedIn by remember { mutableStateOf<Long?>(null) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && startedIn == null && pressedAt > 0) {
                    startedIn = System.currentTimeMillis() - pressedAt
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val frames = remember { DroppedFrames().also(player::addAnalyticsListener) }

    // Where playback is against the clock, so a phone falling behind shows.
    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) {
                progress = "started in %s, at %.1f s of %.1f s, buffered to %.1f s, dropped frames %d".format(
                    startedIn?.let { "%.1f s".format(it / 1000.0) } ?: "…",
                    player.currentPosition / 1000.0, player.duration / 1000.0,
                    player.bufferedPosition / 1000.0, frames.count,
                )
            }
            delay(1000)
        }
    }

    fun play() {
        if (busy) return
        busy = true
        report = "Asking…"
        pressedAt = System.currentTimeMillis()
        startedIn = null
        scope.launch {
            val wish = PlaybackWish(videoCodecs = codecs, decodeLimits = limits)
            val resolution = resolveThroughOneDoor(link, wish) ?: engine.resolve(link, wish)
            report = describe(resolution)
            if (resolution is Resolution.Playable) player.play(resolution)
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("blazix", style = Blazix.type.display)
            Box(Modifier.padding(bottom = 9.dp).size(8.dp).background(Blazix.colors.accent, CircleShape))
        }
        Text("Engine test screen", style = Blazix.type.caption)
        PlayerSurface(player = player, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text("Video link or id") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { play() }),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = ::play, enabled = !busy, modifier = Modifier.padding(top = 8.dp)) { Text("Play") }
        }
        if (progress.isNotEmpty()) Text(progress, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        Text(report, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}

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
