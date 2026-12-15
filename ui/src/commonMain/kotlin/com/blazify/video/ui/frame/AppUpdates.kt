package com.blazify.video.ui.frame

import androidx.compose.runtime.Immutable
import com.blazify.video.core.update.AppRelease
import kotlinx.coroutines.flow.StateFlow

/**
 * Newer versions of the app, where the platform can fetch and install them itself: looked for once a day and
 * from Settings, offered in a popup as the app opens until the person says Later to that version, and never forced.
 */
interface AppUpdates {
    /** The version running now, such as 1.0.0. */
    val installed: String

    /** Where updating is: what was found, and how far fetching it has got. */
    val status: StateFlow<UpdateStatus>

    /** Looks now, from Settings: a version found shows again even after Later. */
    fun checkNow()

    /** Fetches the version found and hands it to the system to install, or carries on from where that stopped. */
    fun update()

    /** Leaves the version found alone until a newer one comes out; Settings still offers it. */
    fun later()

    /** Stops fetching, keeping what was fetched for the next try. */
    fun cancel()
}

/** One step of updating. */
enum class UpdateStep {
    /** Not looked since the app opened, or looked by itself and found nothing newer. */
    Idle,
    Checking,

    /** Looked when asked: this is the newest. */
    UpToDate,

    /** Looked when asked, and no place answered. */
    CheckFailed,

    /** A newer version, waiting for Update. */
    Available,
    Downloading,

    /** Checking the fetched file is the one published, and signed like this app. */
    Verifying,

    /** The system wants the person to let the app install apps first. */
    NeedsPermission,

    /** Handed to the system's installer; Install opens it again, should the person have closed it. */
    Ready,

    /** Fetching or checking failed: [UpdateStatus.problem] says why, and Update tries again. */
    Failed,
}

/** Where updating is now. */
@Immutable
data class UpdateStatus(
    val step: UpdateStep = UpdateStep.Idle,
    /** The newer version found, while there is one. */
    val release: AppRelease? = null,
    /** True after Later: the popup no longer opens by itself, but Settings and the account page still offer it. */
    val hidden: Boolean = false,
    /** How much is fetched and of how much, in bytes; [total] 0 while unknown. */
    val done: Long = 0,
    val total: Long = 0,
    /** What went wrong, in a few words, for [UpdateStep.Failed]. */
    val problem: String? = null,
) {
    /** Whether there is a newer version to show a card for. */
    val offering: Boolean get() = release != null && step in OFFERING

    private companion object {
        val OFFERING = setOf(UpdateStep.Available, UpdateStep.Downloading, UpdateStep.Verifying, UpdateStep.NeedsPermission, UpdateStep.Ready, UpdateStep.Failed)
    }
}
