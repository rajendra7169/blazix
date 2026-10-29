package com.blazify.video.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/** What differs from one kind of computer to another: which it is, the installed program, and Windows' registry. */
internal object Computer {

    val windows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    val linux: Boolean = System.getProperty("os.name").orEmpty().startsWith("Linux")

    /**
     * The program that started this app, as installed: Blazix.exe on Windows, bin/Blazix beside the app on Linux.
     * Null when it wasn't started from an installed copy, as while it is being built.
     */
    val program: String? by lazy {
        val command = ProcessHandle.current().info().command().orElse(null) ?: return@lazy null
        if (windows) {
            File(command).takeIf { it.name.equals("Blazix.exe", ignoreCase = true) && it.isFile }?.path
        } else {
            File(command).parentFile?.parentFile?.let { home -> File(home, "bin/Blazix") }?.takeIf { it.canExecute() }?.path
        }
    }

    /** Runs [command] and says whether it ended well, with what it printed. */
    fun run(vararg command: String): Pair<Boolean, String> = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        (process.waitFor() == 0) to said
    }.getOrDefault(false to "")

    /**
     * Sets a value under the person's own part of the Windows registry, needing no administrator; a null [name]
     * sets the key's own value. Written directly, as quotes don't survive being handed to reg.exe.
     */
    fun setRegistry(key: String, name: String?, value: String): Boolean = runCatching {
        if (!Advapi32Util.registryKeyExists(WinReg.HKEY_CURRENT_USER, key)) Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, key)
        Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, key, name.orEmpty(), value)
    }.isSuccess

    fun registryHas(key: String, name: String): Boolean =
        runCatching { Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, name) }.getOrDefault(false)

    fun registryRead(key: String, name: String?): String? =
        runCatching { Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, key, name.orEmpty()) }.getOrNull()

    fun deleteRegistry(key: String, name: String) {
        runCatching { Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, key, name) }
    }
}
