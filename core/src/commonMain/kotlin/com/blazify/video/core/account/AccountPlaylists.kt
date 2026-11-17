package com.blazify.video.core.account

import com.blazify.video.core.browse.Playlists
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Who can see a playlist on the account, as the service offers it. */
enum class PlaylistPrivacy(val title: String, val help: String, internal val wire: String) {
    Anyone("Public", "Anyone can find it and watch it", "PUBLIC"),
    Unlisted("Unlisted", "Only people with its link can watch it", "UNLISTED"),
    OnlyYou("Private", "Only you can see it", "PRIVATE"),
}

/** The privacy the service names [wire], such as "PRIVATE", or null for one it doesn't. */
internal fun privacyOf(wire: String?): PlaylistPrivacy? = PlaylistPrivacy.entries.firstOrNull { it.wire.equals(wire, ignoreCase = true) }

/** One of the signed-in person's own playlists on the service, as the Save sheet lists it. */
data class AccountPlaylist(
    val id: String,
    val title: String,
    /** Who can see it, where the service says. */
    val privacy: PlaylistPrivacy?,
    /** The video the list was read for is in it. */
    val holds: Boolean,
)

/**
 * The signed-in person's own playlists on the service: read with whether a video is in each, a video
 * put in or taken out, made, renamed, made public or private, and deleted. Each change says whether the
 * service took it, and a playlist changed is read afresh the next time its page opens.
 */
class AccountPlaylists internal constructor(private val api: WebApi, private val playlists: Playlists) {

    // The playlists the person owns, as last read or made, so a playlist's page knows it is theirs.
    private var owned: Map<String, AccountPlaylist> = emptyMap()

    /**
     * The person's own playlists, newest first as the service lists them, with whether [videoId] is in
     * each. Watch later is left out, as it has a row of its own. Null when the service didn't answer.
     */
    suspend fun forVideo(videoId: String): List<AccountPlaylist>? {
        val answer = api.call("playlist/get_add_to_playlist") { putJsonArray("videoIds") { add(videoId) } }
        // The list always holds Watch later, so one with nothing in it is a shape not read.
        val found = answer?.let(::readAccountPlaylists)?.takeIf { it.isNotEmpty() }
        if (found == null) {
            Diagnostics.warn("account", if (answer == null) "the account's playlists didn't come" else "the account's playlists couldn't be read")
            return null
        }
        owned = found.associateBy { it.id }
        return found.filter { it.id != WATCH_LATER }
    }

    /** Forgets which playlists were the person's own, as when another account is used. */
    internal fun forget() {
        owned = emptyMap()
    }

    /** Whether the playlist [id] is the signed-in person's own, as far as the app has seen. */
    fun isOwn(id: String): Boolean = id in owned

    /** The person's own playlist [id] as last read or made, or null when the app hasn't seen it as theirs. */
    fun known(id: String): AccountPlaylist? = owned[id]

    /** Puts [videoId] in the playlist [playlistId]. */
    suspend fun add(playlistId: String, videoId: String): Boolean = edit("add", playlistId) {
        put("addedVideoId", videoId)
        put("action", "ACTION_ADD_VIDEO")
    }

    /** Takes [videoId] out of the playlist [playlistId]. */
    suspend fun remove(playlistId: String, videoId: String): Boolean = edit("remove", playlistId) {
        put("removedVideoId", videoId)
        put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID")
    }

    /** Names the playlist [id] [title]. */
    suspend fun rename(id: String, title: String): Boolean {
        val name = title.trim().ifEmpty { return false }
        val done = edit("rename", id) {
            put("action", "ACTION_SET_PLAYLIST_NAME")
            put("playlistName", name)
        }
        if (done) owned[id]?.let { owned = owned + (id to it.copy(title = name)) }
        return done
    }

    /** Lets [privacy] say who can see the playlist [id]. */
    suspend fun changePrivacy(id: String, privacy: PlaylistPrivacy): Boolean {
        val done = edit("privacy", id) {
            put("action", "ACTION_SET_PLAYLIST_PRIVACY")
            put("playlistPrivacy", privacy.wire)
        }
        if (done) owned[id]?.let { owned = owned + (id to it.copy(privacy = privacy)) }
        return done
    }

    /**
     * Makes a playlist on the account named [title], seen as [privacy] says, holding [videoIds]. Its id,
     * or null when the service didn't make it.
     */
    suspend fun create(title: String, privacy: PlaylistPrivacy, videoIds: List<String>): String? {
        val name = title.trim().ifEmpty { "My playlist" }
        val id = api.call("playlist/create") {
            put("title", name)
            put("privacyStatus", privacy.wire)
            putJsonArray("videoIds") { videoIds.forEach { add(it) } }
        }?.str("playlistId")
        if (id == null) {
            Diagnostics.warn("account", "a playlist couldn't be made on the account")
            return null
        }
        owned = owned + (id to AccountPlaylist(id, name, privacy, holds = videoIds.isNotEmpty()))
        return id
    }

    /** Deletes the playlist [id] from the account. The videos in it stay on the service. */
    suspend fun delete(id: String): Boolean {
        val done = api.call("playlist/delete") { put("playlistId", id) } != null
        if (done) {
            owned = owned - id
            playlists.forget(id)
        } else {
            Diagnostics.warn("account", "a playlist couldn't be deleted from the account")
        }
        return done
    }

    /** One change to the playlist [id], noted for the problem report when the service didn't take it. */
    private suspend fun edit(what: String, id: String, action: JsonObjectBuilder.() -> Unit): Boolean {
        val answer = api.call("browse/edit_playlist") {
            put("playlistId", id)
            putJsonArray("actions") { addJsonObject(action) }
        }
        val done = editWentThrough(answer)
        if (done) playlists.forget(id) else Diagnostics.warn("account", "a playlist change ($what) didn't go through")
        return done
    }

    private companion object {
        const val WATCH_LATER = "WL"
    }
}

/** Whether the service took a change to a playlist: it answered, and didn't say it failed. */
internal fun editWentThrough(answer: JsonElement?): Boolean = answer != null && answer.str("status") != "STATUS_FAILED"

/** The playlists of the service's Save list, in its order, with whether the video asked about is in each. */
internal fun readAccountPlaylists(answer: JsonElement): List<AccountPlaylist> {
    val found = mutableListOf<AccountPlaylist>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> {
                val option = node.obj("playlistAddToOptionRenderer")
                if (option != null) {
                    option.str("playlistId")?.let { id ->
                        found += AccountPlaylist(
                            id = id,
                            title = option.obj("title").text() ?: id,
                            privacy = privacyOf(option.str("privacy")),
                            holds = option.str("containsSelectedVideos") == "ALL",
                        )
                    }
                    return
                }
                node.values.forEach(::walk)
            }
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(answer)
    return found.distinctBy { it.id }
}
