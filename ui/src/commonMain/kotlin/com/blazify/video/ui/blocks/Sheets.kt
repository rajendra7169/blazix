package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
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
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/** Asks for a name, such as a new playlist's. */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDone: (String) -> Unit, onDismiss: () -> Unit, hint: String = "Name") {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = Blazix.type.heading)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = Blazix.type.body,
                cursorBrush = SolidColor(Blazix.colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone(text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onDismiss).padding(14.dp, 10.dp))
                PrimaryButton(confirm, onClick = { onDone(text) })
            }
        }
    }
}

/**
 * Where to keep a video: Watch later, any of the person's playlists, or a new
 * one. Each row is a switch, so a video can be in several at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(video: SavedVideo, onDismiss: () -> Unit) {
    val services = services
    val library = rememberLibrary()
    var naming by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Blazix.colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Save to", style = Blazix.type.heading, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
            SaveRow(BlazixIcons.Later, "Watch later", library.isInWatchLater(video.id)) { services.library.toggleWatchLater(video) }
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
        NameDialog("New playlist", "", "Create", onDone = { name ->
            services.library.createPlaylist(name, video)
            naming = false
        }, onDismiss = { naming = false })
    }
}

@Composable
private fun SaveRow(icon: ImageVector, title: String, on: Boolean, detail: String? = null, onClick: () -> Unit) {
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
            if (on) Icon(BlazixIcons.Check, "Saved here", tint = Blazix.colors.onAccent, modifier = Modifier.size(16.dp))
        }
        Box(Modifier.width(0.dp))
    }
}

/** "1 video", "12 videos". */
fun videosText(count: Int): String = if (count == 1) "1 video" else "$count videos"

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
