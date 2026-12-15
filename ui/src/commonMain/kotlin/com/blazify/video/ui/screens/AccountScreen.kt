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
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import com.blazify.video.core.account.AccountList
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.SettingIcon
import com.blazify.video.ui.blocks.Spinner
import com.blazify.video.ui.blocks.UpdatePrompt
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.UpdateStep
import com.blazify.video.ui.frame.SavedList
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.frame.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The person's profile, from the round picture at the top of Home. Blazix works fully without an account;
 * signed in, it shows who they are with a way to their own channel, every account kept on this device to
 * switch between or remove, another to add, their library coming along, and signing out.
 */
@Composable
fun AccountScreen(navigator: Navigator) {
    val services = services
    val accounts by services.account.accounts.collectAsState()
    val library = rememberLibrary()
    var syncing by remember { mutableStateOf(Sync.Idle) }
    val scope = rememberCoroutineScope()
    val inUse = accounts.current
    // Fills in the name and picture when they aren't known yet, such as right after signing in or switching.
    LaunchedEffect(inUse?.id) {
        if (inUse != null && inUse.name == null) services.engine.describeAccount()
    }
    AccountPage(
        accounts = accounts,
        library = library,
        syncing = syncing,
        canSignIn = services.signInPage != null,
        updates = services.updates,
        onAction = { action ->
            when (action) {
                AccountAction.Back -> navigator.back()
                AccountAction.Home -> navigator.select(Tab.Home)
                AccountAction.SignIn -> {
                    // The sign-in page starts empty, so it asks for an account rather than carrying on as the last one.
                    services.forgetSignIn()
                    navigator.open(Screen.SignIn)
                }
                AccountAction.Channel -> inUse?.let { account ->
                    (account.channelId ?: account.handle)?.let { navigator.open(Screen.Channel(it, account.name)) }
                }
                AccountAction.Sync -> if (syncing != Sync.Running) {
                    syncing = Sync.Running
                    scope.launch { syncing = if (services.engine.syncAccount(services.library)) Sync.Done else Sync.Failed }
                }
                AccountAction.SignOut -> {
                    services.account.signOut()
                    services.forgetSignIn()
                    syncing = Sync.Idle
                }
                is AccountAction.Use -> {
                    syncing = Sync.Idle
                    services.useAccount(action.id, scope)
                }
                is AccountAction.Remove -> services.account.remove(action.id)
                is AccountAction.Open -> navigator.open(action.screen)
            }
        },
    )
}

/**
 * Uses the account [id] from now on, as tapping it in the list does: Home, Library and the subscriptions
 * follow at once, and the account's library is brought over in [scope].
 */
internal fun Services.useAccount(id: String, scope: CoroutineScope) {
    if (account.current?.id == id || !account.switchTo(id)) return
    Diagnostics.info("account", "switched to another account (${account.all.accounts.size} on this device)")
    scope.launch {
        if (account.current?.name == null) engine.describeAccount()
        engine.syncAccount(library)
    }
}

/** What the person can do on their profile. */
sealed interface AccountAction {
    data object Back : AccountAction
    data object Home : AccountAction
    data object SignIn : AccountAction
    data object Channel : AccountAction
    data object Sync : AccountAction
    data object SignOut : AccountAction
    data class Use(val id: String) : AccountAction
    data class Remove(val id: String) : AccountAction
    data class Open(val screen: Screen) : AccountAction
}

/** Where bringing the account's library over stands. */
enum class Sync { Idle, Running, Done, Failed }

private fun syncText(state: Sync) = when (state) {
    Sync.Idle -> "Your subscriptions, liked videos, Watch later, history and playlists from YouTube join the ones on this device. It happens each time the app opens."
    Sync.Running -> "Bringing your YouTube library over…"
    Sync.Done -> "Done. Your YouTube library is on this device too."
    Sync.Failed -> "YouTube didn't answer. Try again in a moment."
}

/**
 * The profile itself, drawn from [accounts] and [library] alone, so it can be shown with made-up accounts
 * too. Everything tapped is handed to [onAction].
 */
