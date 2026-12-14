package com.blazify.video.ui.frame

import com.blazify.video.ui.blocks.keepsTypedKeys
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.blazify.video.core.look.ThemeMode
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.window.Dialog
import com.blazify.video.ui.screens.Avatar
import com.blazify.video.ui.screens.useAccount
import com.blazify.video.core.account.Account
import androidx.compose.runtime.rememberCoroutineScope
import com.blazify.video.core.browse.Topic
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import com.blazify.video.ui.theme.BlazixMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.ui.blocks.IconButton
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.Wordmark
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.screens.AvatarButton
import com.blazify.video.ui.screens.BellButton
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * True where the app has a computer's room, as in a desktop window or on a large tablet: a bar across the
 * top with the search in its middle, a guide down the left in place of the tabs, and feeds as a grid of
 * cards, as the service's site lays itself out.
 */
val LocalWide = compositionLocalOf { false }

/** From this width the app is laid out as on a computer. */
val WIDE_MIN: Dp = 840.dp

/**
 * Without a mouse, the window must be this tall as well: a phone held sideways is as wide as a small computer
 * but far shorter, and its full-screen player keeps the phone's own controls rather than the site's bar.
 */
val WIDE_MIN_HEIGHT: Dp = 480.dp

/** From this width the guide down the left shows its words, and the channels followed under them. */
val GUIDE_FULL_MIN: Dp = 1200.dp

/** The guide's width, folded to its icons and open with its words. */
val GUIDE_MINI: Dp = 72.dp
val GUIDE_FULL: Dp = 240.dp

/** The narrowest a card in a wide feed's grid is, which decides how many columns fit. */
val WIDE_CARD_MIN: Dp = 300.dp

/**
 * The bar across the top of a wide window, as the service's site has it: the guide's button and the name on the
 * left; in the middle a search box to type into, its search button joined to its end, and the microphone where
 * there is one; on the right the bell and the account.
 */
@Composable
fun WideTopBar(navigator: Navigator, onGuide: () -> Unit) {
    val services = services
    val hidden = Blazix.appearance.hiddenTabs
    var typed by remember { mutableStateOf("") }
    // / puts the typing into the search, as on the service's site.
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(navigator.searchFocusAsked) { if (navigator.searchFocusAsked > 0) runCatching { searchFocus.requestFocus() } }
    val focusManager = LocalFocusManager.current
    fun go() {
        // Searched, the keys are the player's again, as on the service's site.
        focusManager.clearFocus()
        navigator.leavePage()
        navigator.search(typed, Tab.Explore.name in hidden)
    }
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR).background(Blazix.colors.ground).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A window has no back button of its own, as a browser does, so the bar has one while there is somewhere to go
        // back to, a video's page too: one step at a time, the page down to the small player first.
        if (navigator.canGoBack) IconButton(BlazixIcons.Back, "Back", { navigator.back() })
        IconButton(BlazixIcons.Rows, "Guide", onGuide)
        Box(Modifier.padding(start = 8.dp).clip(BlazixShapes.small).clickable { navigator.leavePage(); navigator.select(Tab.Home) }.padding(horizontal = 6.dp, vertical = 4.dp)) { Wordmark() }
        Row(Modifier.weight(1f).padding(horizontal = 40.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.widthIn(max = SEARCH_MAX).weight(1f, fill = false).fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                // The whole box is the field, so a click anywhere in it puts the cursor there: the line of text
                // alone took clicks before, and one above or below it, or in the margin, did nothing.
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    textStyle = Blazix.type.body.copy(color = Blazix.colors.text),
                    cursorBrush = SolidColor(Blazix.colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go() }),
                    modifier = Modifier.keepsTypedKeys()
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(SEARCH_START)
                        .background(Blazix.colors.ground)
                        .border(1.dp, Blazix.colors.line, SEARCH_START)
                        .focusRequester(searchFocus)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) { go(); true } else false
                        },
                    decorationBox = { field ->
                        Row(Modifier.fillMaxSize().padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (typed.isEmpty()) Text("Search", style = Blazix.type.body.copy(color = Blazix.colors.faint), maxLines = 1)
                                field()
                            }
                            // As on the service's site, a cross clears the words, keeping the cursor in the box.
                            if (typed.isNotEmpty()) {
                                IconButton(BlazixIcons.Close, "Clear search", {
                                    typed = ""
                                    runCatching { searchFocus.requestFocus() }
                                }, Modifier.size(32.dp))
                            }
                        }
                    },
                )
                Box(
                    Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .clip(SEARCH_END)
                        .background(Blazix.colors.surface)
                        .border(1.dp, Blazix.colors.line, SEARCH_END)
                        .clickable { go() },
                    contentAlignment = Alignment.Center,
                ) { Icon(BlazixIcons.Search, "Search", tint = Blazix.colors.text, modifier = Modifier.size(22.dp)) }
            }
            services.listen?.let { listen ->
                Box(
                    Modifier.padding(start = 12.dp).size(40.dp).clip(CircleShape).background(Blazix.colors.surface).clickable {
                        listen { heard -> typed = heard; go() }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(BlazixIcons.Mic, "Search by voice", tint = Blazix.colors.text, modifier = Modifier.size(20.dp)) }
            }
        }
        // The bell: the new video alerts kept here, the reminders and the account's own notifications; where the
        // platform keeps no alerts, the reminders alone.
        if (services.inbox != null) {
            BellButton { navigator.leavePage(); navigator.open(Screen.Notifications) }
        } else {
            IconButton(BlazixIcons.Bell, "Reminders", { navigator.leavePage(); navigator.open(Screen.Reminders) })
        }
        Spacer(Modifier.width(8.dp))
        // As the service's site has it: signed out, the dots for the menu and a Sign in pill; signed in, the
        // account's picture, which opens the same menu with who is signed in at its top.
        val account = rememberAccount()
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            if (account == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(BlazixIcons.DotsUpright, "Settings and more", { menuOpen = true })
                    Spacer(Modifier.width(8.dp))
                    SignInPill { navigator.leavePage(); navigator.open(Screen.Account) }
                }
            } else {
                AvatarButton { menuOpen = true }
            }
            AccountMenu(menuOpen, navigator, onClose = { menuOpen = false })
        }
    }
}

