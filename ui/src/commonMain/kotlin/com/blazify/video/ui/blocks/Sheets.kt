package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.blazify.video.core.account.AccountPlaylist
import com.blazify.video.core.account.PlaylistPrivacy
import com.blazify.video.core.library.SavedPlaylist
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.frame.Navigator
import com.blazify.video.ui.frame.Screen
import com.blazify.video.ui.frame.Services
import com.blazify.video.ui.frame.rememberAccount
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/** Asks for a name, such as a new playlist's. */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDone: (String) -> Unit, onDismiss: () -> Unit, hint: String = "Name") {
    var text by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = Blazix.type.heading)
            NameField(text, { text = it }, hint, onDone = { onDone(text) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onDismiss).padding(14.dp, 10.dp))
                PrimaryButton(confirm, onClick = { onDone(text) })
            }
        }
    }
}

/** The one line a name is typed in, focused with the keyboard up as it shows. */
@Composable
private fun NameField(text: String, onChange: (String) -> Unit, hint: String, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Blazix.type.body,
        cursorBrush = SolidColor(Blazix.colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.keepsTypedKeys().fillMaxWidth().focusRequester(focus),
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(BlazixShapes.small).background(Blazix.colors.raised).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text(hint, style = Blazix.type.body.copy(color = Blazix.colors.faint))
                field()
            }
        },
    )
}

/**
 * A new playlist, for someone signed in: its name, and where it is kept: on their account, where
 * every device they sign in to has it, seen by whom they choose, or on this phone only.
 */
@Composable
fun NewPlaylistDialog(onPhone: (String) -> Unit, onAccount: (String, PlaylistPrivacy) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var onTheAccount by remember { mutableStateOf(true) }
    var privacy by remember { mutableStateOf(PlaylistPrivacy.OnlyYou) }
    fun create() = if (onTheAccount) onAccount(text, privacy) else onPhone(text)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("New playlist", style = Blazix.type.heading)
            NameField(text, { text = it }, "Name", onDone = ::create)
            ChoiceCards(
                listOf(
                    Choice(true, "On your account", "On the service, on every device you sign in to"),
                    Choice(false, "On this phone", "Kept here only"),
                ),
                onTheAccount,
                { onTheAccount = it },
            )
            if (onTheAccount) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Who can see it", style = Blazix.type.label)
                    Segments(PlaylistPrivacy.entries, privacy, { it.title }, { privacy = it })
                    Text(privacy.help, style = Blazix.type.caption)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onDismiss).padding(14.dp, 10.dp))
                PrimaryButton("Create", onClick = ::create)
            }
        }
    }
}

/**
 * The new playlist the Library and the Playlists page make, empty, opened once made: on this phone,
 * or for someone signed in, on their account if they choose, once the service has made it. The work
 * goes on in [scope], the screen's own, as the dialog closes at once; [onProblem] hears when the
 * service didn't make it.
 */
@Composable
fun NewPlaylistAsk(navigator: Navigator, scope: CoroutineScope, onClose: () -> Unit, onProblem: (String) -> Unit) {
    val services = services
    fun onPhone(name: String) {
        navigator.open(Screen.MyPlaylist(services.library.createPlaylist(name, null)))
        onClose()
    }
    if (rememberAccount() == null) return NameDialog("New playlist", "", "Create", onDone = ::onPhone, onDismiss = onClose)
    NewPlaylistDialog(onPhone = ::onPhone, onAccount = { name, privacy ->
        onClose()
        scope.launch {
            val id = services.makeOnAccount(name, privacy, emptyList())
            if (id == null) onProblem(MAKE_FAILED) else navigator.open(Screen.Playlist(id, name.trim().ifEmpty { DEFAULT_NAME }))
        }
    }, onDismiss = onClose)
}

/**
 * Sends a change to the account away from the screen's thread, and sees it through even when the
 * sheet or screen that sent it closes straight after, as one often does.
 */
suspend fun <T> sent(work: suspend () -> T): T = withContext(NonCancellable + Dispatchers.Default) { work() }

