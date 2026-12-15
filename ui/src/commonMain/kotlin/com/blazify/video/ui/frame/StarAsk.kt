package com.blazify.video.ui.frame

/**
 * Asking for a star on GitHub, where the platform keeps count of the asks: twice per version at most, 10 days after
 * a version is first opened and once more a month after it, never again once starred, as Blazify asks.
 */
interface StarAsk {
    /** Notes this launch, and says whether to ask now. */
    suspend fun due(): Boolean

    /** Shown once: this version moves on to its next ask, or has none left. */
    fun shown()

    /** Starred, or already starred: it never asks again, in this version or any later one. */
    fun stop()
}

/** When the asks fall, kept apart from any store so they can be tested. */
object StarRules {
    /** Days after a version is first opened for each of its asks. */
    val ASK_DAYS = listOf(10L, 30L)

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Whether an ask is due at [now]: [shown] asks of this version so far, the version first opened at [since]. */
    fun isDue(now: Long, since: Long, shown: Int): Boolean {
        val days = ASK_DAYS.getOrNull(shown) ?: return false
        return now >= since + days * DAY_MS
    }
}
