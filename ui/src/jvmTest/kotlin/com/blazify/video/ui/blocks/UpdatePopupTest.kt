package com.blazify.video.ui.blocks

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.blazify.video.core.update.AppRelease
import com.blazify.video.core.update.ReleaseFile
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.UpdateStatus
import com.blazify.video.ui.frame.UpdateStep
import androidx.compose.ui.graphics.ImageBitmap
import com.blazify.video.ui.theme.BlazixTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class UpdatePopupTest {

    private class Asked : AppUpdates {
        val said = mutableListOf<String>()
        override val installed = "1.0.0"
        override val status = MutableStateFlow(UpdateStatus())
        override fun checkNow() { said += "check" }
        override fun update() { said += "update" }
        override fun later() { said += "later" }
        override fun cancel() { said += "cancel" }
    }

    private val release = AppRelease(
        "1.0.1", 10001, "Starts faster.", "https://example.com/blazix",
        listOf(ReleaseFile("blazix-1.0.1.apk", listOf("https://example.com/blazix-1.0.1.apk"), null, 31_457_280)), "website",
    )

    private val logo = ImageBitmap(8, 8)

    @Test
    fun offersTheVersionWithWhatsNewAndBothChoices() = runComposeUiTest {
        val updates = Asked()
        setContent {
            BlazixTheme { UpdatePopupCard(updates, UpdateStatus(UpdateStep.Available, release, total = 31_457_280), metered = true, logo) { updates.later() } }
        }
        onNodeWithText("Blazix 1.0.1 is here").assertExists()
        onNodeWithText("You have 1.0.0").assertExists()
        onNodeWithText("Starts faster.").assertExists()
        // On mobile data the size shows before anything is fetched.
        onNodeWithText("You're on mobile data. The update is 30 MB.").assertExists()
        onNodeWithText("Update").performClick()
        onNodeWithText("Later").performClick()
        assertEquals(listOf("update", "later"), updates.said)
    }

    @Test
    fun whileDownloadingItShowsHowFarAndCancels() = runComposeUiTest {
        val updates = Asked()
        setContent {
            BlazixTheme { UpdatePopupCard(updates, UpdateStatus(UpdateStep.Downloading, release, done = 10_485_760, total = 31_457_280), metered = false, logo) {} }
        }
        onNodeWithText("Downloading… 10 MB of 30 MB").assertExists()
        onNodeWithText("Update").assertDoesNotExist()
        onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancel"), updates.said)
    }

    @Test
    fun afterAFailureItSaysWhyAndTriesAgain() = runComposeUiTest {
        val updates = Asked()
        setContent {
            BlazixTheme {
                UpdatePopupCard(updates, UpdateStatus(UpdateStep.Failed, release, problem = "The download isn't signed like your Blazix, so it wasn't installed."), metered = false, logo) {}
            }
        }
        onNodeWithText("The download isn't signed like your Blazix, so it wasn't installed.").assertExists()
        onNodeWithText("Try again").performClick()
        assertEquals(listOf("update"), updates.said)
    }

    @Test
    fun onlyAVersionInHandIsOffered() {
        assertFalse(UpdateStatus().offering)
        assertFalse(UpdateStatus(UpdateStep.Checking, release).offering)
        assertTrue(UpdateStatus(UpdateStep.Available, release).offering)
        assertTrue(UpdateStatus(UpdateStep.Ready, release).offering)
        assertEquals("0.9 MB", megabytes(1_000_000))
        assertEquals("30 MB", megabytes(31_457_280))
    }

    @Test
    fun settingsSaysWhatTheLastLookFound() {
        assertEquals("Looking…", updateHelp(UpdateStatus(UpdateStep.Checking)))
        assertEquals("Blazix 1.0.1 is available", updateHelp(UpdateStatus(UpdateStep.Available, release)))
        assertEquals("Downloading Blazix 1.0.1… 33%", updateHelp(UpdateStatus(UpdateStep.Downloading, release, done = 10_485_760, total = 31_457_280)))
        assertEquals("You have the newest version", updateHelp(UpdateStatus(UpdateStep.UpToDate)))
    }
}
