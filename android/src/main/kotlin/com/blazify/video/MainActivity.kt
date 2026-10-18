package com.blazify.video

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.compose.PlayerSurface
import com.blazify.video.core.Engine
import com.blazify.video.core.account.AccountStore
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.ui.frame.BlazixApp
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixTheme
import com.blazify.video.core.service.DoorAttempt
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.streams
import com.blazify.video.core.video.PlaybackWish
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val account by lazy { AccountStore() }
    private val engine by lazy { Engine(account) }
    private val appearance by lazy { AppearanceStore() }
    private val library by lazy { LibraryStore() }
    private val preferences by lazy { PreferencesStore() }
    private val playback by lazy { ExoPlayback(this, engine) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val wallpaper = remember { wallpaperSeed(this) }
            val look by appearance.appearance.collectAsState()
            BlazixTheme(appearance = look, wallpaperSeed = wallpaper) {
                SystemBarIcons(dark = Blazix.colors.isDark)
                val navigator = remember { Navigator() }
                var testing by remember { mutableStateOf(false) }
                BackHandler(enabled = testing || navigator.canGoBack) {
                    if (testing) testing = false else navigator.back()
                }
                if (testing) {
                    Surface(Modifier.fillMaxSize(), color = Blazix.colors.ground) { TestScreen(engine) }
                } else {
                    val services = remember {
                        Services(
                            engine, appearance, library, account, preferences, playback,
                            wallpaperAvailable = wallpaper != null,
                            signInPage = { onSignedIn, _ -> SignInPage(onSignedIn) },
                            forgetSignIn = ::forgetSignInPage,
                        )
                    }
                    BlazixApp(services, navigator, devTools = {
                        Button(onClick = { testing = true }) { Text("Open the engine test screen") }
                    })
                }
            }
        }
    }

    // Playing on with the screen off comes with background play; until then a video pauses when the app is left.
    override fun onStop() {
        playback.pause()
        super.onStop()
    }

    override fun onDestroy() {
        playback.release()
        engine.close()
        super.onDestroy()
    }
}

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
    is Resolution.Refused -> "Refused: ${resolution.reason}\n" + attemptsText(resolution.attempts)
    is Resolution.NothingWorked -> "No door worked.\n" + attemptsText(resolution.attempts)
}

private fun attemptsText(attempts: List<DoorAttempt>) =
    attempts.joinToString("\n") { "  ${it.door}: ${it.outcome}" }
