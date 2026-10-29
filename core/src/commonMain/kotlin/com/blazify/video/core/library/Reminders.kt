package com.blazify.video.core.library

import com.blazify.video.core.browse.Upcoming
import com.blazify.video.core.settings.appSettings
import com.blazify.video.core.settings.Kept
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** A premiere or a live broadcast the person asked to be told about when it starts. */
@Serializable
data class Reminder(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    /** When it starts, in seconds since 1970. */
    val startsAtSeconds: Long,
    val premiere: Boolean,
    val picture: String? = null,
) {
    /** The notification's first line when it starts: "Premiering now", or "<channel> is live now". */
    val alertTitle: String get() = if (premiere) "Premiering now" else "${channelName ?: "A channel"} is live now"

    /** The notification's whole message when it starts, such as "<channel> is live now: <title>". */
    val alertText: String get() = "$alertTitle: $title"
}

/** The reminder for this premiere or live broadcast. */
fun Upcoming.reminder(): Reminder = Reminder(videoId, title, channelName, channelId, startsAtSeconds, premiere, picture)

/**
 * The reminders set on this device, soonest first, kept like the library: one JSON value in the
 * platform's own settings storage, so Android and the iPhone list the same ones. Each platform sets
 * an alarm for every reminder here and takes it away when the reminder goes.
 */
class ReminderStore(settings: Settings, private val now: () -> Long) {

    /** A store in the platform's own settings storage. */
    @OptIn(ExperimentalTime::class)
    constructor() : this(appSettings(), { Clock.System.now().toEpochMilliseconds() })

    private val kept = Kept(settings, KEY, ListSerializer(Reminder.serializer())) { emptyList() }

    /** Every reminder, soonest first, as a flow, for platforms that collect flows. */
    val reminders: StateFlow<List<Reminder>> = kept.flow

    val current: List<Reminder> get() = kept.value

    /** The reminders still to come, or started in the last hour, soonest first. */
    fun upcoming(): List<Reminder> {
        val since = now() / 1000 - SHOWN_AFTER_START_S
        return kept.value.filter { it.startsAtSeconds >= since }
    }

    fun isSet(videoId: String): Boolean = kept.value.any { it.videoId == videoId }

    /** Keeps [reminder], in place of one for the same video, and lets go of those started long ago. */
    fun set(reminder: Reminder) = kept.change { all ->
        val since = now() / 1000 - KEPT_AFTER_START_S
        (all.filter { it.videoId != reminder.videoId && it.startsAtSeconds >= since } + reminder).sortedBy { it.startsAtSeconds }
    }

    fun remove(videoId: String) = kept.change { all -> all.filter { it.videoId != videoId } }

    /** Moves the reminder for [videoId] to a new start, as when the channel puts it off. */
    fun moveTo(videoId: String, startsAtSeconds: Long) = kept.change { all ->
        all.map { if (it.videoId == videoId) it.copy(startsAtSeconds = startsAtSeconds) else it }.sortedBy { it.startsAtSeconds }
    }

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (List<Reminder>) -> Unit): AutoCloseable = kept.watch(onChange)

    private companion object {
        const val KEY = "reminders"

        /** Reminders still show in the list for an hour after their start, and are kept a day. */
        const val SHOWN_AFTER_START_S = 60 * 60L
        const val KEPT_AFTER_START_S = 24 * 60 * 60L
    }
}
