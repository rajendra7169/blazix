package com.blazify.video

import android.content.Context
import com.blazify.video.ui.frame.StarAsk
import com.blazify.video.ui.frame.StarRules
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Counts the asks for a star on this phone, as Blazify does: the clock starts when a version is first opened, so it
 * never asks the day of an update, and an app opened once and left never asks at all. "Star it" and "Already
 * starred" end it for good. A debug build asks on every launch while `adb shell setprop debug.blazix.star 1` is set,
 * to check the card, and then counts nothing.
 */
class StarPrompt(context: Context) : StarAsk {
    private val kept = context.getSharedPreferences("star", Context.MODE_PRIVATE)

    override suspend fun due(): Boolean = withContext(Dispatchers.IO) {
        if (forced()) return@withContext true
        if (kept.getBoolean(DONE, false)) return@withContext false
        val now = System.currentTimeMillis()
        if (kept.getInt(VERSION, -1) != BuildConfig.VERSION_CODE) {
            // A new version, or the first launch: start its clock, ask nothing yet.
            kept.edit().putInt(VERSION, BuildConfig.VERSION_CODE).putLong(SINCE, now).putInt(SHOWN, 0).apply()
            return@withContext false
        }
        StarRules.isDue(now, kept.getLong(SINCE, now), kept.getInt(SHOWN, 0))
    }

    override fun shown() {
        if (forced) return
        kept.edit().putInt(SHOWN, kept.getInt(SHOWN, 0) + 1).apply()
    }

    override fun stop() {
        if (forced) return
        kept.edit().putBoolean(DONE, true).apply()
    }

    /** Read once a launch, in [due], away from the screen's thread. */
    @Volatile private var forced = false

    private fun forced(): Boolean {
        forced = BuildConfig.DEBUG && runCatching {
            val process = ProcessBuilder("getprop", FORCE_PROPERTY).redirectErrorStream(true).start()
            val value = process.inputStream.bufferedReader().use { it.readText() }.trim()
            process.waitFor(2, TimeUnit.SECONDS)
            value == "1"
        }.getOrDefault(false)
        return forced
    }

    private companion object {
        const val DONE = "done"
        const val VERSION = "version"
        const val SINCE = "since"
        const val SHOWN = "shown"
        const val FORCE_PROPERTY = "debug.blazix.star"
    }
}