@Composable
fun AccountPage(
    accounts: AccountList,
    library: LibraryState,
    syncing: Sync,
    canSignIn: Boolean,
    updates: AppUpdates? = null,
    onAction: (AccountAction) -> Unit,
) {
    val inUse = accounts.current
    var leaving by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Account?>(null) }
    Column(Modifier.fillMaxSize().background(Blazix.colors.ground).verticalScroll(rememberScrollState())) {
        ProfileHeader(inUse, canSignIn, onAction)
        Column(
            Modifier.padding(horizontal = 20.dp).padding(top = 18.dp, bottom = footRoom()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth().riseIn(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("${library.history.size}", "watched", Modifier.weight(1f)) { onAction(AccountAction.Open(Screen.Saved(SavedList.History))) }
                Stat("${library.liked.size}", "liked", Modifier.weight(1f)) { onAction(AccountAction.Open(Screen.Saved(SavedList.Liked))) }
                Stat("${library.subscriptions.size}", "following", Modifier.weight(1f)) { onAction(AccountAction.Open(Screen.Saved(SavedList.Subscriptions))) }
                Stat("${library.myPlaylists.size}", "playlists", Modifier.weight(1f)) { onAction(AccountAction.Open(Screen.Playlists)) }
            }
            if (accounts.accounts.isNotEmpty()) {
                Group(if (inUse != null) "Accounts" else "Accounts on this device", Modifier.riseIn(2)) {
                    accounts.accounts.forEachIndexed { index, account ->
                        if (index > 0) Divider()
                        AccountRow(
                            account,
                            inUse = account.id == accounts.active,
                            onUse = { onAction(AccountAction.Use(account.id)) },
                            onRemove = { if (account.id == accounts.active) leaving = true else removing = account },
                        )
                    }
                    if (canSignIn) {
                        Divider()
                        LinkRow(BlazixIcons.Plus, "Add another account", "Sign in to one more Google account and switch with a tap") { onAction(AccountAction.SignIn) }
                    }
                }
            }
            if (inUse == null) {
                Note(
                    "Everything works without an account",
                    "Your history, likes, playlists and the channels you follow stay on this device. Nothing is sent anywhere.",
                    Modifier.riseIn(3),
                )
                if (accounts.accounts.isEmpty()) {
                    Note(
                        "Sign in for your own recommendations",
                        "Sign in with your Google account to bring your YouTube recommendations and subscriptions to Home. " +
                            "You type your password on Google's own page; Blazix never sees it. Videos still play without your account.",
                        Modifier.riseIn(4),
                    )
                    if (!canSignIn) Text("Signing in comes to this device in a later step.", style = Blazix.type.caption)
                }
            } else {
                Group("Your YouTube", Modifier.riseIn(3)) {
                    LinkRow(
                        BlazixIcons.Refresh,
                        if (syncing == Sync.Running) "Bringing it over…" else "Sync now",
                        syncText(syncing),
                        trailing = { if (syncing == Sync.Running) Spinner(size = 18.dp, stroke = 2.dp) },
                    ) { onAction(AccountAction.Sync) }
                    Divider()
                    LinkRow(
                        BlazixIcons.Home,
                        "Home shows your YouTube",
                        "Your recommendations and the latest from your subscriptions come first. The sign-in stays on this device, and videos still play without it.",
                        trailing = {},
                    ) { onAction(AccountAction.Home) }
                }
            }
            Group("More", Modifier.riseIn(4)) {
                LinkRow(BlazixIcons.Settings, "Settings", "Playing, captions, downloads, privacy and more") { onAction(AccountAction.Open(Screen.Settings)) }
                Divider()
                LinkRow(BlazixIcons.Palette, "Look & feel", "Theme, colours, player and layout") { onAction(AccountAction.Open(Screen.LookAndFeel)) }
                Divider()
                LinkRow(BlazixIcons.Timer, "Time watched", "Each day and week, breaks and bedtime") { onAction(AccountAction.Open(Screen.SettingsPage("wellbeing"))) }
            }
            // Above signing out, at the foot of the page, signed in or not.
            ReportRow(Modifier.riseIn(5)) { reporting = true }
            updates?.let { UpdateRow(it, Modifier.riseIn(5)) }
            if (inUse != null) {
                SignOutRow(inUse, Modifier.riseIn(5)) { leaving = true }
            }
        }
    }
    if (reporting) ReportSheet { reporting = false }
    if (leaving) {
        ConfirmDialog(
            "Sign out?",
            "Home goes back to what this device knows. Your history, likes and playlists stay." +
                if (accounts.accounts.size > 1) " Your other accounts stay here to switch to." else "",
            "Sign out",
            onConfirm = {
                leaving = false
                onAction(AccountAction.SignOut)
            },
            onDismiss = { leaving = false },
        )
    }
    removing?.let { account ->
        ConfirmDialog(
            "Remove this account?",
            "${account.name ?: "This account"} is forgotten on this device. Sign in again to bring it back.",
            "Remove",
            onConfirm = {
                removing = null
                onAction(AccountAction.Remove(account.id))
            },
            onDismiss = { removing = null },
        )
    }
}

/**
 * The top of the profile: a banner in a gradient made from the accent, soft shapes over it, and the
 * person's picture overlapping its lower edge, with their name and handle under it, then the way to
 * their channel, or to signing in.
 */
@Composable
private fun ProfileHeader(account: Account?, canSignIn: Boolean, onAction: (AccountAction) -> Unit) {
    val colors = Blazix.colors
    val second = lerp(colors.accent, BANNER_SHIFT, 0.5f)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
                IconButton(BlazixIcons.Back, "Back", { onAction(AccountAction.Back) }, tint = Color.White)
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
        Text(
            account?.name ?: if (account != null) "Signed in" else "You",
            style = Blazix.type.heading,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp, start = 20.dp, end = 20.dp).riseIn(0),
        )
        Text(
            account?.handle ?: if (account != null) "Your YouTube account" else "Not signed in",
            style = Blazix.type.caption,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp).riseIn(0),
        )
        when {
            account != null && (account.channelId != null || account.handle != null) ->
                ActionPill(BlazixIcons.Person, "View your channel", { onAction(AccountAction.Channel) }, Modifier.padding(top = 14.dp).riseIn(0))
            account == null && canSignIn ->
                PrimaryButton("Sign in with Google", onClick = { onAction(AccountAction.SignIn) }, modifier = Modifier.padding(top = 14.dp).riseIn(0))
        }
    }
}