/**
 * Makes a playlist named [name] on the account, seen as [privacy] says, holding [videos], and keeps it
 * among the library's playlists so it shows there at once. Its id, or null when the service didn't make it.
 */
suspend fun Services.makeOnAccount(name: String, privacy: PlaylistPrivacy, videos: List<SavedVideo>): String? {
    val id = sent { engine.accountPlaylists.create(name, privacy, videos.map { it.id }) } ?: return null
    library.keepPlaylist(SavedPlaylist(id, name.trim().ifEmpty { DEFAULT_NAME }, account.current?.name, videos.firstOrNull()?.picture, videosText(videos.size)))
    return id
}

/** What a playlist with no name typed is called, as the service calls it. */
private const val DEFAULT_NAME = "My playlist"

/** Said when the service didn't make a playlist on the account. */
const val MAKE_FAILED = "The playlist couldn't be made on your account. Try again."

/** The mark for who can see a playlist: the world for public, a link for unlisted, a lock for private. */
val PlaylistPrivacy.icon: ImageVector
    get() = when (this) {
        PlaylistPrivacy.Anyone -> BlazixIcons.Globe
        PlaylistPrivacy.Unlisted -> BlazixIcons.Link
        PlaylistPrivacy.OnlyYou -> BlazixIcons.Lock
    }

/** Who can see one of the account's playlists, to choose: Public, Unlisted or Private, each with what it means. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySheet(chosen: PlaylistPrivacy?, onPick: (PlaylistPrivacy) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Who can see it", style = Blazix.type.heading, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
            PlaylistPrivacy.entries.forEach { each ->
                SaveRow(each.icon, each.title, each == chosen, detail = each.help, onLabel = "Chosen") { onPick(each) }
            }
        }
    }
}

/**
 * Where to keep a video: Watch later, any of the person's playlists, or a new
 * one. Each row is a switch, so a video can be in several at once. Signed in,
 * the account's own playlists come first, ticked where the video is in them,
 * and a tick puts it in or takes it out there too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(video: SavedVideo, onDismiss: () -> Unit) {
    val services = services
    val library = rememberLibrary()
    val account = rememberAccount()
    val scope = rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    // The account's own playlists, read as the sheet opens: null until they come.
    var onAccount by remember { mutableStateOf<List<AccountPlaylist>?>(null) }
    var unread by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // Ticks changed here, by playlist, ahead of the service saying so, and the ones on their way.
    val ticked = remember { mutableStateMapOf<String, Boolean>() }
    val sending = remember { mutableStateMapOf<String, Boolean>() }
    // The name of a playlist being made on the account, shown as a row until it is.
    var making by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(account != null, attempt) {
        if (account == null) return@LaunchedEffect
        unread = false
        val found = offScreen { services.engine.accountPlaylists.forVideo(video.id) }
        if (found == null) unread = true else onAccount = found
    }
    LaunchedEffect(problem) {
        if (problem != null) {
            delay(PROBLEM_MS)
            problem = null
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Blazix.colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("Save to", style = Blazix.type.heading, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
            SaveRow(BlazixIcons.Later, "Watch later", library.isInWatchLater(video.id)) {
                val now = !library.isInWatchLater(video.id)
                services.library.toggleWatchLater(video)
                // Signed in, the account's Watch later follows.
                if (account != null) {
                    scope.launch { sent { if (now) services.engine.actions.addToWatchLater(video.id) else services.engine.actions.removeFromWatchLater(video.id) } }
                }
            }
            if (account != null) {
                SaveHeading("On your account")
                val lists = onAccount
                when {
                    unread -> Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Your account's playlists couldn't be read.", style = Blazix.type.caption, modifier = Modifier.weight(1f, fill = false))
                        Text("Try again", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable { attempt++ }.padding(vertical = 4.dp))
                    }
                    lists == null -> repeat(2) { SaveRowSkeleton() }
                    else -> {
                        making?.let { SaveRow(BlazixIcons.Save, it, false, detail = "Making it on your account…", onLabel = "") {} }
                        lists.forEach { playlist ->
                            val on = ticked[playlist.id] ?: playlist.holds
                            SaveRow(playlist.privacy?.icon ?: BlazixIcons.Save, playlist.title, on, detail = playlist.privacy?.title) {
                                if (sending[playlist.id] == true) return@SaveRow
                                ticked[playlist.id] = !on
                                sending[playlist.id] = true
                                scope.launch {
                                    val engine = services.engine.accountPlaylists
                                    val done = sent { if (on) engine.remove(playlist.id, video.id) else engine.add(playlist.id, video.id) }
                                    sending[playlist.id] = false
                                    if (!done) {
                                        ticked[playlist.id] = on
                                        problem = if (on) "It couldn't be taken out of ${playlist.title}. Try again." else "It couldn't be added to ${playlist.title}. Try again."
                                    }
                                }
                            }
                        }
                        if (lists.isEmpty() && making == null) {
                            Text("No playlists on your account yet.", style = Blazix.type.caption, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                        }
                    }
                }
                problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent), modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
                if (library.myPlaylists.isNotEmpty()) SaveHeading("On this phone")
            }
            library.myPlaylists.forEach { playlist ->
                SaveRow(BlazixIcons.Save, playlist.name, playlist.has(video.id), detail = videosText(playlist.videos.size)) {
                    services.library.toggleInPlaylist(playlist.id, video)
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable { naming = true }.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Blazix.colors.accent), contentAlignment = Alignment.Center) {
                    Text("+", style = Blazix.type.heading.copy(color = Blazix.colors.onAccent))
                }
                Text("New playlist", style = Blazix.type.title)
            }
        }
    }
    if (naming) {
        val onPhone = { name: String ->
            services.library.createPlaylist(name, video)
            naming = false
        }
        if (account == null) {
            NameDialog("New playlist", "", "Create", onDone = onPhone, onDismiss = { naming = false })
        } else {
            NewPlaylistDialog(onPhone = onPhone, onAccount = { name, privacy ->
                naming = false
                making = name.trim().ifEmpty { DEFAULT_NAME }
                scope.launch {
                    val id = services.makeOnAccount(name, privacy, listOf(video))
                    if (id == null) {
                        problem = MAKE_FAILED
                    } else {
                        services.engine.accountPlaylists.known(id)?.let { made -> onAccount = listOf(made) + onAccount.orEmpty() }
                    }
                    making = null
                }
            }, onDismiss = { naming = false })
        }
    }
}

/** How long a change the account didn't take is said in the sheet. */
private const val PROBLEM_MS = 3500L

