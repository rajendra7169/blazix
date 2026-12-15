package com.blazify.video.desktop

import com.blazify.video.core.update.UpdateFeeds
import com.blazify.video.core.update.UpdateFinder
import com.blazify.video.core.update.UpdatePlatform
import com.blazify.video.core.update.UpdateRules
import com.blazify.video.desktop.signin.AppFolder
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Says when a new Blazix is out and opens its download for this kind of computer in the browser. It reads the
 * website's note of the newest version first, then the releases on GitHub, GitLab and Codeberg, so it still
 * hears of a new version while any one of them is down ([UpdateFinder]). Only an installed copy looks, twice a
 * day while it runs, and only while the person leaves it on.
 */
internal class UpdateCheck(private val scope: CoroutineScope) {

    /** A newer version: its number, what it brings, and the address of its file for this computer. */
    class Update(val version: String, val notes: String, val download: String)

    private val memory = WindowMemory(File(AppFolder.dir, "updates.properties"))
    private val looking = MutableStateFlow(memory.flag(LOOK) != false)
    private val newer = MutableStateFlow<Update?>(null)
    private val finder by lazy { UpdateFinder() }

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

    private suspend fun look() {
        val mine = running ?: return
        // The first place with a file this computer installs; with none, the first answer, for its page.
        val found = runCatching {
            finder.latestFrom(UpdateFeeds.sources(UpdatePlatform.Desktop, null), Locale.getDefault().toLanguageTag(), allowHttp = false) { release ->
                release.files.any { file -> fits(file.name) }
            }
        }.getOrNull() ?: return
        if (UpdateRules.compare(found.versionName, mine) <= 0) return
        val download = found.files.firstOrNull { file -> fits(file.name) }?.urls?.firstOrNull() ?: found.page ?: return
        newer.value = Update(found.versionName, found.notes.trim(), download)
    }

    /** Whether a file of the new version is the kind this computer installs. */
    private fun fits(name: String): Boolean = when {
        Computer.windows -> name.endsWith(".msi") || name.endsWith(".exe")
        File("/usr/bin/dpkg").exists() -> name.endsWith(".deb")
        File("/usr/bin/rpm").exists() -> name.endsWith(".rpm")
        else -> false
    }

    companion object {
        private const val LOOK = "look"
        private const val FIRST_LOOK_MS = 20_000L
        private const val LOOK_EVERY_MS = 12 * 60 * 60_000L
    }
}
