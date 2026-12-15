package com.blazify.video.ui.blocks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import com.blazify.video.core.update.UpdateFeeds
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.StarAsk
import kotlinx.coroutines.delay

/** Where the star is asked for: the repository's page on GitHub. */
const val STAR_PAGE = "https://github.com/${UpdateFeeds.GITHUB_REPO}"

/**
 * Asks for a star as Blazify does: a gold star with a play mark engraved in it, two lines and two buttons. "Star it"
 * opens GitHub and "Already starred" says so; either way it never asks again. Tapping beside it only puts it off
 * until the next ask.
 */
@Composable
fun StarPromptDialog(onStar: () -> Unit, onLater: () -> Unit, onAlreadyStarred: () -> Unit) {
    PromptCard(
        title = "Enjoying Blazix?",
        onDismissRequest = onLater,
        buttons = PromptButtons(primary = "Star it", onPrimary = onStar, secondary = "Already starred", onSecondary = onAlreadyStarred),
        art = { time -> drawStar(time) },
    ) {
        PromptBody("A star on GitHub helps others find it. It's free, with no ads.")
    }
}

/**
 * Asks once a launch at most, when [ask] says one is due: after the launch's look for a newer version has had its
 * say, and not when that found one to offer, nor while a video [playing]. Shown only while not [hold], as while a
 * video fills the screen.
 */
@Composable
fun StarPromptHost(ask: StarAsk, updates: AppUpdates?, playing: () -> Boolean, hold: Boolean) {
    var showing by remember { mutableStateOf(false) }
    val uris = LocalUriHandler.current
    LaunchedEffect(ask) {
        // The app looks for a newer version a few seconds after it opens; one ask per launch, and an update goes first.
        delay(STAR_WAIT_MS)
        val update = updates?.status?.value
        if (update != null && update.offering && !update.hidden) return@LaunchedEffect
        if (playing()) return@LaunchedEffect
        if (ask.due()) {
            ask.shown()
            showing = true
        }
    }
    if (!showing || hold) return
    StarPromptDialog(
        onStar = {
            showing = false
            ask.stop()
            runCatching { uris.openUri(STAR_PAGE) }
        },
        onLater = { showing = false },
        onAlreadyStarred = {
            showing = false
            ask.stop()
        },
    )
}

/** How long after opening the star waits, past the update look (eight seconds in) and its answer. */
private const val STAR_WAIT_MS = 14_000L
