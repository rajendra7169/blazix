package com.blazify.video.core.library

import com.blazify.video.core.look.Appearance
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.settings.Preferences
import com.blazify.video.core.settings.PreferencesStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Everything Blazix keeps, in one file: the library, the settings and the look. */
@Serializable
data class Backup(
    val format: String = Backups.FORMAT,
    val version: Int = 1,
    /** When it was made, in milliseconds. */
    val made: Long = 0,
    val library: LibraryState = LibraryState(),
    val preferences: Preferences = Preferences(),
    val appearance: Appearance = Appearance(),
)

/** What a restore brought back, to tell the person. */
data class Restored(val videos: Int, val channels: Int, val playlists: Int)

/**
 * Backing up everything to one file and bringing it back, and finding the
 * channels in a file another app or the service's own data export made, or in
 * pasted links, to follow them here.
 */
object Backups {
    const val FORMAT = "blazix-backup"

    /** Everything as one file's text, readable by [restore]. */
    fun export(library: LibraryStore, preferences: PreferencesStore, appearance: AppearanceStore, made: Long): String =
        EngineJson.encodeToString(Backup.serializer(), Backup(made = made, library = library.current, preferences = preferences.current, appearance = appearance.current))

    /**
     * Brings back a file made by [export]: joined with what is here when [merge],
     * so nothing is lost, else in place of it. Null when the text isn't a backup.
     */
    fun restore(text: String, library: LibraryStore, preferences: PreferencesStore, appearance: AppearanceStore, merge: Boolean): Restored? {
        val backup = runCatching { EngineJson.decodeFromString(Backup.serializer(), text) }.getOrNull()?.takeIf { it.format == FORMAT } ?: return null
        library.restore(backup.library, merge)
        preferences.update { backup.preferences }
        appearance.update { backup.appearance }
        val kept = backup.library
        return Restored(videos = (kept.history + kept.liked + kept.watchLater).distinctBy { it.id }.size, channels = kept.subscriptions.size, playlists = kept.myPlaylists.size + kept.playlists.size)
    }

    /**
     * The channels named in [text]: a backup from another video app, the service's
     * own data export of subscriptions, a feed reader's list, or channel links pasted
     * one per line. Empty when there are none.
     */
    fun channelsIn(text: String): List<SavedChannel> {
        val trimmed = text.trim()
        // A JSON file: other apps' exports name each channel in an object.
        runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()?.let { json ->
            fromJson(json).takeIf { it.isNotEmpty() }?.let { return it }
        }
        // A file of JSON lines, one object each, as some desktop apps keep.
        trimmed.lineSequence().mapNotNull { line -> runCatching { Json.parseToJsonElement(line.trim()) }.getOrNull() }
            .flatMap { fromJson(it) }.toList().distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let { return it }
        // A feed reader's outline list.
        OUTLINE.findAll(trimmed).mapNotNull { outline ->
            val attributes = outline.value
            val id = CHANNEL.find(attributes)?.value ?: return@mapNotNull null
            val name = Regex("""(?:title|text)="([^"]*)"""").find(attributes)?.groupValues?.get(1)
            SavedChannel(id, unescape(name ?: id))
        }.toList().distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let { return it }
        // A table, as the service's export gives, or links one per line: the name is what follows the id on its line.
        return trimmed.lineSequence().flatMap { line ->
            val ids = CHANNEL.findAll(line).map { it.value }.distinct().toList()
            val name = line.split(',').map { it.trim().trim('"') }.lastOrNull { it.isNotEmpty() && CHANNEL.find(it) == null && !it.startsWith("http") }
            ids.map { id -> SavedChannel(id, if (ids.size == 1) name ?: id else id) }.asSequence()
        }.toList().distinctBy { it.id }
    }

    /** The handles in [text], such as "@name" or youtube.com/@name, to look up and follow. */
    fun handlesIn(text: String): List<String> = HANDLE.findAll(text).map { it.groupValues[1] }.distinct().toList()

    private val HANDLE = Regex("""(?:^|[\s/,])(@[\w.\-]{3,})""")

    private val CHANNEL = Regex("""UC[\w-]{22}""")
    private val OUTLINE = Regex("""<outline\b[^>]*>""")
    private val ID_KEYS = listOf("url", "id", "channelId", "channel_id", "authorId", "Channel Id", "channel_url", "channelUrl", "link")
    private val NAME_KEYS = listOf("name", "title", "author", "channelName", "channel_name", "Channel Title", "channelTitle")
    private val PICTURE_KEYS = listOf("thumbnail", "avatar", "picture", "authorThumbnail")

    private fun fromJson(element: JsonElement): List<SavedChannel> {
        val found = mutableListOf<SavedChannel>()
        fun visit(node: JsonElement) {
            when (node) {
                is JsonObject -> {
                    val id = ID_KEYS.firstNotNullOfOrNull { key -> (node[key] as? JsonPrimitive)?.content?.let { CHANNEL.find(it)?.value } }
                    if (id != null) {
                        val name = NAME_KEYS.firstNotNullOfOrNull { key -> (node[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
                        val picture = PICTURE_KEYS.firstNotNullOfOrNull { key -> (node[key] as? JsonPrimitive)?.content?.takeIf { it.startsWith("http") } }
                        found += SavedChannel(id, name ?: id, picture)
                    } else {
                        node.values.forEach(::visit)
                    }
                }
                is JsonArray -> node.forEach(::visit)
                else -> Unit
            }
        }
        visit(element)
        return found.distinctBy { it.id }
    }

    private fun unescape(text: String) = text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
}
