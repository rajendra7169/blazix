package com.blazify.video.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.blazify.video.ui.blocks.ActionPill
import com.blazify.video.ui.blocks.ConfirmDialog
import com.blazify.video.ui.blocks.Initial
import com.blazify.video.ui.blocks.NameDialog
import com.blazify.video.ui.blocks.PlaceRow
import com.blazify.video.ui.blocks.Toggle
import com.blazify.video.ui.frame.rememberLibrary
import com.blazify.video.ui.frame.services
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * The person's groups of followed channels, such as News or Music: made, named, filled and
 * taken apart here. Each group becomes a chip over the subscriptions feed on Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelGroupsSheet(onClose: () -> Unit) {
    val services = services
    val library = rememberLibrary()
    var open by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val group = library.groups.firstOrNull { it.id == open }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Blazix.colors.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (group == null) {
                Text("Channel groups", style = Blazix.type.heading)
                Text("Group the channels you follow, such as News or Music. Each group becomes a chip over your subscriptions on Home.", style = Blazix.type.caption)
                library.groups.forEach { each ->
                    PlaceRow(BlazixIcons.Rows, each.name, "${each.channelIds.size} ${if (each.channelIds.size == 1) "channel" else "channels"}", { open = each.id })
                }
                ActionPill(BlazixIcons.Plus, "New group", { naming = true })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(group.name, style = Blazix.type.heading, modifier = Modifier.weight(1f))
                    Text("Done", style = Blazix.type.label.copy(color = Blazix.colors.accent), modifier = Modifier.clip(BlazixShapes.pill).clickable { open = null }.padding(12.dp, 8.dp))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill(BlazixIcons.Edit, "Rename", { renaming = true })
                    ActionPill(BlazixIcons.Trash, "Delete", { deleting = true })
                }
                Text("Pick the channels in this group.", style = Blazix.type.caption)
                library.subscriptions.forEach { channel ->
                    val inside = channel.id in group.channelIds
                    Row(
                        Modifier.fillMaxWidth().clip(BlazixShapes.small).clickable { services.library.toggleInGroup(group.id, channel.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(36.dp)) {
                            Initial(channel.name, Modifier.size(36.dp))
                            AsyncImage(channel.picture, null, Modifier.size(36.dp).clip(CircleShape))
                        }
                        Text(channel.name, style = Blazix.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Toggle(inside)
                    }
                }
                if (library.subscriptions.isEmpty()) Text("Follow channels first, then put them in groups.", style = Blazix.type.caption)
            }
        }
    }
    if (naming) {
        NameDialog("New group", "", "Create", hint = "Such as News or Music", onDismiss = { naming = false }, onDone = { name ->
            open = services.library.createGroup(name)
            naming = false
        })
    }
    if (renaming && group != null) {
        NameDialog("Rename group", group.name, "Save", onDismiss = { renaming = false }, onDone = { name ->
            services.library.renameGroup(group.id, name)
            renaming = false
        })
    }
    if (deleting && group != null) {
        ConfirmDialog("Delete this group?", "The channels stay followed; only the group goes.", "Delete", onConfirm = {
            services.library.deleteGroup(group.id)
            deleting = false
            open = null
        }, onDismiss = { deleting = false })
    }
}
