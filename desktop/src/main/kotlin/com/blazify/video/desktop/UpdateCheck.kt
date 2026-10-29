package com.blazify.video.desktop

import com.blazify.video.desktop.signin.AppFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Says when a new Blazix is out, from the website's note of the newest version, and opens its download for this
 * kind of computer in the browser. Only an installed copy looks, twice a day while it runs, and only while the
 * person leaves it on.
 */
internal class UpdateCheck(private val scope: CoroutineScope) {

    /** A newer version: its number, what it brings, and the address of its file for this computer. */
    class Update(val version: String, val notes: String, val download: String)

    private val memory = WindowMemory(File(AppFolder.dir, "updates.properties"))
    private val looking = MutableStateFlow(memory.flag(LOOK) != false)
    private val newer = MutableStateFlow<Update?>(null)

    /** Whether it looks, as Settings shows. */
    val on: StateFlow<Boolean> = looking

    /** The newer version found, until the person has seen it. */
    val found: StateFlow<Update?> = newer

    /** This copy's version, as the installer gave it; null while it is being built and run from the code. */
    private val running: String? = System.getProperty("jpackage.app-version")

    fun set(on: Boolean) {
        memory.keep(mapOf(LOOK to on))
        looking.value = on
        if (on) scope.launch(Dispatchers.IO) { look() }
    }

    fun start() {
        if (running == null) return
        scope.launch(Dispatchers.IO) {
            delay(FIRST_LOOK_MS)
            while (isActive) {
                if (looking.value) look()
                delay(LOOK_EVERY_MS)
            }
        }
    }

    /** Lets the newer version be till the next start. */
    fun later() {
        newer.value = null
    }

    private fun look() {
        val mine = running ?: return
        val note = runCatching { read() }.getOrNull() ?: return
        if (compare(note.version, mine) <= 0) return
        val download = note.files.firstOrNull { file -> fits(file.name) }?.urls?.firstOrNull() ?: note.page ?: return
        newer.value = Update(note.version, note.notes.trim(), download)
    }

    private fun read(): Note? {
        val connection = URI(ADDRESS).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        return try {
            if (connection.responseCode != 200) null else parse(connection.inputStream.use { it.readBytes().decodeToString() })
        } finally {
            connection.disconnect()
        }
    }

    /** Whether a file of the new version is the kind this computer installs. */
    private fun fits(name: String): Boolean = when {
        Computer.windows -> name.endsWith(".msi") || name.endsWith(".exe")
        File("/usr/bin/dpkg").exists() -> name.endsWith(".deb")
        File("/usr/bin/rpm").exists() -> name.endsWith(".rpm")
        else -> false
    }

    /** The website's note: the newest version, what it brings, its page, and its files, each with where to get it. */
    internal class Note(val version: String, val notes: String, val page: String?, val files: List<NoteFile>)

    internal class NoteFile(val name: String, val urls: List<String>)

    companion object {
        internal fun parse(text: String): Note? {
            val root = Json.parseToJsonElement(text).jsonObject
            fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
            val version = root.text("version") ?: return null
            val files = (root["files"] as? JsonArray).orEmpty().mapNotNull { file ->
                val each = file as? JsonObject ?: return@mapNotNull null
                val name = each.text("name") ?: return@mapNotNull null
                NoteFile(name, (each["urls"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content })
            }
            return Note(version, root.text("notes").orEmpty(), root.text("page"), files)
        }

        /** -1, 0 or 1 as version [a] is older than, the same as or newer than [b], number by number: 1.0.16 after 1.0.9. */
        internal fun compare(a: String, b: String): Int {
            val left = a.split('.').map { it.toIntOrNull() ?: 0 }
            val right = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (at in 0 until maxOf(left.size, right.size)) {
                val difference = left.getOrElse(at) { 0 }.compareTo(right.getOrElse(at) { 0 })
                if (difference != 0) return difference
            }
            return 0
        }

        private const val ADDRESS = "https://rajendrapandey.info.np/blazix/desktop.json"
        private const val LOOK = "look"
        private const val FIRST_LOOK_MS = 20_000L
        private const val LOOK_EVERY_MS = 12 * 60 * 60_000L
        private const val TIMEOUT_MS = 15_000
    }
}
