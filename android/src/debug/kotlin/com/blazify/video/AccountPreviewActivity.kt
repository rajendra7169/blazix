package com.blazify.video

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.blazify.video.core.account.Account
import com.blazify.video.core.account.AccountList
import com.blazify.video.core.library.LibraryState
import com.blazify.video.ui.screens.AccountAction
import com.blazify.video.ui.screens.AccountPage
import com.blazify.video.ui.screens.Sync
import com.blazify.video.ui.theme.BlazixTheme

/**
 * Debug builds only: the profile page signed in, with made-up accounts, so its layout can be checked on a
 * device that has no account. Tapping another account uses it and the cross removes it, here only.
 * `adb shell am start -n com.blazify.video/.AccountPreviewActivity` opens it; `--es state out` shows the
 * accounts kept while signed out.
 */
class AccountPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val signedOut = intent.getStringExtra("state") == "out"
        setContent {
            BlazixTheme {
                var list by remember { mutableStateOf(SAMPLE.copy(active = if (signedOut) null else SAMPLE.active)) }
                Box(Modifier.fillMaxSize().systemBarsPadding()) {
                    AccountPage(list, LibraryState(), Sync.Idle, canSignIn = true) { action ->
                        when (action) {
                            is AccountAction.Use -> list = list.copy(active = action.id)
                            is AccountAction.Remove -> list = list.copy(accounts = list.accounts.filter { it.id != action.id })
                            AccountAction.SignOut -> list = AccountList(list.accounts.filter { it.id != list.active }, null)
                            AccountAction.Back -> finish()
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private companion object {
        // Made-up people, with no real cookies; their pictures are open-film stills.
        val SAMPLE = AccountList(
            listOf(
                Account("SAPISID=sample1", "Sample Person", "@sampleperson", "https://i.ytimg.com/vi/aqz-KE-bpKQ/default.jpg", "one", "UC_sample_one"),
                Account("SAPISID=sample2", "Open Film Club", "@openfilmclub", "https://i.ytimg.com/vi/eRsGyueVLvQ/default.jpg", "two", "UC_sample_two"),
                Account("SAPISID=sample3", null, null, null, "three"),
            ),
            active = "one",
        )
    }
}
