package com.blazify.video.desktop

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Files on the computer: the windows to choose a backup to read or where to write one, and where saved frames go. */
internal object DesktopFiles {

    /** Asks for a file to read, then reads it as text; null when none was chosen or it couldn't be read. */
    fun open(onRead: (String?) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Restore from a backup", FileDialog.LOAD)
        dialog.isVisible = true
        val chosen = dialog.file?.let { File(dialog.directory, it) }
        onRead(chosen?.let { runCatching { it.readText() }.getOrNull() })
    }

    /** Asks where to write [text], offering [name], and writes it there; false when nothing was chosen or it failed. */
    fun save(name: String, text: String, onDone: (Boolean) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Save a backup", FileDialog.SAVE)
        dialog.file = name
        dialog.isVisible = true
        val chosen = dialog.file?.let { File(dialog.directory, it) } ?: return onDone(false)
        onDone(runCatching { chosen.writeText(text) }.isSuccess)
    }

    /** Where saved frames go: Pictures › Blazix, as on the phones. */
    val frames: File by lazy {
        val home = System.getProperty("user.home")
        val pictures = File(home, "Pictures").takeIf { it.isDirectory } ?: File(home)
        File(pictures, "Blazix")
    }

    /** A new file for a frame of the video called [title], named after it and the moment it was saved. */
    fun frameFile(title: String?): File {
        val name = title.orEmpty().replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(NAME_MOST).ifEmpty { "Blazix" }
        val at = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))
        return File(frames, "$name $at.png")
    }

    private const val NAME_MOST = 80
}
