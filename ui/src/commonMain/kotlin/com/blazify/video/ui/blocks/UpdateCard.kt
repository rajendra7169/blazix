package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.UpdateStatus
import com.blazify.video.ui.frame.UpdateStep
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes

/**
 * A newer version of the app: what's new, and Update or Later, then how far fetching it has got. It redraws only
 * as something changes, such as more of the file arriving, and never moves by itself.
 */
@Composable
fun UpdateCard(updates: AppUpdates, status: UpdateStatus, metered: Boolean, modifier: Modifier = Modifier) {
    val release = status.release ?: return
    var expanded by rememberSaveable(release.versionName) { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(BlazixIcons.Refresh, null, tint = Blazix.colors.accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Blazix ${release.versionName} is available", style = Blazix.type.title)
                Text("You have ${updates.installed}", style = Blazix.type.caption)
            }
        }
        if (release.notes.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("What's new", style = Blazix.type.label)
                Text(
                    release.notes,
                    style = Blazix.type.body.copy(color = Blazix.colors.muted),
                    maxLines = if (expanded) Int.MAX_VALUE else NOTES_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
                if (release.notes.lines().size > NOTES_LINES || release.notes.length > NOTES_CHARS) {
                    Text(
                        if (expanded) "Less" else "More",
                        style = Blazix.type.label.copy(color = Blazix.colors.accent),
                        modifier = Modifier.clip(BlazixShapes.pill).clickable { expanded = !expanded }.padding(vertical = 4.dp),
                    )
                }
            }
        }
        when (status.step) {
            UpdateStep.Downloading -> {
                ProgressLine(if (status.total > 0) status.done.toFloat() / status.total else 0f)
                Text(
                    if (status.total > 0) "Downloading… ${megabytes(status.done)} of ${megabytes(status.total)}" else "Downloading… ${megabytes(status.done)}",
                    style = Blazix.type.caption,
                )
            }
            UpdateStep.Verifying -> Text("Checking the download…", style = Blazix.type.caption)
            UpdateStep.NeedsPermission -> Text("Let Blazix install apps, then come back here. Android asks this once.", style = Blazix.type.caption)
            UpdateStep.Ready -> Text("Downloaded and checked. Android asks you to confirm the update.", style = Blazix.type.caption)
            UpdateStep.Failed -> Text(status.problem ?: "The update couldn't be downloaded.", style = Blazix.type.caption.copy(color = Blazix.colors.accent))
            else -> if (metered && status.total > 0) Text("You're on mobile data. The update is ${megabytes(status.total)}.", style = Blazix.type.caption)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            val busy = status.step == UpdateStep.Downloading || status.step == UpdateStep.Verifying
            TextAction(if (busy) "Cancel" else "Later") { if (busy) updates.cancel() else updates.later() }
            if (status.step != UpdateStep.Verifying) {
                val label = when (status.step) {
                    UpdateStep.Downloading -> null
                    UpdateStep.NeedsPermission -> "Allow"
                    UpdateStep.Ready -> "Install"
                    UpdateStep.Failed -> "Try again"
                    else -> "Update"
                }
                label?.let { PrimaryButton(it, onClick = updates::update) }
            }
        }
    }
}

/** A quiet word to tap, beside the main button. */
@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Text(label, style = Blazix.type.label.copy(color = Blazix.colors.muted), modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onClick).padding(14.dp, 10.dp))
}

/** How much is fetched, as a bar: drawn again only as the share changes. */
@Composable
private fun ProgressLine(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(4.dp).clip(BlazixShapes.pill).background(Blazix.colors.line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).clip(BlazixShapes.pill).background(Blazix.colors.accent))
    }
}

/** 31457280 as "30 MB", 900000 as "0.9 MB". */
internal fun megabytes(bytes: Long): String {
    val mb = bytes / 1_048_576.0
    return if (mb >= 10) "${mb.toLong()} MB" else "${(mb * 10).toLong() / 10.0} MB"
}

private const val NOTES_LINES = 5
private const val NOTES_CHARS = 280
