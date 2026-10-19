package com.blazify.video.ui.frame

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Counts the times the app came back to the front, for what should be looked at again then. */
object AppFront {
    private val returns = MutableStateFlow(0)

    val cameBackTimes: StateFlow<Int> = returns.asStateFlow()

    /** Called by the platform each time the app comes back to the front. */
    fun cameBack() {
        returns.value++
    }
}
