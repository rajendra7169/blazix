package com.blazify.video.core.browse

import com.blazify.video.core.net.obj
import com.blazify.video.core.service.WebApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.put

/** The service's own topic pages, which anyone can open without an account. */
enum class Topic(val title: String, internal val browseId: String) {
    Music("Music", "UC-9-kyTW8ZkZNDHQJ6FgpwQ"),
    News("News", "UCYfdidRxbB8Qhf0Nx7ioOYw"),
    Sports("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw"),
    Live("Live", "UC4R8DWoMoI7CAwX8_LjQHig"),
    Learning("Learning", "UCtFRv9O2AHqOZjjynzrv-xg"),
    Gaming("Gaming", "UCOpNcN46UbXVtpKMrmU4Abg"),
    Fashion("Fashion & beauty", "UCrpQ4p1Ql_hG8rKXIKM1MOQ"),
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
        val shelves = api.call("browse") { put("browseId", topic.browseId) }?.let { answer ->
            readShelves(selectedTab(answer) ?: answer.obj("contents"))
        } ?: return null
        lock.withLock { kept[topic] = now() to shelves }
        return shelves
    }

    private companion object {
        const val KEEP_MS = 10 * 60 * 1000L
    }
}
