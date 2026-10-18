package com.blazify.video.core.browse

import com.blazify.video.core.net.obj
import com.blazify.video.core.service.WebApi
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

/** Reads topic pages as shelves. */
class Topics(private val api: WebApi) {

    /** The shelves on [topic]'s page, or null when the service gave no answer. */
    suspend fun get(topic: Topic): List<Shelf>? =
        api.call("browse") { put("browseId", topic.browseId) }?.let { answer ->
            readShelves(selectedTab(answer) ?: answer.obj("contents"))
        }
}
