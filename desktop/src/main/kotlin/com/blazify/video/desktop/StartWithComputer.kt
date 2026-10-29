package com.blazify.video.desktop

import java.io.File

/**
 * Starting Blazix as the computer starts, in the tray rather than as a window, for listening all day: on Linux an
 * entry in the desktop's autostart folder, which every desktop reads at sign-in.
 */
internal object StartWithComputer {

    private val entry: File get() {
        val config = System.getenv("XDG_CONFIG_HOME") ?: "${System.getProperty("user.home")}/.config"
        return File(config, "autostart/blazix.desktop")
    }

    /** The program that started this app, as installed; null when it wasn't started from an installed copy. */
    private val program: String? get() = ProcessHandle.current().info().command().orElse(null)
        ?.let { File(it).parentFile?.parentFile?.let { home -> File(home, "bin/Blazix") } }
        ?.takeIf { it.canExecute() }?.path

    val supported: Boolean get() = System.getProperty("os.name").orEmpty().startsWith("Linux") && program != null

    val on: Boolean get() = entry.exists()

    fun set(on: Boolean) {
        if (!on) {
            entry.delete()
            return
        }
        val path = program ?: return
        entry.parentFile.mkdirs()
        entry.writeText(
            """
            [Desktop Entry]
            Type=Application
            Name=Blazix
            Comment=Blazix in the tray, ready to play
            Exec="$path" --tray
            Icon=blazix-Blazix
            X-GNOME-Autostart-enabled=true
            """.trimIndent() + "\n",
        )
    }
}