/** A small heading over a part of the Save sheet, such as On your account. */
@Composable
private fun SaveHeading(title: String) {
    Text(title, style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))
}

/** A row's stand-in while the account's playlists load. */
@Composable
private fun SaveRowSkeleton() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Shimmer(Modifier.size(36.dp).clip(CircleShape))
        Shimmer(Modifier.fillMaxWidth(0.5f).height(14.dp).clip(BlazixShapes.pill))
    }
}

@Composable
private fun SaveRow(icon: ImageVector, title: String, on: Boolean, detail: String? = null, onLabel: String = "Saved here", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Blazix.colors.raised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Blazix.colors.accent, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Blazix.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = Blazix.type.caption) }
        }
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (on) Blazix.colors.accent else Blazix.colors.raised),
            contentAlignment = Alignment.Center,
        ) {
            if (on) Icon(BlazixIcons.Check, onLabel, tint = Blazix.colors.onAccent, modifier = Modifier.size(16.dp))
        }
        Box(Modifier.width(0.dp))
    }
}

/** "1 video", "12 videos". */
fun videosText(count: Int): String = if (count == 1) "1 video" else "$count videos"

/** "1 song", "12 songs". */
fun songsText(count: Int): String = if (count == 1) "1 song" else "$count songs"

/** Asks before something that can't be undone, such as deleting a playlist. */
@Composable
fun ConfirmDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, dismiss: String = "Cancel") {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = Blazix.type.heading)
            Text(message, style = Blazix.type.body.copy(color = Blazix.colors.muted))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(dismiss, style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onDismiss).padding(14.dp, 10.dp))
                PrimaryButton(confirm, onClick = onConfirm)
            }
        }
    }
}
