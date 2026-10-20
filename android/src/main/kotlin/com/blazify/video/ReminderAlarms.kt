package com.blazify.video

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.blazify.video.core.library.Reminder
import com.blazify.video.core.net.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URL

/**
 * The alarms for premiere and live reminders: one for each reminder kept, on its way to its start, set
 * again whenever the list changes, as the app starts and after the phone restarts. The alarms may go off
 * while the phone sleeps and need no permission for exact alarms; the last one is under a minute late.
 */
object ReminderAlarms {

    /** The reminders alarms were last set for, to take away the alarms of those taken away since. */
    private var set = emptySet<String>()

    /** Sets an alarm for every reminder now and after every change, for as long as the app runs. */
    fun follow(context: Context) {
        val app = context.app
        app.reminders.watch { reminders -> sync(app, reminders) }
    }

    private fun sync(context: Context, reminders: List<Reminder>) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val ids = reminders.mapTo(HashSet()) { it.videoId }
        (set - ids).forEach { alarms.cancel(alarmFor(context, it)) }
        // Reminders already told about are kept only while they are still in the list.
        val told = told(context).filter { it in ids }.toSet()
        kept(context).edit().putStringSet(TOLD, told).apply()
        reminders.filter { it.startsAtSeconds * 1000 > now - LATE_MS && it.videoId !in told }.forEach { reminder -> setNext(context, alarms, reminder, now) }
        set = ids
    }

    /**
     * Sets the next alarm on the way to [reminder]'s start. An alarm that needs no special permission may
     * go off up to three quarters of its wait late, up to an hour, so it is set for half the wait, and set
     * again from there, each one nearer, until the last, set for the start itself, is under a minute late.
     */
    private fun setNext(context: Context, alarms: AlarmManager, reminder: Reminder, now: Long) {
        val start = reminder.startsAtSeconds * 1000
        val at = if (start - now <= LAST_STEP_MS) start else now + (start - now) / 2
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmFor(context, reminder.videoId))
    }

    /** The alarm for [videoId], the same each time, so setting it again moves it. */
    private fun alarmFor(context: Context, videoId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        videoId.hashCode(),
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_STARTS).putExtra(VIDEO, videoId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * The start of [videoId] has come: unless the channel put it off, which moves the reminder and so its
     * alarm, the person is told, in a notification that opens it.
     */
    internal suspend fun starts(context: Context, videoId: String) {
        val app = context.app
        val reminder = app.reminders.current.firstOrNull { it.videoId == videoId } ?: return
        // One of the alarms on the way: the next, nearer one is set.
        val nowMs = System.currentTimeMillis()
        if (reminder.startsAtSeconds * 1000 - nowMs > EARLY_MS) {
            context.getSystemService(AlarmManager::class.java)?.let { setNext(context, it, reminder, nowMs) }
            return
        }
        val now = nowMs / 1000
        val found = withTimeoutOrNull(LOOK_MS) { runCatching { app.engine.upcoming.of(videoId) }.getOrNull() }
        if (found != null && found.startsAtSeconds > now + PUT_OFF_S) {
            Diagnostics.info("reminders", "$videoId put off to ${found.startsAtSeconds}")
            app.reminders.moveTo(videoId, found.startsAtSeconds)
            return
        }
        if (videoId in told(context)) return
        show(context, reminder)
        kept(context).edit().putStringSet(TOLD, told(context) + videoId).apply()
    }

    /** The reminders already told about, so an alarm set again, as when the app starts, doesn't tell twice. */
    private fun told(context: Context): Set<String> = kept(context).getStringSet(TOLD, emptySet()).orEmpty()

    private fun kept(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    private suspend fun show(context: Context, reminder: Reminder) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a premiere or a live broadcast you asked about starts"
            },
        )
        val id = reminder.videoId
        val open = PendingIntent.getActivity(
            context,
            id.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val picture = reminder.picture?.let { pictureOf(it) }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.alertTitle)
            .setContentText(reminder.title)
            .setWhen(reminder.startsAtSeconds * 1000)
            .setShowWhen(true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_EVENT)
            .apply {
                if (picture != null) {
                    setLargeIcon(picture)
                    setStyle(Notification.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?))
                }
            }
            .build()
        manager.notify(NOTIFICATION_BASE + id.hashCode(), notification)
        Log.i(LOG_TAG, "reminder: $id starts")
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

    internal const val ACTION_STARTS = "com.blazify.video.REMINDER"
    internal const val VIDEO = "video"
    private const val TOLD = "told"
    private const val CHANNEL = "reminders"
    private const val NOTIFICATION_BASE = 7_000
    private const val LOG_TAG = "Blazix"

    /** A reminder whose start passed less than this long ago, as while the phone was off, still goes off. */
    private const val LATE_MS = 60 * 60_000L

    /** The last alarm is set for the start itself once it is this near; an alarm this early still tells. */
    private const val LAST_STEP_MS = 90_000L
    private const val EARLY_MS = 30_000L

    /** How long the service is given to say whether the start was put off, and by how much it counts. */
    private const val LOOK_MS = 8_000L
    private const val PUT_OFF_S = 120L
    private const val PICTURE_WAIT_MS = 5_000
}

/** Hears a reminder's alarm, and the phone starting again or the app being updated, when every alarm is set again. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The app sets the alarms again as it starts, which happening here has done already.
        if (intent.action != ReminderAlarms.ACTION_STARTS) return
        val id = intent.getStringExtra(ReminderAlarms.VIDEO) ?: return
        val done = goAsync()
        MainScope().launch {
            try {
                ReminderAlarms.starts(context, id)
            } finally {
                done.finish()
            }
        }
    }
}
