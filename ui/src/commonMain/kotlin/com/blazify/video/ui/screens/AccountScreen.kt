package com.blazify.video.ui.screens

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.core.account.Account
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.blocks.ScreenHeader
import com.blazify.video.ui.blocks.pressScale
import com.blazify.video.ui.blocks.rememberPress
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/**
 * The person's account. Blazix works fully without one; signing in only adds
 * their own recommendations and subscriptions to Home.
 */
@Composable
fun AccountScreen(navigator: Navigator) {
    val services = services
    val account = rememberAccount()
    val library = rememberLibrary()
    var leaving by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(Sync.Idle) }
    val scope = rememberCoroutineScope()
    // Fills in the name and picture when they aren't known yet, such as right after signing in.
    LaunchedEffect(account?.cookies) {
        if (account != null && account.name == null) services.engine.describeAccount()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ProfileHeader(account, onBack = { navigator.back() })
        Column(
            Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth().riseIn(1), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("${library.history.size}", "watched", Modifier.weight(1f))
                Stat("${library.liked.size}", "liked", Modifier.weight(1f))
                Stat("${library.subscriptions.size}", "following", Modifier.weight(1f))
                Stat("${library.myPlaylists.size}", "playlists", Modifier.weight(1f))
            }
            if (account == null) {
                Note(
                    "Everything works without an account",
                    "Your history, likes, playlists and the channels you follow stay on this device. Nothing is sent anywhere.",
                    Modifier.riseIn(2),
                )
                Note(
                    "Sign in for your own recommendations",
                    "Sign in with your Google account to bring your YouTube recommendations and subscriptions to Home. " +
                        "You type your password on Google's own page; Blazix never sees it. Videos still play without your account.",
                    Modifier.riseIn(3),
                )
                if (services.signInPage != null) {
                    PrimaryButton("Sign in with Google", onClick = { navigator.open(Screen.SignIn) }, modifier = Modifier.riseIn(4))
                } else {
                    Text("Signing in comes to this device in a later step.", style = Blazix.type.caption)
                }
            } else {
                Note(
                    "Home shows your YouTube",
                    "Your recommendations and the latest from your subscriptions come first on Home. The sign-in stays on this device, and videos still play without it.",
                    Modifier.riseIn(2),
                )
                Note(
                    "Your library comes along",
                    syncText(syncing),
                    Modifier.riseIn(3),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.riseIn(4)) {
                    PrimaryButton(if (syncing == Sync.Running) "Bringing it over…" else "Sync now", onClick = {
                        if (syncing != Sync.Running) {
                            syncing = Sync.Running
                            scope.launch { syncing = if (services.engine.syncAccount(services.library)) Sync.Done else Sync.Failed }
                        }
                    })
                    PrimaryButton("Sign out", onClick = { leaving = true })
                }
            }
        }
    }
    if (leaving) {
        ConfirmDialog(
            "Sign out?",
            "Home goes back to what this device knows. Your history, likes and playlists stay.",
            "Sign out",
            onConfirm = {
                leaving = false
                services.account.signOut()
                services.forgetSignIn()
            },
            onDismiss = { leaving = false },
        )
    }
}

private enum class Sync { Idle, Running, Done, Failed }

private fun syncText(state: Sync) = when (state) {
    Sync.Idle -> "Your subscriptions, liked videos, Watch later, history and playlists from YouTube join the ones on this device. It happens each time the app opens."
    Sync.Running -> "Bringing your YouTube library over…"
    Sync.Done -> "Done. Your YouTube library is on this device too."
    Sync.Failed -> "YouTube didn't answer. Try again in a moment."
}

/**
 * The top of the profile: a banner in a gradient made from the accent, soft
 * shapes over it, and the person's picture overlapping its lower edge, with
 * their name and handle under it.
 */
@Composable
private fun ProfileHeader(account: Account?, onBack: () -> Unit) {
    val colors = Blazix.colors
    val second = lerp(colors.accent, BANNER_SHIFT, 0.5f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(BANNER + AVATAR / 2)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(BANNER)
                    .clipToBounds()
                    .background(Brush.linearGradient(listOf(colors.accent, second)))
                    .drawBehind {
                        drawCircle(Color.White.copy(alpha = 0.12f), size.minDimension * 0.55f, Offset(size.width * 0.9f, size.height * 0.1f))
                        drawCircle(Color.White.copy(alpha = 0.08f), size.minDimension * 0.4f, Offset(size.width * 0.12f, size.height * 0.95f))
                    },
            )
            // A soft fade from the banner into the page.
            Box(Modifier.fillMaxWidth().height(BANNER).background(Brush.verticalGradient(listOf(Color.Transparent, colors.ground.copy(alpha = 0.35f)))))
            Box(Modifier.padding(8.dp)) {
                IconButton(BlazixIcons.Back, "Back", onBack, tint = Color.White)
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .size(AVATAR + 8.dp)
                    .clip(CircleShape)
                    .background(colors.ground),
                contentAlignment = Alignment.Center,
            ) {
                Avatar(account, AVATAR.value.toInt())
            }
        }
        Text(account?.name ?: if (account != null) "Signed in" else "You", style = Blazix.type.heading, modifier = Modifier.padding(top = 10.dp).riseIn(0))
        Text(
            account?.handle ?: if (account != null) "Your YouTube account" else "Not signed in",
            style = Blazix.type.caption,
            modifier = Modifier.riseIn(0),
        )
    }
}

private val BANNER = 150.dp
private val AVATAR = 96.dp

/** The second colour of the banner's gradient, mixed with the accent. */
private val BANNER_SHIFT = Color(0xFF6B4BFF)

/** The service's own sign-in page, full screen. Once the person is in, it returns to Account. */
@Composable
fun SignInScreen(navigator: Navigator) {
    val services = services
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Sign in", { navigator.back() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val page = services.signInPage
            when {
                failed -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("The sign-in didn't finish. Try again.", style = Blazix.type.body, textAlign = TextAlign.Center)
                    PrimaryButton("Try again", onClick = { failed = false })
                }
                page != null -> page(
                    { cookies ->
                        if (services.account.signIn(cookies)) {
                            scope.launch {
                                services.engine.describeAccount()
                                services.engine.syncAccount(services.library)
                            }
                            navigator.back()
                        } else {
                            failed = true
                        }
                    },
                    { navigator.back() },
                )
            }
        }
    }
}

/** The account's picture, or a person in a circle. */
@Composable
fun Avatar(account: Account?, size: Int, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).clip(CircleShape).background(Blazix.colors.raised), contentAlignment = Alignment.Center) {
        Icon(BlazixIcons.Person, null, tint = Blazix.colors.muted, modifier = Modifier.size((size * 0.5f).dp))
        account?.picture?.let { AsyncImage(it, account.name, Modifier.size(size.dp).clip(CircleShape)) }
    }
}

/** The avatar as a button, for the top of Home. */
@Composable
fun AvatarButton(onClick: () -> Unit) {
    val account = rememberAccount()
    val press = rememberPress()
    Box(
        Modifier
            .size(44.dp)
            .pressScale(press, 0.9f)
            .clip(CircleShape)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "Account"
            },
        contentAlignment = Alignment.Center,
    ) {
        Avatar(account, 32)
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(BlazixShapes.card).background(Blazix.colors.surface).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = Blazix.type.heading)
        Text(label, style = Blazix.type.caption)
    }
}

@Composable
private fun Note(title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = Blazix.type.title)
        Text(text, style = Blazix.type.caption)
    }
}
