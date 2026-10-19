package com.blazify.video.core.browse

import com.blazify.video.core.net.obj
import com.blazify.video.core.service.WebApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.put

/**
 * The service's own topic pages, which anyone can open without an account.
 * [argb] is the colour of the topic's tile, the same on every platform.
 */
enum class Topic(val title: String, internal val browseId: String, val argb: Long) {
    Music("Music", "UC-9-kyTW8ZkZNDHQJ6FgpwQ", 0xFF7E57C2),
    News("News", "UCYfdidRxbB8Qhf0Nx7ioOYw", 0xFF1E88E5),
    Sports("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw", 0xFF43A047),
    Live("Live", "UC4R8DWoMoI7CAwX8_LjQHig", 0xFFE53935),
    Learning("Learning", "UCtFRv9O2AHqOZjjynzrv-xg", 0xFFF4511E),
    Gaming("Gaming", "UCOpNcN46UbXVtpKMrmU4Abg", 0xFF3949AB),
    Fashion("Fashion & beauty", "UCrpQ4p1Ql_hG8rKXIKM1MOQ", 0xFFD81B60),
    Vr("360° & VR", "UCzuqhhs6NWbgTzMuM09WKDQ", 0xFF00897B),
}

/**
 * Reads topic pages as shelves. A page is kept for a few minutes, so Explore's
 * cards, Home and the topic's own page share one fetch.
 */
class Topics(private val api: WebApi, private val now: () -> Long = { 0 }) {

    private val kept = mutableMapOf<Topic, Pair<Long, List<Shelf>>>()
    private val lock = Mutex()

    /** The shelves on [topic]'s page, or null when the service gave no answer. */
    suspend fun get(topic: Topic): List<Shelf>? {
        lock.withLock { kept[topic]?.takeIf { now() - it.first < KEEP_MS }?.let { return it.second } }
        // Signed in, the service may lay the page out in a way with no shelves to read; the page is
        // public, so it is asked for again as anyone would see it.
        val first = read(topic, anonymous = false)
        val shelves = (if (first.isNullOrEmpty() && api.signedIn) read(topic, anonymous = true) else first) ?: return null
        // An empty page isn't kept, so the next look asks again instead of showing nothing for minutes.
        if (shelves.isNotEmpty()) lock.withLock { kept[topic] = now() to shelves }
        return shelves
    }

    private suspend fun read(topic: Topic, anonymous: Boolean): List<Shelf>? =
        api.call("browse", anonymous) { put("browseId", topic.browseId) }?.let { answer ->
            readShelves(selectedTab(answer) ?: answer.obj("contents"))
        }

    private companion object {
        const val KEEP_MS = 10 * 60 * 1000L
    }
}
