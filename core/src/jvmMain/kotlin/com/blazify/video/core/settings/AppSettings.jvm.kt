package com.blazify.video.core.settings

import com.russhwolf.settings.PropertiesSettings
import com.russhwolf.settings.Settings
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.prefs.Preferences

/**
 * On a computer, what the app saves goes in a file of its own in the app's folder. The Java preferences the
 * settings library would use refuse anything over 8 KB, which a long history passes, so every save of the
 * library failed. What was kept there before is brought over the first time.
 */
internal actual fun appSettings(): Settings = SettingsFiles.plain

internal object SettingsFiles {
    private val folder: File by lazy {
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
        val home = System.getProperty("user.home")
        val base = when {
            windows -> System.getenv("APPDATA") ?: "$home\\AppData\\Roaming"
            else -> System.getenv("XDG_DATA_HOME") ?: "$home/.local/share"
        }
        File(base, if (windows) "Blazix" else "blazix").apply { mkdirs() }
    }

    val plain: Settings by lazy { open(File(folder, "settings.properties"), bringOver = true, private = false) }

    /** The account's sign-in, apart from the rest and readable by this person alone. */
    val secret: Settings by lazy { open(File(folder, "account.properties"), bringOver = false, private = true) }

    private fun open(file: File, bringOver: Boolean, private: Boolean): Settings {
        val kept = Properties()
        if (file.exists()) {
            runCatching { file.inputStream().use(kept::load) }
        } else if (bringOver) {
            runCatching {
                val old = Preferences.userRoot()
                old.keys().forEach { key -> old.get(key, null)?.let { kept.setProperty(key, it) } }
            }
            if (!kept.isEmpty) save(kept, file, private)
        }
        return PropertiesSettings(kept) { save(it, file, private) }
    }

    /** Writes [properties] to a new file beside [file], then puts it in its place, so a save cut short loses nothing. */
    @Synchronized
    private fun save(properties: Properties, file: File, private: Boolean) {
        runCatching {
            val fresh = File(file.parentFile, file.name + ".new")
            fresh.outputStream().use { properties.store(it, null) }
            if (private) runCatching { Files.setPosixFilePermissions(fresh.toPath(), PosixFilePermissions.fromString("rw-------")) }
            Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
