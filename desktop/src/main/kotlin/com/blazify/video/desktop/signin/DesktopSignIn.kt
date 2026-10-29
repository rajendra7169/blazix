package com.blazify.video.desktop.signin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import kotlinx.coroutines.launch

/**
 * Signing in on a computer: a window of a browser already on it opens on a profile only this app uses, showing
 * Google's own sign-in page. The person signs in there, never in this app, and once YouTube shows them signed in
 * the window closes by itself and its sign-in is taken from that profile, which nothing else opens, so it holds
 * still between being written and being read.
 */
@Composable
fun DesktopSignIn(onSignedIn: (cookies: String) -> Unit, onCancel: () -> Unit) {
    val opener = remember { SignInWindow.opener() }
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf<SignInWindow.Stage?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun start() {
        problem = null
        waiting = true
        stage = null
        scope.launch {
            SignInWindow.signIn(
                // Taken as soon as YouTube itself has set the sign-in, so the window closes without being asked.
                verify = { cookies -> "SAPISID=" in cookies && "LOGIN_INFO=" in cookies },
                onStage = { stage = it },
            ).fold(
                onSuccess = { cookies ->
                    waiting = false
                    onSignedIn(cookies)
                },
                onFailure = {
                    waiting = false
                    problem = it.message ?: "The sign-in window couldn't be opened."
                },
            )
        }
    }

    Box(Modifier.fillMaxSize().background(Blazix.colors.ground), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Blazix.colors.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(BlazixIcons.Person, null, tint = Blazix.colors.accent, modifier = Modifier.size(34.dp))
            }
            Text("Sign in to YouTube", style = Blazix.type.heading, textAlign = TextAlign.Center)
            Text(
                if (opener == null) {
                    "Blazix signs in through a browser on this computer, such as Firefox, Chrome or Brave, and none was found. Install one, then come back here."
                } else {
                    "A ${opener.label} window opens on a profile only Blazix uses, with Google's own sign-in page. Sign in there; your password never reaches Blazix. Once YouTube shows you signed in, the window closes by itself within half a minute, or close it yourself."
                },
                style = Blazix.type.body.copy(color = Blazix.colors.muted),
                textAlign = TextAlign.Center,
            )
            if (waiting) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Blazix.colors.accent, strokeWidth = 2.dp)
                    Text(
                        when (stage) {
                            SignInWindow.Stage.SignedIn, SignInWindow.Stage.Collecting -> "Signed in. Taking it from the window…"
                            else -> "Waiting for you to sign in in ${opener?.label ?: "the browser"}…"
                        },
                        style = Blazix.type.label,
                    )
                }
            }
            problem?.let { Text(it, style = Blazix.type.caption.copy(color = Blazix.colors.accent), textAlign = TextAlign.Center) }
            if (opener != null && !waiting) PrimaryButton(if (problem == null) "Sign in with ${opener.label}" else "Try again", onClick = ::start)
            Text(
                "Cancel",
                style = Blazix.type.label.copy(color = Blazix.colors.muted),
                modifier = Modifier.clip(BlazixShapes.pill).clickable(onClick = onCancel).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
