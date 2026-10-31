package com.blazify.video.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/** What differs from one kind of computer to another: which it is, the installed program, and Windows' registry. */
internal object Computer {

    val windows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    val linux: Boolean = System.getProperty("os.name").orEmpty().startsWith("Linux")

    /**
     * A computer with little to spare: four threads of the processor at most, or under 6 GB of memory. It gets a video
     * of at most 720p unless asked for more, and goes without what only looks nice: previews on resting on a card, and
     * things moving between screens. BLAZIX_LIGHT=1 or 0 says which it is, whatever the computer.
     */
    val weak: Boolean by lazy {
        System.getenv("BLAZIX_LIGHT")?.let { return@lazy it != "0" }
        Runtime.getRuntime().availableProcessors() <= WEAK_THREADS || (memoryBytes() ?: Long.MAX_VALUE) < WEAK_MEMORY_BYTES
    }

    /** All the memory the computer has, when it can be read. */
    private fun memoryBytes(): Long? = runCatching {
        if (windows) {
            com.sun.jna.platform.win32.WinBase.MEMORYSTATUSEX().also { com.sun.jna.platform.win32.Kernel32.INSTANCE.GlobalMemoryStatusEx(it) }.ullTotalPhys.toLong()
        } else {
            File("/proc/meminfo").useLines { lines -> lines.first { it.startsWith("MemTotal:") } }.filter(Char::isDigit).toLong() * KILOBYTE
        }
    }.getOrNull()

    private const val WEAK_THREADS = 4
    private const val WEAK_MEMORY_BYTES = 6_000_000_000L
    private const val KILOBYTE = 1024L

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

    /**
     * Lets each window show its picture without waiting for the screen to be ready for it, set before the first
     * window opens. Every window is drawn in one go, then waited for; the desktop answers a minimized window only
     * once a second, so with the main window minimized the picture-in-picture window moved a frame a second. The
     * drawing keeps its own pace of one picture each time the screen refreshes, so nothing runs faster than before.
     */
    fun drawWithoutWaiting() {
        if (!linux) return
        runCatching {
            val setenv = com.sun.jna.NativeLibrary.getInstance("c").getFunction("setenv")
            // Mesa's drivers read the first, NVIDIA's the second; whatever the person set themselves stays.
            setenv.invokeInt(arrayOf<Any>("vblank_mode", "0", 0))
            setenv.invokeInt(arrayOf<Any>("__GL_SYNC_TO_VBLANK", "0", 0))
        }
    }

    /**
     * Keeps memory from being held in many separate pools, one for each of the app's threads, which the system's
     * allocator makes by default and which, with this many threads, came to hundreds of megabytes doing nothing.
     */
    fun fewerMemoryPools() {
        if (!linux) return
        runCatching { com.sun.jna.NativeLibrary.getInstance("c").getFunction("mallopt").invokeInt(arrayOf<Any>(M_ARENA_MAX, MEMORY_POOLS)) }
    }

    private const val M_ARENA_MAX = -8
    private const val MEMORY_POOLS = 2

    /**
     * Leaves a file of the classes the app opens with, when it has none, so that it opens faster from then on. The Linux
     * package makes it as it installs, where the person's own programs can't write; Windows' installer has no such step,
     * but there the app's folder is the person's. Made as the app goes, as it takes the processor for some seconds, by a
     * copy of the app that does only this and ends. Any trouble just leaves things as they were.
     */
    fun makeStartupFile() {
        val program = program ?: return
        val version = System.getProperty("jpackage.app-version") ?: return
        val folder = System.getProperty("compose.application.resources.dir")?.let { File(it).parentFile } ?: return
        val classes = File(folder, "resources/startup-classes.lst")
        val file = File(folder, "startup-$version.jsa")
        // The file's first bytes are written last, so one that was cut short begins with nothing.
        val made = file.length() > 0 && runCatching { file.inputStream().use { it.read() } }.getOrDefault(0) != 0
        if (made || !classes.isFile || !folder.canWrite()) return
        runCatching {
            // An earlier version's, which an update leaves behind.
            folder.listFiles { other -> other.name.startsWith("startup-") && other.extension == "jsa" && other != file }?.forEach { it.delete() }
            ProcessBuilder(program).apply {
                // What the running app's own start left here would have the copy skip reading how the app is put together.
                environment().keys.removeAll { it.startsWith("_JPACKAGE") }
                environment()["JAVA_TOOL_OPTIONS"] = "-Xshare:dump -XX:SharedClassListFile=\"${classes.path}\""
                redirectErrorStream(true)
                redirectOutput(ProcessBuilder.Redirect.DISCARD)
            }.start()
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
