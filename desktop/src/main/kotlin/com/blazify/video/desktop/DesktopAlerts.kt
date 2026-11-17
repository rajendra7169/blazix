package com.blazify.video.desktop

import com.blazify.video.core.Engine
import com.blazify.video.core.library.Inbox
import com.blazify.video.core.library.InboxAlert
import com.blazify.video.core.library.LibraryStore
import com.blazify.video.core.library.ReminderStore
import com.blazify.video.core.settings.PreferencesStore
import com.blazify.video.core.settings.QuietHours
import java.io.File
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The computer's own notifications, as the phones send theirs: a video new from a channel followed here, and a
 * premiere or broadcast asked to be told about as it starts. A click on one opens the video in the window. On
 * Linux they go through notify-send, which every desktop answers; on Windows through the tray icon.
 */
internal class DesktopAlerts(
    private val engine: Engine,
    private val library: LibraryStore,
    private val reminders: ReminderStore,
    private val preferences: PreferencesStore,
    private val inbox: Inbox,
    private val scope: CoroutineScope,
    private val onOpen: (videoId: String) -> Unit,
) {
    private val memory = WindowMemory(File(com.blazify.video.desktop.signin.AppFolder.dir, "alerts.properties"))
    private val icon: String? by lazy {
        runCatching {
            val file = File(com.blazify.video.desktop.signin.AppFolder.dir, "blazix.png")
            if (!file.exists()) Thread.currentThread().contextClassLoader?.getResourceAsStream("icons/blazix.png")?.use { file.writeBytes(it.readBytes()) }
            file.absolutePath.takeIf { file.exists() }
        }.getOrNull()
    }
    private val sender: String? by lazy { listOf("/usr/bin/notify-send", "/bin/notify-send").firstOrNull { File(it).canExecute() } }

    /** Whether notify-send can't be had, as on Windows, so they go through the tray icon instead. */
    val needsTray: Boolean get() = sender == null

    /** Says them through the tray icon where there is no notify-send; a click on one opens the video. */
    var trayTell: ((title: String, body: String, videoId: String?) -> Unit)? = null

    /** Whether the computer can show them at all. */
    val available: Boolean get() = sender != null || trayTell != null

    fun start() {
        scope.launch {
            delay(FIRST_LOOK_MS)
            while (isActive) {
                runCatching { lookForUploads() }
                delay(LOOK_EVERY_MS)
            }
        }
        scope.launch {
            while (isActive) {
                runCatching { tellStarting() }
                delay(REMINDER_EVERY_MS)
            }
        }
    }

    /** Looks at once, as turning new video alerts on does. */
    fun lookNow() {
        scope.launch { runCatching { lookForUploads() } }
    }

    /** Says [title] with [body] once; a click on it opens [videoId] when there is one. */
    fun tell(title: String, body: String, videoId: String? = null) {
        val program = sender ?: return run { trayTell?.let { say -> scope.launch(Dispatchers.Main) { say(title, body, videoId) } } }
        scope.launch(Dispatchers.IO) {
            val command = buildList {
                add(program)
                add("--app-name=Blazix")
                icon?.let { add("--icon=$it") }
                if (videoId != null) add("--action=open=Watch")
                add(title)
                add(body)
            }
            runCatching {
                val process = ProcessBuilder(command).redirectErrorStream(true).start()
                // With an action, notify-send waits for the notification to be clicked or closed, and says which.
                val answer = process.inputStream.bufferedReader().readText().trim()
                process.waitFor()
                if (videoId != null && answer == "open") withContext(Dispatchers.Main) { onOpen(videoId) }
            }
        }
    }

    private suspend fun lookForUploads() {
        val prefs = preferences.current
        if (!prefs.uploadAlerts || !available) return
        val channels = library.current.subscriptions
        if (channels.isEmpty()) return
        val now = System.currentTimeMillis()
        val onSince = memory.int(ON_SINCE)?.toLong()?.times(1000) ?: now.also { memory.keep(mapOf(ON_SINCE to now / 1000)) }
        // A video can reach a channel's feed a while after it says it came out, so each look goes back a few hours,
        // and what was already told is remembered instead.
        val lookedAt = memory.int(LOOKED_AT)?.toLong()?.times(1000) ?: onSince
        val since = maxOf(onSince, lookedAt - LOOK_BACK_MS)
        val told = memory.text(TOLD).split(',').filter { it.isNotBlank() }.toSet()
        val fresh = withContext(Dispatchers.Default) { engine.subscriptionFeed.uploadsSince(channels, since, shorts = prefs.shortsInFeeds) }
            .filter { (video, _) -> video.id.value !in told }
        val quiet = QuietHours.isQuiet(LocalTime.now().hour, prefs.quietFrom, prefs.quietTo)
        if (!quiet) {
            // Each one told is kept for the bell too, those the last alert only counts among them.
            inbox.keepAll(fresh.map { (video, at) -> InboxAlert(video.id.value, video.title, video.channelName, video.channelId, video.thumbnails.firstOrNull()?.url, at, read = false) })
            fresh.take(MOST_AT_ONCE).forEach { (video, _) -> tell(video.channelName ?: "New video", video.title, video.id.value) }
            if (fresh.size > MOST_AT_ONCE) tell("New videos", "${fresh.size - MOST_AT_ONCE} more from channels you follow")
        }
        val keptTold = (told + fresh.map { it.first.id.value }).toList().takeLast(TOLD_MOST)
        memory.keep(mapOf(LOOKED_AT to now / 1000, TOLD to keptTold.joinToString(",")))
    }

    private fun tellStarting() {
        val now = System.currentTimeMillis() / 1000
        val due = reminders.reminders.value.filter { it.startsAtSeconds <= now }
        due.forEach { reminder ->
            tell(reminder.channelName ?: "Starting now", "${reminder.title} ${if (reminder.premiere) "is premiering now" else "is live now"}", reminder.videoId)
            reminders.remove(reminder.videoId)
        }
    }

    private companion object {
        const val ON_SINCE = "uploads.onSince"
        const val LOOKED_AT = "uploads.lookedAt"
        const val TOLD = "uploads.told"
        const val FIRST_LOOK_MS = 60_000L
        const val LOOK_EVERY_MS = 30 * 60_000L
        const val REMINDER_EVERY_MS = 30_000L
        const val LOOK_BACK_MS = 6 * 60 * 60_000L
        const val MOST_AT_ONCE = 3
        const val TOLD_MOST = 300
    }
}
