package com.blazify.video

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.blazify.video.core.browse.feedRules
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.download.DownloadState
import com.blazify.video.core.download.OfflinePicks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Offline picks on Android: every few hours, on Wi-Fi when the person wants that and with the
 * battery not low, the picks watched or grown old are let go and new ones picked for the person
 * are downloaded in their place, so something is always ready to watch with no connection.
 */
object OfflinePicksWork {

    /** Starts the regular refresh, or stops it; [again] sets it up afresh even when it is already set, as when its rules change. */
    fun schedule(context: Context, on: Boolean, again: Boolean = true) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) {
            jobs.cancel(JOB)
            return
        }
        if (!again && jobs.getPendingJob(JOB) != null) return
        val wifiOnly = context.app.preferences.current.offlinePicksWifiOnly
        jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, OfflinePicksJob::class.java))
                .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true)
                .setPeriodic(EVERY_MS)
                .setPersisted(true)
                .build(),
        )
    }

    // One refresh at a time: turning picks on starts one, and the system's first turn may come at once.
    private val refreshing = Mutex()

    /** Lets go of picks that are done with and picks new ones to fill their place; gives back how many were added. */
    suspend fun refresh(context: Context): Int = refreshing.withLock {
        val app = context.app
        val prefs = app.preferences.current
        if (!prefs.anyOfflinePicks) return 0
        val downloads = app.downloads
        val library = app.library.current
        OfflinePicks.stale(downloads.picks, library, System.currentTimeMillis()).forEach { downloads.remove(it.id) }
        // Picks still on their way come at the quality set now, as ones picked before it was changed.
        downloads.retargetPicks(prefs.offlinePicksHeight)
        // A pick that couldn't download, such as a video made for children that the service only hands out
        // in pieces, is let go and never picked again, and another takes its place.
        val kept = context.getSharedPreferences("offline-picks", Context.MODE_PRIVATE)
        val failed = downloads.picks.filter { it.state == DownloadState.Failed }
        if (failed.isNotEmpty()) {
            val skipped = (kept.getStringSet(SKIPPED, emptySet()).orEmpty() + failed.map { it.id }).toList().takeLast(SKIPPED_KEPT).toSet()
            kept.edit().putStringSet(SKIPPED, skipped).apply()
            failed.forEach { downloads.remove(it.id) }
        }
        val skipped = kept.getStringSet(SKIPPED, emptySet()).orEmpty()
        // More picks than wanted, as after the count is lowered: the ones not downloaded yet go first, then the oldest.
        fun trim(picks: List<DownloadItem>, count: Int) {
            val extra = picks.size - count
            if (extra > 0) picks.sortedWith(compareBy({ it.isDone }, { it.at })).take(extra).forEach { downloads.remove(it.id) }
        }
        // Picks the person deleted are never picked again.
        fun kept() = downloads.current.mapTo(HashSet()) { it.id } + skipped + downloads.droppedPicks
        var added = 0
        if (prefs.offlinePicks) {
            trim(downloads.videoPicks, prefs.offlinePicksCount)
            val room = prefs.offlinePicksCount - downloads.videoPicks.size
            if (room > 0) {
                val candidates = withContext(Dispatchers.Default) { app.engine.offlineCandidates(library) }
                val chosen = OfflinePicks.choose(candidates, library, prefs.feedRules(), kept(), room)
                chosen.forEach { downloads.addPick(it, prefs.offlinePicksHeight) }
                added += chosen.size
                Log.i(LOG_TAG, "offline picks: ${candidates.size} candidates, ${chosen.size} new, ${downloads.videoPicks.size} kept")
            }
        }
        // Shorts the same way, counted apart, at the same quality.
        if (prefs.offlineShortPicks) {
            trim(downloads.shortPicks, prefs.offlineShortPicksCount)
            val room = prefs.offlineShortPicksCount - downloads.shortPicks.size
            if (room > 0) {
                val candidates = withContext(Dispatchers.Default) { app.engine.offlineShortCandidates(library) }
                val chosen = OfflinePicks.chooseShorts(candidates, library, prefs.feedRules(), kept(), room)
                chosen.forEach { downloads.addPick(it, prefs.offlinePicksHeight) }
                added += chosen.size
                Log.i(LOG_TAG, "offline Shorts: ${candidates.size} candidates, ${chosen.size} new, ${downloads.shortPicks.size} kept")
            }
        }
        return added
    }

    /** Whether a download may fetch now: picks wait for Wi-Fi when the person wants that. */
    fun mayFetch(context: Context, picked: Boolean): Boolean {
        if (!picked || !context.app.preferences.current.offlinePicksWifiOnly) return true
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return true
        return !connectivity.isActiveNetworkMetered
    }

    /** Whether picks are still waiting to download and may now. */
    fun pending(context: Context): Boolean = context.app.downloads.current.any { item ->
        item.picked && (item.state == DownloadState.Queued || item.state == DownloadState.Downloading) && mayFetch(context, true)
    }

    private const val JOB = 4109
    private const val SKIPPED = "skipped"
    private const val SKIPPED_KEPT = 200
    private const val EVERY_MS = 6 * 60 * 60_000L
    private const val LOG_TAG = "Blazix"
}

/** The system's turn to refresh Offline picks; it stays while the picks download, up to a few minutes. */
class OfflinePicksJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            var again = false
            try {
                OfflinePicksWork.refresh(this@OfflinePicksJob)
                // The downloads run in the app; the job keeps it going while they do, and asks to
                // come back soon when they couldn't all finish in its time.
                val downloads = app.downloads
                withTimeoutOrNull(STAY_MS) { downloads.items.first { !OfflinePicksWork.pending(this@OfflinePicksJob) } }
                again = OfflinePicksWork.pending(this@OfflinePicksJob)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Blazix", "offline picks: refresh failed", e)
            } finally {
                jobFinished(params, again)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val STAY_MS = 9 * 60_000L
    }
}