private val BANNER = 150.dp
private val AVATAR = 96.dp

/** The second colour of the banner's gradient, mixed with the accent. */
private val BANNER_SHIFT = Color(0xFF6B4BFF)

/** A titled card of rows, as Settings groups its own. */
@Composable
private fun Group(title: String, modifier: Modifier = Modifier, rows: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = Blazix.type.title)
        Column(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) { rows() }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(1.dp).background(Blazix.colors.line))
}

/**
 * One account kept on the device: its picture, name and handle. The one in use is marked In use; tapping
 * another uses it. The cross at the end removes it from the device, or signs out of the one in use.
 */
@Composable
private fun AccountRow(account: Account, inUse: Boolean, onUse: () -> Unit, onRemove: () -> Unit) {
    val press = rememberPress()
    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, enabled = !inUse, onClick = onUse)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (inUse) selected = true
            }
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            Avatar(account, 38)
            if (inUse) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Blazix.colors.surface)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(Blazix.colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BlazixIcons.Check, null, tint = Blazix.colors.onAccent, modifier = Modifier.size(9.dp))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(account.name ?: "Signed in", style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (inUse) "In use" + (account.handle?.let { " · $it" } ?: "") else account.handle ?: "Tap to use this account",
                style = if (inUse) Blazix.type.caption.copy(color = Blazix.colors.accent) else Blazix.type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(BlazixIcons.Close, if (inUse) "Sign out" else "Remove ${account.name ?: "this account"}", onRemove, tint = Blazix.colors.faint)
    }
}

/** A row that leads somewhere or does something: an icon on a soft patch, what it is, a line about it, and an arrow. */
@Composable
private fun LinkRow(
    icon: ImageVector,
    title: String,
    help: String?,
    trailing: @Composable () -> Unit = { Icon(BlazixIcons.Forward, null, tint = Blazix.colors.faint, modifier = Modifier.size(18.dp)) },
    onClick: () -> Unit,
) {
    val press = rememberPress()
    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            help?.let { Text(it, style = Blazix.type.caption) }
        }
        trailing()
    }
}

/** Signing out of the account in use, apart at the foot so it isn't tapped by mistake. */
@Composable
private fun SignOutRow(account: Account, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingIcon(BlazixIcons.Back)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Sign out", style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize, color = Blazix.colors.accent))
            Text("Signs ${account.name ?: "this account"} out on this device", style = Blazix.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Report a bug, above Check for updates: what went wrong, with the app, the phone and the recent log, to send when the person wants. */
@Composable
private fun ReportRow(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null, onClick = onOpen)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingIcon(BlazixIcons.Info)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Report a bug", style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            Text("Copy what went wrong, with the app, the phone and the recent log", style = Blazix.type.caption.copy(color = Blazix.colors.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(BlazixIcons.Forward, null, tint = Blazix.colors.faint, modifier = Modifier.size(18.dp))
    }
}

/**
 * Check for updates, on the profile as in Settings: the version running and whether a newer one is out. Tapping it
 * opens the update popup with the version found, or looks now and opens it if one turns up.
 */
@Composable
private fun UpdateRow(updates: AppUpdates, modifier: Modifier = Modifier) {
    val status by updates.status.collectAsState()
    val found = status.release?.versionName?.takeIf { status.offering }
    val line = when {
        status.step == UpdateStep.Checking -> "Looking…"
        found != null -> "Blazix $found is available"
        status.step == UpdateStep.CheckFailed -> "Couldn't check. Try again later"
        else -> "Blazix ${updates.installed} · up to date"
    }
    val press = rememberPress()
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.98f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null) { UpdatePrompt.open(updates) }
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingIcon(BlazixIcons.Refresh)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Check for updates", style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (found != null) Box(Modifier.size(8.dp).clip(BlazixShapes.pill).background(Blazix.colors.accent))
                Text(
                    line,
                    style = Blazix.type.caption.copy(color = if (found != null) Blazix.colors.accent else Blazix.colors.muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (status.step == UpdateStep.Checking) Spinner(size = 18.dp, stroke = 2.dp)
        else Icon(BlazixIcons.Forward, null, tint = Blazix.colors.faint, modifier = Modifier.size(18.dp))
    }
}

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
private fun Stat(value: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val press = rememberPress()
    Column(
        modifier
            .pressScale(press, 0.96f)
            .clip(BlazixShapes.card)
            .background(Blazix.colors.surface)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = Blazix.type.heading, maxLines = 1)
        Text(label, style = Blazix.type.caption, maxLines = 1)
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
