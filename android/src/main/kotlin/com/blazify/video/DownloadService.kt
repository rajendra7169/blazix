package com.blazify.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.download.DownloadState
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps downloads going with the app closed, showing how far they are in a
 * notification, and goes away when nothing is left to download.
 */
class DownloadService : LifecycleService() {

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION, notification(null, 0f, 0), type)
        val downloads = app.downloads
        lifecycleScope.launch {
            combine(downloads.items, downloads.progress) { items, live -> items to live }.collect { (items, live) ->
                val active = items.filter { it.state == DownloadState.Downloading || it.state == DownloadState.Queued }
                if (active.isEmpty()) {
                    stopSelf()
                    return@collect
                }
                val now = active.firstOrNull { it.state == DownloadState.Downloading } ?: active.first()
                val done = live[now.id] ?: now.bytesDone
                val fraction = if (now.bytesTotal > 0) done.toFloat() / now.bytesTotal else 0f
                manager.notify(NOTIFICATION, notification(now, fraction, active.size))
            }
        }
    }

    private fun notification(item: DownloadItem?, fraction: Float, waiting: Int): Notification {
        val openApp = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(item?.title ?: "Downloading")
            .setContentText(if (waiting > 1) "${(fraction * 100).toInt()}% · ${waiting - 1} more waiting" else "${(fraction * 100).toInt()}%")
            .setProgress(100, (fraction * 100).toInt(), item == null || item.bytesTotal == 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION = 8

        /** Starts the service whenever something is waiting to download, for as long as the app runs. */
        fun follow(context: Context) {
            val app = context.app
            MainScope().launch {
                app.downloads.items.collect { items ->
                    if (items.any { it.state == DownloadState.Queued || it.state == DownloadState.Downloading }) {
                        runCatching { context.startForegroundService(Intent(context, DownloadService::class.java)) }
                    }
                }
            }
        }
    }
}
