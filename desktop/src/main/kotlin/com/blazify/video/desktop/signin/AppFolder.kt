package com.blazify.video.desktop.signin

import java.io.File

/** Where the desktop app keeps what is its own: the sign-in window's browser profile among it. */
object AppFolder {
    val dir: File by lazy {
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
        val home = System.getProperty("user.home")
        val base = when {
            windows -> System.getenv("APPDATA") ?: "$home\\AppData\\Roaming"
            else -> System.getenv("XDG_DATA_HOME") ?: "$home/.local/share"
        }
        File(base, if (windows) "Blazix" else "blazix").apply { mkdirs() }
    }
}
