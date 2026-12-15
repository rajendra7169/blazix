package com.blazify.video.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.UpdateStatus
import com.blazify.video.ui.frame.UpdateStep
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.icon_glyph_white
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import org.jetbrains.compose.resources.imageResource

/**
 * When the update popup shows. By itself, as the app opens and finds a newer version, until the person says Later to
 * it; and whenever they ask, from the account page or Settings, even after Later.
 */
object UpdatePrompt {
    /** Asked for: shows the version found, or the one a look now finds, even after Later. */
    var asked by mutableStateOf(false)

    /** The version closed while it downloads, which shows again only when asked for. */
    internal var closedFor by mutableStateOf<String?>(null)

    /** Opens the popup: at once for a version already found, otherwise once a look now finds one. */
    fun open(updates: AppUpdates) {
        asked = true
        if (!updates.status.value.offering) updates.checkNow()
    }
}

/** The update popup, over the whole app, while [UpdatePrompt] says it shows. [hold] keeps it back, as over a video playing. */
@Composable
fun UpdatePromptHost(updates: AppUpdates, metered: () -> Boolean, hold: Boolean) {
    val status by updates.status.collectAsState()
    // Asked, and nothing newer: nothing to show, and the next version found by itself waits for its own turn.
    LaunchedEffect(status.step) {
        if (status.step == UpdateStep.UpToDate || status.step == UpdateStep.CheckFailed) UpdatePrompt.asked = false
    }
    val release = status.release ?: return
    val asked = UpdatePrompt.asked
    val show = status.offering && (asked || (!hold && !status.hidden && UpdatePrompt.closedFor != release.versionName))
    if (!show) return
    UpdatePopup(
        updates,
        status,
        metered(),
        onLater = {
            UpdatePrompt.asked = false
            updates.later()
        },
        onClose = {
            UpdatePrompt.asked = false
            // Tapped beside it while the update is on its way: it carries on, and shows in Settings and on the account
            // page. Otherwise it is the same as Later.
            if (status.step in UNDER_WAY) UpdatePrompt.closedFor = release.versionName else updates.later()
        },
    )
}

/**
 * A newer version, as Blazify offers its own: a rocket climbing out of the card, what's new, and Update or Later,
 * then how far fetching it has got, all in the card.
 */
@Composable
fun UpdatePopup(updates: AppUpdates, status: UpdateStatus, metered: Boolean, onLater: () -> Unit, onClose: () -> Unit) {
    val release = status.release ?: return
    val logo = imageResource(Res.drawable.icon_glyph_white)
    PromptCard(
        title = updateTitle(release.versionName),
        onDismissRequest = onClose,
        buttons = updateButtons(updates, status, onLater),
        art = { time -> drawRocket(time, logo) },
    ) {
        UpdateDetails(updates, status, metered)
    }
}

/** The popup's card on its own, still, for the tests. */
@Composable
fun UpdatePopupCard(updates: AppUpdates, status: UpdateStatus, metered: Boolean, logo: ImageBitmap, onLater: () -> Unit) {
    val release = status.release ?: return
    PromptCardLayout(updateTitle(release.versionName), updateButtons(updates, status, onLater), time = 0.15f, art = { drawRocket(it, logo) }) {
        UpdateDetails(updates, status, metered)
    }
}

private fun updateTitle(version: String) = "Blazix $version is here"

private fun updateButtons(updates: AppUpdates, status: UpdateStatus, onLater: () -> Unit): PromptButtons = when (status.step) {
    UpdateStep.Downloading -> PromptButtons(null, {}, "Cancel", updates::cancel)
    UpdateStep.Verifying -> PromptButtons(null, {}, null, {})
    UpdateStep.NeedsPermission -> PromptButtons("Allow", updates::update, "Later", onLater)
    UpdateStep.Ready -> PromptButtons("Install", updates::update, "Later", onLater)
    UpdateStep.Failed -> PromptButtons("Try again", updates::update, "Later", onLater)
    else -> PromptButtons("Update", updates::update, "Later", onLater)
}

/** What's new, then where the update has got to. */
@Composable
private fun UpdateDetails(updates: AppUpdates, status: UpdateStatus, metered: Boolean) {
    val release = status.release ?: return
    Column(
        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PromptBody(release.notes.ifBlank { "New features and fixes are ready. Your videos, library and settings stay just as they are." })
        PromptBody("You have ${updates.installed}", color = Blazix.colors.faint)
    }
    val accent = Blazix.colors.accent
    when (status.step) {
        UpdateStep.Downloading -> {
            ProgressLine(if (status.total > 0) status.done.toFloat() / status.total else 0f)
            PromptBody(if (status.total > 0) "Downloading… ${megabytes(status.done)} of ${megabytes(status.total)}" else "Downloading… ${megabytes(status.done)}")
        }
        UpdateStep.Verifying -> PromptBody("Checking the download…")
        UpdateStep.NeedsPermission -> PromptBody("Let Blazix install apps, then come back here. Android asks this once.", color = accent)
        UpdateStep.Ready -> PromptBody("Downloaded and checked. Android asks you to confirm the update.")
        UpdateStep.Failed -> PromptBody(status.problem ?: "The update couldn't be downloaded.", color = accent)
        else -> if (metered && status.total > 0) PromptBody("You're on mobile data. The update is ${megabytes(status.total)}.")
    }
}

/** How much is fetched, as a bar: drawn again only as the share changes. */
@Composable
private fun ProgressLine(fraction: Float) {
    Box(Modifier.padding(top = 12.dp, bottom = 6.dp).fillMaxWidth().height(4.dp).clip(BlazixShapes.pill).background(Blazix.colors.line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).clip(BlazixShapes.pill).background(Blazix.colors.accent))
    }
}

/** Under Settings › About's Check for updates: what the last look found, or how far the update has got. */
fun updateHelp(status: UpdateStatus): String = when {
    status.step == UpdateStep.Checking -> "Looking…"
    status.step == UpdateStep.Downloading && status.total > 0 ->
        "Downloading Blazix ${status.release?.versionName}… ${(status.done * 100 / status.total).coerceIn(0, 100)}%"
    status.offering -> "Blazix ${status.release?.versionName} is available"
    status.step == UpdateStep.UpToDate -> "You have the newest version"
    status.step == UpdateStep.CheckFailed -> "Couldn't reach the website or GitHub. Try again later"
    else -> "Blazix looks once a day by itself"
}

/** 31457280 as "30 MB", 900000 as "0.9 MB". */
internal fun megabytes(bytes: Long): String {
    val mb = bytes / 1_048_576.0
    return if (mb >= 10) "${mb.toLong()} MB" else "${(mb * 10).toLong() / 10.0} MB"
}

/** Steps where the update is on its way, which closing the popup doesn't stop. */
private val UNDER_WAY = setOf(UpdateStep.Downloading, UpdateStep.Verifying, UpdateStep.NeedsPermission, UpdateStep.Ready)
