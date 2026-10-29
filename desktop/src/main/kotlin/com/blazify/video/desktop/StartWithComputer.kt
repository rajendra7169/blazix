package com.blazify.video.desktop

import java.io.File

/**
 * Starting Blazix as the computer starts, in the tray rather than as a window, for listening all day: on Linux an
 * entry in the desktop's autostart folder, which every desktop reads at sign-in; on Windows a line under Run in
 * the person's own registry, which Windows reads as they sign in.
 */
internal object StartWithComputer {

    private val entry: File get() {
        val config = System.getenv("XDG_CONFIG_HOME") ?: "${System.getProperty("user.home")}/.config"
        return File(config, "autostart/blazix.desktop")
    }

    private const val RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val NAME = "Blazix"

    val supported: Boolean get() = (Computer.linux || Computer.windows) && Computer.program != null

    val on: Boolean get() = if (Computer.windows) Computer.registryHas(RUN, NAME) else entry.exists()

    fun set(on: Boolean) {
        val path = Computer.program
        if (Computer.windows) {
            if (on && path != null) Computer.setRegistry(RUN, NAME, "\"$path\" --tray") else Computer.deleteRegistry(RUN, NAME)
            return
        }
        if (!on) {
            entry.delete()
            return
        }
        path ?: return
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
