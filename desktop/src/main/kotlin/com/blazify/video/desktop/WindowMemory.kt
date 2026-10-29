package com.blazify.video.desktop

import com.blazify.video.desktop.signin.AppFolder
import java.io.File
import java.util.Properties

/**
 * A few values kept in a file of their own in the app's folder. By default what the window was like when it was last closed, kept for the next start: its size and place, whether it filled
 * the screen, theater mode, how loud the player was, and whether the music player showed its record.
 */
internal class WindowMemory(private val file: File = File(AppFolder.dir, "window.properties")) {
    private val kept = Properties().apply { runCatching { file.inputStream().use(::load) } }

    fun int(key: String): Int? = kept.getProperty(key)?.toIntOrNull()
    fun float(key: String): Float? = kept.getProperty(key)?.toFloatOrNull()
    fun flag(key: String): Boolean? = kept.getProperty(key)?.toBooleanStrictOrNull()
    fun text(key: String): String = kept.getProperty(key).orEmpty()

    /** Keeps [values], written at once to a new file put in place of the old. */
    @Synchronized
    fun keep(values: Map<String, Any>) {
        values.forEach { (key, value) -> kept.setProperty(key, value.toString()) }
        runCatching {
            val fresh = File(file.parentFile, file.name + ".new")
            fresh.outputStream().use { kept.store(it, null) }
            fresh.renameTo(file)
        }
    }
}
