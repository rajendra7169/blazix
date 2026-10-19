package com.blazify.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.blazify.video.core.browse.Item
import com.blazify.video.core.net.Trouble
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * Looks, about every hour while the phone has a connection, for videos the channels followed on
 * this device have put out, and shows a notification for each new one, which opens it. Nothing
 * is asked of the service but the channels' public news feeds, and nothing leaves the phone.
 */
object UploadAlerts {

    /** Starts looking from now, or stops. Starting again later starts from then, so old videos are never news. */
    fun schedule(context: Context, on: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) {
            jobs.cancel(JOB)
            return
        }
        if (jobs.getPendingJob(JOB) != null) return
        kept(context).edit().putLong(ON_SINCE, System.currentTimeMillis()).remove(LOOKED_AT).remove(TOLD).apply()
        jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, UploadAlertJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(LOOK_EVERY_MS)
                .setPersisted(true)
                .build(),
        )
    }

    /** Looks once and tells the person about what is new. */
    suspend fun look(context: Context) {
        val app = context.app
        val prefs = app.preferences.current
        if (!prefs.uploadAlerts) return
        // Until notifications are allowed, as while the system is still asking, nothing is looked at, so nothing is missed.
        if (context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != true) return
        val channels = app.library.current.subscriptions
        if (channels.isEmpty()) return
        val kept = kept(context)
        val now = System.currentTimeMillis()
        // A video can reach a channel's feed a while after the moment it says it came out, so each
        // look goes back a few hours, and what was already told is remembered instead.
        val onSince = kept.getLong(ON_SINCE, now)
        val since = maxOf(onSince, kept.getLong(LOOKED_AT, onSince) - LOOK_BACK_MS)
        // Each video already told, as "id|when it came out", kept only while it is inside the window.
        val told = kept.getStringSet(TOLD, emptySet()).orEmpty().mapNotNull { entry ->
            entry.split('|').takeIf { it.size == 2 }?.let { (id, at) -> at.toLongOrNull()?.let { id to it } }
        }.toMap()
        val fresh = withContext(Dispatchers.Default) { app.engine.subscriptionFeed.uploadsSince(channels, since, shorts = prefs.shortsInFeeds) }
            .filter { (video, _) -> video.id.value !in told }
        Log.i(LOG_TAG, "new video alerts: ${channels.size} channels, ${fresh.size} new in the last ${(now - since) / 60_000} minutes")
        if (fresh.isEmpty()) Trouble.last?.let { Log.i(LOG_TAG, "new video alerts: last trouble: $it") }
        fresh.take(MOST_AT_ONCE).reversed().forEach { (video, at) -> show(context, video, at) }
        kept.edit()
            .putLong(LOOKED_AT, now)
            .putStringSet(TOLD, (told + fresh.associate { (video, at) -> video.id.value to at }).filterValues { it > since }.map { (id, at) -> "$id|$at" }.toSet())
            .apply()
    }

    private suspend fun show(context: Context, video: Item.Video, at: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "New videos", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a channel you follow puts out a video"
            },
        )
        val id = video.id.value
        val open = PendingIntent.getActivity(
            context,
            id.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val picture = video.thumbnails.firstOrNull()?.url?.let { pictureOf(it) }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(video.channelName ?: "New video")
            .setContentText(video.title)
            .setWhen(at)
            .setShowWhen(true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .apply {
                if (picture != null) {
                    setLargeIcon(picture)
                    setStyle(Notification.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?))
                }
            }
            .build()
        manager.notify(id.hashCode(), notification)
    }

    /** The video's picture for the notification, or null when it doesn't come quickly. */
    private suspend fun pictureOf(url: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            (URL(url).openConnection().apply {
                connectTimeout = PICTURE_WAIT_MS
                readTimeout = PICTURE_WAIT_MS
            }.getInputStream()).use(BitmapFactory::decodeStream)
        }.getOrNull()
    }

    private fun kept(context: Context) = context.getSharedPreferences("new-video-alerts", Context.MODE_PRIVATE)

    private const val JOB = 4108
    private const val CHANNEL = "new-videos"
    private const val GROUP = "new-videos"
    private const val ON_SINCE = "on-since"
    private const val LOOKED_AT = "looked-at"
    private const val TOLD = "told"
    private const val MOST_AT_ONCE = 8
    private const val LOOK_EVERY_MS = 60 * 60_000L
    private const val LOOK_BACK_MS = 6 * 60 * 60_000L
    private const val PICTURE_WAIT_MS = 8_000
}

private const val LOG_TAG = "Blazix"

/** The system's hourly turn to look for new videos. */
class UploadAlertJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                UploadAlerts.look(this@UploadAlertJob)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "new video alerts: looking failed", e)
            } finally {
                jobFinished(params, false)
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
}
