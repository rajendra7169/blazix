package com.blazify.video.ui.frame

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import com.blazify.video.ui.blocks.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blazify.video.core.settings.Preferences
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.icon_glyph
import com.blazify.video.ui.theme.Blazix
import org.jetbrains.compose.resources.painterResource

/**
 * Whether the app is covered until the person unlocks it, as Lock Blazix asks: when the app
 * opens, and when it comes back after being away as long as they chose. Kept outside any
 * screen, so the platform can tell it as the app comes and goes.
 */
object AppLock {
    var locked by mutableStateOf(false)
        private set

    private var opened = false
    private var leftAt: Long? = null

    /** True while the phone's own lock is asking, which takes the app out of sight without leaving it. */
    var asking = false

    /** The app has opened: covered when the lock is on, once per start of the app. */
    fun opened(prefs: Preferences) {
        if (opened) return
        opened = true
        if (prefs.appLock) locked = true
    }

    /** The app went out of sight at [now], in milliseconds. */
    fun left(now: Long) {
        if (!asking) leftAt = now
    }

    /** The app is back in sight at [now]: covered again when it was away at least as long as chosen. */
    fun cameBack(prefs: Preferences, now: Long) {
        val away = leftAt ?: return
        leftAt = null
        if (prefs.appLock && now - away >= prefs.lockAfter * 60_000L) locked = true
    }

    /** The person proved it is them. */
    fun unlocked() {
        locked = false
    }
}

/**
 * What shows over the whole app while it is locked: the mark, the words, and a button that asks
 * for the phone's own lock, which also asks by itself as the cover appears.
 */
@Composable
internal fun LockCover(unlock: ((onDone: (Boolean) -> Unit) -> Unit)?) {
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(tries) {
        val ask = unlock ?: return@LaunchedEffect AppLock.unlocked()
        AppLock.asking = true
        ask { ok ->
            AppLock.asking = false
            if (ok) AppLock.unlocked()
        }
    }
    Box(
        Modifier.fillMaxSize().background(Blazix.colors.ground)
            // Nothing under the cover can be touched.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(painterResource(Res.drawable.icon_glyph), contentDescription = null, modifier = Modifier.size(84.dp))
            Text("Blazix is locked", style = Blazix.type.heading)
            Text("Unlock to carry on", style = Blazix.type.caption)
            PrimaryButton("Unlock", onClick = { tries++ }, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