/**
 * The guide down the left of a wide window, in place of the tabs, as the service's site has it. Folded: Home,
 * Shorts, Subscriptions, Explore and You, each an icon over its word. Open: Home, Shorts and Subscriptions; You,
 * with history, playlists, Watch later, liked videos, downloads and moments; the channels followed; Explore,
 * with music and the topics; then Settings and Look & feel.
 */
@Composable
fun SideGuide(navigator: Navigator, open: Boolean, onGo: () -> Unit = {}) {
    CompositionLocalProvider(LocalGuideGo provides { navigator.leavePage(); onGo() }) { GuideLines(navigator, open) }
}

@Composable
private fun GuideLines(navigator: Navigator, open: Boolean) {
    val screen = navigator.current.screen
    val atRoot = screen is Screen.Root
    if (!open) {
        Column(Modifier.width(GUIDE_MINI).fillMaxHeight().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MiniLine(BlazixIcons.Home, "Home", atRoot && navigator.tab == Tab.Home) { navigator.select(Tab.Home) }
            MiniLine(BlazixIcons.Shorts, "Shorts", atRoot && navigator.tab == Tab.Shorts) { navigator.select(Tab.Shorts) }
            MiniLine(BlazixIcons.Queue, "Subscriptions", false) { navigator.openSubscriptions() }
            MiniLine(BlazixIcons.Explore, "Explore", atRoot && navigator.tab == Tab.Explore) { navigator.select(Tab.Explore) }
            MiniLine(BlazixIcons.Person, "You", atRoot && navigator.tab == Tab.Library) { navigator.select(Tab.Library) }
        }
        return
    }
    val library = rememberLibrary()
    Column(Modifier.width(GUIDE_FULL).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        GuideLine(BlazixIcons.Home, "Home", atRoot && navigator.tab == Tab.Home) { navigator.select(Tab.Home) }
        GuideLine(BlazixIcons.Shorts, "Shorts", atRoot && navigator.tab == Tab.Shorts) { navigator.select(Tab.Shorts) }
        GuideLine(BlazixIcons.Queue, "Subscriptions") { navigator.openSubscriptions() }
        GuideDivider()
        GuideHeading("You", onClick = { navigator.select(Tab.Library) })
        GuideLine(BlazixIcons.History, "History", screen == Screen.Saved(SavedList.History)) { navigator.open(Screen.Saved(SavedList.History)) }
        GuideLine(BlazixIcons.Save, "Playlists", screen == Screen.Playlists) { navigator.open(Screen.Playlists) }
        GuideLine(BlazixIcons.Later, "Watch later", screen == Screen.Saved(SavedList.WatchLater)) { navigator.open(Screen.Saved(SavedList.WatchLater)) }
        GuideLine(BlazixIcons.ThumbUp, "Liked videos", screen == Screen.Saved(SavedList.Liked)) { navigator.open(Screen.Saved(SavedList.Liked)) }
        GuideLine(BlazixIcons.Offline, "Downloads", atRoot && navigator.tab == Tab.Offline) { navigator.select(Tab.Offline) }
        GuideLine(BlazixIcons.Star, "Moments", screen == Screen.Moments) { navigator.open(Screen.Moments) }
        if (library.subscriptions.isNotEmpty()) {
            GuideDivider()
            GuideHeading("Subscriptions", onClick = { navigator.open(Screen.Saved(SavedList.Subscriptions)) })
            library.subscriptions.take(GUIDE_CHANNELS).forEach { channel ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(BlazixShapes.small)
                        .clickable { navigator.open(Screen.Channel(channel.id, channel.name)) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Initial(channel.name, Modifier.size(24.dp), picture = channel.picture)
                    Text(channel.name, style = Blazix.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (library.subscriptions.size > GUIDE_CHANNELS) {
                GuideLine(BlazixIcons.Down, "Show more") { navigator.open(Screen.Saved(SavedList.Subscriptions)) }
            }
        }
        GuideDivider()
        GuideHeading("Explore", onClick = { navigator.select(Tab.Explore) })
        GuideLine(BlazixIcons.Music, "Music", screen == Screen.Music) { navigator.open(Screen.Music) }
        Topic.entries.filter { it != Topic.Music }.forEach { topic ->
            GuideLine(topicIcon(topic), topic.title, screen == Screen.TopicPage(topic)) { navigator.open(Screen.TopicPage(topic)) }
        }
        GuideDivider()
        GuideLine(BlazixIcons.Settings, "Settings", screen == Screen.Settings) { navigator.open(Screen.Settings) }
        GuideLine(BlazixIcons.Palette, "Look & feel", screen == Screen.LookAndFeel) { navigator.open(Screen.LookAndFeel) }
        Spacer(Modifier.height(16.dp))
    }
}

/** A topic's icon in the guide. */
private fun topicIcon(topic: Topic): ImageVector = when (topic) {
    Topic.Music -> BlazixIcons.Music
    Topic.News -> BlazixIcons.Globe
    Topic.Sports -> BlazixIcons.Bolt
    Topic.Live -> BlazixIcons.Signal
    Topic.Learning -> BlazixIcons.Sparkle
    Topic.Gaming -> BlazixIcons.Tv
    Topic.Fashion -> BlazixIcons.Palette
    Topic.Vr -> BlazixIcons.Eye
}

@Composable
private fun MiniLine(icon: ImageVector, label: String, chosen: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .fillMaxWidth()
            .clip(BlazixShapes.small)
            .background(if (chosen) Blazix.colors.surface else Color.Transparent)
            .clickable(onClick = guided(onClick))
            .padding(top = 16.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(24.dp))
        Text(label, style = Blazix.type.caption.copy(fontSize = 10.sp, color = Blazix.colors.text), maxLines = 1)
    }
}

@Composable
private fun GuideHeading(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(BlazixShapes.small).clickable(onClick = guided(onClick)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = Blazix.type.title.copy(fontSize = 16.sp))
        Icon(BlazixIcons.Forward, null, tint = Blazix.colors.text, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun GuideDivider() = HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Blazix.colors.raised)

@Composable
private fun GuideLine(icon: ImageVector, label: String, chosen: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(BlazixShapes.small)
            .background(if (chosen) Blazix.colors.surface else Color.Transparent)
            .clickable(onClick = guided(onClick))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(icon, null, tint = if (chosen) Blazix.colors.accent else Blazix.colors.text, modifier = Modifier.size(22.dp))
        Text(label, style = Blazix.type.body.copy(color = Blazix.colors.text, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
    }
}

/**
 * The menu at the end of the bar, as the service's site has it: who is signed in and the way to their account,
 * signing out, the look, private watching, the keys the player answers, settings, and help. Each place opens with
 * the video's page put away, as going anywhere from it does.
 */
@Composable
private fun AccountMenu(open: Boolean, navigator: Navigator, onClose: () -> Unit) {
    val services = services
    val account = rememberAccount()
    val accounts by services.account.accounts.collectAsState()
    val scope = rememberCoroutineScope()
    val prefs = rememberPreferences()
    val look by services.appearance.appearance.collectAsState()
    // The theme's own page inside the menu, as the service's site opens Appearance in place.
    var themes by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (!open) themes = false }
    if (navigator.keysShown) KeysDialog { navigator.keysShown = false }
    fun go(screen: Screen) {
        onClose()
        navigator.leavePage()
        navigator.open(screen)
    }
    DropdownMenu(open, onDismissRequest = onClose, modifier = Modifier.width(300.dp).background(Blazix.colors.surface)) {
        if (themes) {
            MenuLine(BlazixIcons.Back, "Appearance") { themes = false }
            HorizontalDivider(color = Blazix.colors.line)
            Text(
                "Setting applies to this computer only",
                style = Blazix.type.caption,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            for (mode in listOf(ThemeMode.System, ThemeMode.Dark, ThemeMode.Light)) {
                MenuLine(if (look.mode == mode) BlazixIcons.Check else null, themeName(mode)) {
                    services.appearance.update { it.copy(mode = mode) }
                }
            }
            return@DropdownMenu
        }
        if (account != null) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(account, 40)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(account.name ?: "Signed in", style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    account.handle?.let { Text(it, style = Blazix.type.body.copy(color = Blazix.colors.text), maxLines = 1) }
                    Text("Your account", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.padding(top = 6.dp).clickable { go(Screen.Account) })
                }
            }
            HorizontalDivider(color = Blazix.colors.line)
            // The other accounts kept here, each a click away, then adding one more.
            for (other in accounts.accounts.filter { it.id != account.id }) {
                OtherAccountLine(other) {
                    onClose()
                    services.useAccount(other.id, scope)
                }
            }
            MenuLine(BlazixIcons.Plus, "Add another account") {
                services.forgetSignIn()
                go(Screen.SignIn)
            }
            MenuLine(BlazixIcons.Person, "Account") { go(Screen.Account) }
            MenuLine(BlazixIcons.Back, "Sign out") {
                onClose()
                services.account.signOut()
                services.forgetSignIn()
            }
        } else {
            // Accounts signed out of but kept here, to use again with a click.
            for (kept in accounts.accounts) {
                OtherAccountLine(kept) {
                    onClose()
                    services.useAccount(kept.id, scope)
                }
            }
            MenuLine(BlazixIcons.Person, "Sign in") { go(Screen.Account) }
        }
        HorizontalDivider(color = Blazix.colors.line)
        MenuLine(if (look.mode == ThemeMode.Light) BlazixIcons.Sun else BlazixIcons.Moon, "Appearance: ${themeName(look.mode)}", more = true) { themes = true }
        MenuLine(BlazixIcons.Palette, "Look & feel", "Theme, colours, player and layout") { go(Screen.LookAndFeel) }
        MenuLine(BlazixIcons.EyeOff, if (prefs.incognito) "Turn off Incognito" else "Turn on Incognito", "Nothing watched or searched is kept") {
            onClose()
            services.preferences.update { it.copy(incognito = !it.incognito) }
        }
        MenuLine(BlazixIcons.Later, "Time watched") { go(Screen.SettingsPage("wellbeing")) }
        MenuLine(BlazixIcons.Rows, "Keyboard shortcuts") {
            onClose()
            navigator.keysShown = true
        }
        HorizontalDivider(color = Blazix.colors.line)
        MenuLine(BlazixIcons.Settings, "Settings") { go(Screen.Settings) }
        MenuLine(BlazixIcons.Info, "Help and report a problem") { go(Screen.Settings) }
    }
}

/** Another account kept on this computer, in the account menu: its picture and name, used on a click. */
@Composable
private fun OtherAccountLine(account: Account, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(account, 24)
        Text(account.name ?: account.handle ?: "Signed in", style = Blazix.type.body.copy(color = Blazix.colors.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The theme's name as the menu says it. */
private fun themeName(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> "Device theme"
    ThemeMode.Dark -> "Dark theme"
    ThemeMode.Light -> "Light theme"
}

/** A line of the menu: its icon, or room for one, its words, and an arrow when it opens more. */
@Composable
private fun MenuLine(icon: ImageVector?, label: String, detail: String? = null, more: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = Blazix.colors.text, modifier = Modifier.size(22.dp)) else Spacer(Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = Blazix.type.body.copy(color = Blazix.colors.text), maxLines = 1)
            detail?.let { Text(it, style = Blazix.type.caption, maxLines = 1) }
        }
        if (more) Icon(BlazixIcons.Forward, null, tint = Blazix.colors.muted, modifier = Modifier.size(18.dp))
    }
}

/** The keys the player and the window answer, as the service's site lists its own. */
@Composable
private fun KeysDialog(onClose: () -> Unit) {
    val keys = listOf(
        "Space or K" to "Play and pause",
        "J and L" to "Back and on 10 seconds",
        "← and →" to "Back and on 5 seconds",
        "Ctrl + ← →" to "The chapter before and the next",
        ", and ." to "A frame back and on, while paused",
        "< and >" to "Slower and faster",
        "0 to 9" to "Jump to the start, or to 10% to 90%",
        "Home and End" to "The start and the end",
        "↑ and ↓" to "Louder and quieter",
        "↑ and ↓ in Shorts" to "The previous and the next short",
        "Shift + N, Shift + P" to "The next video and the one before",
        "F" to "Full screen",
        "T" to "Theater mode",
        "I" to "Small player",
        "P" to "Picture in picture",
        "Ctrl + V" to "Open a link copied",
        "C" to "Captions",
        "M" to "Sound off and on",
        "/" to "Search",
        "?" to "This list",
        "Escape or mouse back" to "Leave full screen, or go back",
    )
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.width(420.dp).clip(BlazixShapes.card).background(Blazix.colors.surface).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Keyboard shortcuts", style = Blazix.type.heading)
            keys.forEach { (key, does) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(does, style = Blazix.type.body.copy(color = Blazix.colors.text), modifier = Modifier.weight(1f))
                    Text(key, style = Blazix.type.label, modifier = Modifier.clip(BlazixShapes.small).background(Blazix.colors.raised).padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
            Text("Close", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.align(Alignment.End).clip(BlazixShapes.pill).clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/** Sign in, bordered with the person's outline beside it, at the end of the bar while no one is signed in. */
@Composable
private fun SignInPill(onClick: () -> Unit) {
    Row(
        Modifier.height(36.dp).clip(BlazixShapes.pill).border(1.dp, Blazix.colors.line, BlazixShapes.pill).clickable(onClick = onClick).padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(BlazixIcons.Person, null, tint = Blazix.colors.accent, modifier = Modifier.size(22.dp))
        Text("Sign in", style = Blazix.type.label.copy(color = Blazix.colors.accent, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** What a line of the guide does first, before going where it leads: put the open video away, close the guide over the page. */
private val LocalGuideGo = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun guided(onClick: () -> Unit): () -> Unit {
    val first = LocalGuideGo.current
    return { first(); onClick() }
}

/** Puts the open video's page away into the small player, as going anywhere else from it does on the service's site. */
internal fun Navigator.leavePage() {
    if (player.expanded) player.minimize()
}

/**
 * The guide over everything, sliding in from the left with the rest dimmed behind it, as the service's site opens
 * it over a video's page, or in a window too narrow for it to stay open down the side. It has its own button and
 * name along its top, as the bar under it does; a click outside it, or on a place in it, closes it.
 */
@Composable
fun GuideDrawer(navigator: Navigator, open: Boolean, onClose: () -> Unit) {
    val shade by animateFloatAsState(if (open) 1f else 0f, tween(BlazixMotion.QUICK_MS), label = "guide shade")
    if (shade > 0f) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = shade }
                .background(Color.Black.copy(alpha = 0.5f))
                // Only while open: fading away, it lets clicks through to what is under it.
                .then(if (open) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose) else Modifier),
        )
    }
    AnimatedVisibility(
        open,
        enter = slideInHorizontally(tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) { -it },
        exit = slideOutHorizontally(tween(BlazixMotion.QUICK_MS)) { -it },
    ) {
        Column(Modifier.width(GUIDE_FULL).fillMaxHeight().background(Blazix.colors.ground)) {
            Row(Modifier.height(TOP_BAR).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(BlazixIcons.Rows, "Close the guide", onClose)
                Box(
                    Modifier.padding(start = 8.dp).clip(BlazixShapes.small).clickable { onClose(); navigator.leavePage(); navigator.select(Tab.Home) }.padding(horizontal = 6.dp, vertical = 4.dp),
                ) { Wordmark() }
            }
            SideGuide(navigator, open = true, onGo = onClose)
        }
    }
}

/** How many columns of cards a wide feed of [width] holds. */
fun wideColumns(width: Dp): Int = when {
    // As the service's site counts them: three large cards to a row across the usual sizes of a computer's window.
    width < 900.dp -> 2
    width < 2000.dp -> 3
    width < 2600.dp -> 4
    else -> 5
}

private val TOP_BAR = 56.dp
private val SEARCH_MAX = 640.dp
private val SEARCH_START = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
private val SEARCH_END = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
private const val GUIDE_CHANNELS = 12
private const val WIDE_MAX_COLUMNS = 6
