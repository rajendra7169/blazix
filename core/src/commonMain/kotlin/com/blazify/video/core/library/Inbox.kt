package com.blazify.video.core.library

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.home.ago
import com.blazify.video.core.video.Image
import com.blazify.video.core.settings.Kept
import com.blazify.video.core.settings.appSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * A new video alert as the bell's page keeps it: the video it told about, whose id is the alert's own,
 * so a video is never in the list twice, and whether the person has seen it there.
 */
@Serializable
data class InboxAlert(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val picture: String?,
    /** When the video came out, in milliseconds since 1970, as its notification said. */
    val atMs: Long,
    val read: Boolean,
) {
    /** How long ago the video came out, such as "3 hours ago". */
    fun agoText(nowMs: Long): String = ago(atMs, nowMs)

    /** The video, to open in the player; null when its id isn't one. */
    fun toItem(): Item.Video? = VideoId.of(videoId)?.let { id ->
        Item.Video(
            id, title, channelName, channelId, null, null, null, listOfNotNull(picture?.let { Image(it, null, null) }),
            isLive = false, isShort = false, badges = emptyList(),
        )
    }
}

/** What the bell knows of the account's own notifications on the service: how many are new, and which were opened here. */
@Serializable
internal data class ServiceBell(
    /** How many the service last said were unseen. */
    val heard: Int = 0,
    /** How many of those the person had already looked at here, when they opened the page. */
    val looked: Int = 0,
    /** When the service was last asked, in milliseconds since 1970. */
    val askedAtMs: Long = 0,
    /** The service's notifications opened from here, newest last, so they show as read even before the service says. */
    val opened: List<String> = emptyList(),
    /** Which account these counts belong to, so another account in use starts its own. */
    val account: String? = null,
)

/**
 * The bell on Home: every new video alert the device posted, newest first, kept like the library in the
 * platform's own settings storage, so Android, the iPhone and the computer keep the same list. Only the
 * newest [MOST] stay. It also keeps the count of the signed-in account's unseen notifications on the
 * service, which is asked for at most every [SERVICE_EVERY_MS], so the bell adds the two.
 */
class Inbox(settings: Settings, private val now: () -> Long) {

    /** An inbox in the platform's own settings storage. */
    @OptIn(ExperimentalTime::class)
    constructor() : this(appSettings(), { Clock.System.now().toEpochMilliseconds() })

    private val kept = Kept(settings, KEY, ListSerializer(InboxAlert.serializer())) { emptyList() }
    private val bell = Kept(settings, SERVICE_KEY, ServiceBell.serializer()) { ServiceBell() }
    private val shown = MutableStateFlow(unseenOf(bell.value))

    /** Every alert, newest first, as a flow, for platforms that collect flows. */
    val alerts: StateFlow<List<InboxAlert>> = kept.flow

    val current: List<InboxAlert> get() = kept.value

    /** How many alerts are still unread. */
    val unread: Int get() = kept.value.count { !it.read }

    /** Keeps [alert] at the top of the list, in place of an older one for the same video, which keeps its read state. */
    fun keep(alert: InboxAlert) = keepAll(listOf(alert))

    /** Keeps [alerts], the first at the top, each in place of an older one for the same video. */
    fun keepAll(alerts: List<InboxAlert>) = kept.change { all ->
        val fresh = alerts.distinctBy { it.videoId }.map { alert -> all.firstOrNull { it.videoId == alert.videoId }?.let { alert.copy(read = it.read) } ?: alert }
        val ids = fresh.mapTo(HashSet()) { it.videoId }
        (fresh + all.filter { it.videoId !in ids }).take(MOST)
    }

    fun markRead(videoId: String) = setRead(videoId, true)

    fun markUnread(videoId: String) = setRead(videoId, false)

    fun markAllRead() = kept.change { all -> all.map { if (it.read) it else it.copy(read = true) } }

    fun remove(videoId: String) = kept.change { all -> all.filter { it.videoId != videoId } }

    private fun setRead(videoId: String, read: Boolean) = kept.change { all -> all.map { if (it.videoId == videoId && it.read != read) it.copy(read = read) else it } }

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (List<InboxAlert>) -> Unit): AutoCloseable = kept.watch(onChange)

    /** How many of the account's notifications on the service are new since the person last looked, as a flow. */
    val serviceUnseen: StateFlow<Int> = shown

    val serviceUnseenNow: Int get() = shown.value

    /** Calls [onChange] with [serviceUnseenNow] now and after every change, until the returned handle is closed. */
    fun watchServiceUnseen(onChange: (Int) -> Unit): AutoCloseable {
        var last: Int? = null
        return bell.watch { state ->
            val count = unseenOf(state)
            if (count != last) {
                last = count
                onChange(count)
            }
        }
    }

    /**
     * True, and noted as asked now, when the service may be asked for the unseen count again: never
     * more than once every [SERVICE_EVERY_MS], however often the app comes back to the front.
     */
    fun claimServiceCheck(): Boolean {
        val at = now()
        val last = bell.value.askedAtMs
        if (last in 1..at && at - last < SERVICE_EVERY_MS) return false
        changeBell { it.copy(askedAtMs = at) }
        return true
    }

    /**
     * The service said [count] notifications are unseen. Fewer than the person had already looked at
     * means the service started counting afresh, so all of them are new; otherwise only those above.
     */
    fun heardUnseen(count: Int) = changeBell { state ->
        val looked = if (count < state.looked) 0 else state.looked
        state.copy(heard = count.coerceAtLeast(0), looked = looked)
    }

    /** The person opened the account's notifications here: what the service counted so far is seen. */
    fun sawService() = changeBell { it.copy(looked = it.heard) }

    /** Whether the service's notification [id] was opened from here. */
    fun openedOnService(id: String): Boolean = id in bell.value.opened

    /** Notes that the service's notification [id] was opened from here, so it shows as read. */
    fun markServiceOpened(id: String) = changeBell { state ->
        if (id in state.opened) state else state.copy(opened = (state.opened + id).takeLast(MOST))
    }

    /** Forgets everything about the account's notifications, as when the person signs out. */
    fun forgetService() = changeBell { ServiceBell() }

    /** The account [id] is the one in use: counts kept for another account are forgotten, so its number never shows. */
    fun serviceFor(id: String?) = changeBell { if (it.account == id) it else ServiceBell(account = id) }

    private fun changeBell(edit: (ServiceBell) -> ServiceBell) {
        bell.change(edit)
        shown.value = unseenOf(bell.value)
    }

    private fun unseenOf(state: ServiceBell): Int = (state.heard - state.looked).coerceAtLeast(0)

    private companion object {
        const val KEY = "inbox"
        const val SERVICE_KEY = "inbox-service"

        /** The most alerts kept; older ones go. */
        const val MOST = 200

        /** The service's unseen count is asked for at most this often. */
        const val SERVICE_EVERY_MS = 15 * 60_000L
    }
}
