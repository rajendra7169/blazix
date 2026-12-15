package com.blazify.video

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.update.AppRelease
import com.blazify.video.core.update.ReleaseFile
import com.blazify.video.core.update.UpdateFeeds
import com.blazify.video.core.update.UpdateFinder
import com.blazify.video.core.update.UpdatePlatform
import com.blazify.video.core.update.UpdateRules
import com.blazify.video.ui.frame.AppUpdates
import com.blazify.video.ui.frame.UpdateStatus
import com.blazify.video.ui.frame.UpdateStep
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Keeps Blazix up to date without any store: looks once a day for a newer version, on the website first and then
 * GitHub, GitLab and Codeberg ([UpdateFinder]), and when the person taps Update fetches the APK into the app's
 * cache, checks it is the file published and signed with this app's own key, and hands it to the system's
 * installer, which asks the person to confirm. Nothing is fetched until they tap, and nothing is ever forced.
 */
class AppUpdater(private val context: Context) : AppUpdates {

    private val scope: CoroutineScope = MainScope()
    private val kept = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val finder by lazy { UpdateFinder() }
    private val state = MutableStateFlow(UpdateStatus())
    private var looking: Job? = null
    private var fetching: Job? = null

    override val installed: String = BuildConfig.VERSION_NAME
    override val status: StateFlow<UpdateStatus> = state.asStateFlow()

    init {
        // The version found on an earlier day shows again, without asking anyone, unless it is installed by now. Read
        // away from the screen's thread, so opening the app never waits on it.
        scope.launch {
            val release = withContext(Dispatchers.IO) {
                kept.getString(KEPT_RELEASE, null)?.let(UpdateFeeds::fromKept)?.takeIf { release ->
                    UpdateRules.isNewer(release, installed, BuildConfig.VERSION_CODE).also { newer -> if (!newer) forget() }
                }
            }
            if (release != null && state.value.release == null) offer(release, manual = false)
        }
    }

    /** Looks by itself, as the app opens, at most once a day. */
    fun lookIfDue() {
        if (!UpdateRules.due(kept.getLong(LAST_LOOK, 0), System.currentTimeMillis())) return
        look(manual = false)
    }

    override fun checkNow() = look(manual = true)

    private fun look(manual: Boolean) {
        if (looking?.isActive == true || fetching?.isActive == true) return
        if (manual) state.update { it.copy(step = UpdateStep.Checking) }
        looking = scope.launch {
            val found = withContext(Dispatchers.IO) {
                val test = testNote()
                runCatching {
                    finder.latestFrom(
                        UpdateFeeds.sources(UpdatePlatform.Android, test),
                        Locale.getDefault().toLanguageTag(),
                        allowHttp = test != null && BuildConfig.DEBUG,
                    ) { pick(it) != null }
                }.getOrNull()
            }
            // Nobody answering, as with no connection as the app opens, is tried again in an hour, not a day.
            val now = System.currentTimeMillis()
            kept.edit().putLong(LAST_LOOK, if (found != null) now else now - UpdateRules.CHECK_EVERY_MS + RETRY_LOOK_MS).apply()
            when {
                found == null -> {
                    Diagnostics.info("updates", "no place said which version is the newest")
                    state.update { current ->
                        when {
                            // A version found before stays offered.
                            current.release != null -> current.copy(step = if (current.step == UpdateStep.Checking) UpdateStep.Available else current.step)
                            else -> current.copy(step = if (manual) UpdateStep.CheckFailed else UpdateStep.Idle)
                        }
                    }
                }
                UpdateRules.isNewer(found, installed, BuildConfig.VERSION_CODE) -> {
                    kept.edit().putString(KEPT_RELEASE, UpdateFeeds.toWebsiteJson(found)).apply()
                    offer(found, manual)
                }
                else -> {
                    withContext(Dispatchers.IO) { forget() }
                    state.value = UpdateStatus(step = if (manual) UpdateStep.UpToDate else UpdateStep.Idle)
                }
            }
        }
    }

    /** Shows [release] as available: on Home too, unless this is a look by itself and the person said Later to it. */
    private fun offer(release: AppRelease, manual: Boolean) {
        val hidden = !manual && !UpdateRules.offer(release, kept.getString(LATER, null))
        val size = pick(release)?.size ?: 0L
        val busy = state.value.release?.versionName == release.versionName && state.value.step !in RESTING
        state.value = if (busy) state.value.copy(hidden = hidden) else UpdateStatus(UpdateStep.Available, release, hidden, total = size)
    }

    private fun forget() {
        kept.edit().remove(KEPT_RELEASE).apply()
        updatesDir().listFiles()?.forEach { it.delete() }
    }

    override fun later() {
        val release = state.value.release ?: return
        kept.edit().putString(LATER, release.versionName).apply()
        state.update { it.copy(hidden = true) }
    }

    override fun cancel() {
        fetching?.cancel()
        fetching = null
        state.update { it.copy(step = UpdateStep.Available, problem = null) }
    }

    override fun update() {
        val now = state.value
        val release = now.release ?: return
        when (now.step) {
            UpdateStep.NeedsPermission -> askToInstall()
            UpdateStep.Ready -> readyFile(release)?.let(::install) ?: fetch(release)
            UpdateStep.Downloading, UpdateStep.Verifying -> Unit
            else -> fetch(release)
        }
    }

    /** Back in the app, as from the settings page that lets it install apps: carries on where it was asked to. */
    fun cameBack() {
        val now = state.value
        if (now.step == UpdateStep.NeedsPermission && context.packageManager.canRequestPackageInstalls()) {
            now.release?.let(::readyFile)?.let(::install)
        }
    }

    // --- Fetching ---------------------------------------------------------------------------------------------

    /** The APK for this phone, out of a version's files. */
    private fun pick(release: AppRelease): ReleaseFile? = UpdateRules.pickFile(release.files, ".apk", Build.SUPPORTED_ABIS.toList(), ABIS)

    private fun updatesDir() = File(context.cacheDir, "updates").apply { mkdirs() }

    private fun fileFor(release: AppRelease) = File(updatesDir(), "blazix-${release.versionName.filter { it.isLetterOrDigit() || it in ".-" }}.apk")

    /** The fetched and checked file for [release], while it is still there. */
    private fun readyFile(release: AppRelease): File? = fileFor(release).takeIf { it.isFile && it.length() > 0 }

    private fun fetch(release: AppRelease) {
        val file = pick(release)
        if (file == null) {
            // A version with no APK for Android, only a page: the browser takes it from there.
            openPage(release.page ?: UpdateFeeds.RELEASES_PAGE)
            return
        }
        if (fetching?.isActive == true) return
        fetching = scope.launch {
            val ready = fileFor(release)
            val partial = File(ready.path + ".part")
            // Earlier versions' files go; this one's part is kept to carry on from.
            updatesDir().listFiles()?.filter { it != ready && it != partial }?.forEach { it.delete() }
            // Fetched and checked already, as before the installer was closed: checked again, and installed.
            if (ready.isFile) {
                state.value = UpdateStatus(UpdateStep.Verifying, release, hidden = false, done = ready.length(), total = ready.length())
                if (withContext(Dispatchers.IO) { verify(file, ready) } == null) {
                    install(ready)
                    return@launch
                }
                ready.delete()
            }
            state.value = UpdateStatus(UpdateStep.Downloading, release, hidden = false, done = partial.length(), total = file.size)
            val problem = try {
                withContext(Dispatchers.IO) { download(file, partial, ready) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Diagnostics.warn("updates", "the download failed: ${e::class.simpleName}: ${e.message}")
                "The update couldn't be downloaded. Check the connection and try again."
            }
            if (problem != null) {
                state.value = UpdateStatus(UpdateStep.Failed, release, hidden = false, total = file.size, problem = problem)
                return@launch
            }
            install(ready)
        }
    }

    /**
     * Fetches [file] into [partial], trying each of its addresses in turn and carrying on from the bytes already
     * saved after a dropped connection, then checks it and renames it [ready]. Gives back what went wrong, or null.
     */
    private suspend fun download(file: ReleaseFile, partial: File, ready: File): String? {
        var lastProblem = "The update couldn't be downloaded. Check the connection and try again."
        for (url in file.urls) {
            var tries = 0
            while (tries < TRIES_PER_ADDRESS) {
                tries++
                currentCoroutineContext().ensureActive()
                val finished = try {
                    fetchFrom(url, partial)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Diagnostics.warn("updates", "${host(url)} stopped at ${partial.length()} bytes: ${e.message}")
                    if (e is Refused) tries = TRIES_PER_ADDRESS
                    false
                }
                if (!finished) {
                    delay(RETRY_PAUSE_MS * tries)
                    continue
                }
                state.update { it.copy(step = UpdateStep.Verifying) }
                val problem = verify(file, partial)
                if (problem == null) {
                    ready.delete()
                    if (!partial.renameTo(ready)) throw IOException("Couldn't keep the download")
                    Diagnostics.info("updates", "downloaded and checked ${file.name} from ${host(url)}")
                    return null
                }
                // Not the file published, or not signed by this app's key: it goes, and the next address is tried.
                Diagnostics.warn("updates", "the file from ${host(url)} failed its check: $problem")
                partial.delete()
                lastProblem = problem
                state.update { it.copy(step = UpdateStep.Downloading, done = 0) }
                break
            }
        }
        // What was saved stays, for Try again to carry on from.
        return lastProblem
    }

    /** Fetches what is still missing of [partial] from [url]; true once it holds the whole file. */
    private suspend fun fetchFrom(url: String, partial: File): Boolean {
        var done = partial.length()
        val request = Request.Builder().url(url).header("User-Agent", "Blazix-updates").apply { if (done > 0) header("Range", "bytes=$done-") }.build()
        val call = http.newCall(request)
        // Cancel stops a read waiting on a quiet connection at once, rather than when it times out.
        val stop = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (response.code == 416 && done > 0) {
                    // Asked to carry on past the end: what is saved is all of it, or something else; the check says.
                    return true
                }
                if (!response.isSuccessful) throw Refused("HTTP ${response.code}")
                val body = response.body ?: throw IOException("The server sent nothing")
                val resumed = response.code == 206
                if (!resumed && done > 0) {
                    // The server sent it all again from the start: so does the file.
                    partial.delete()
                    done = 0
                }
                val total = body.contentLength().takeIf { it > 0 }?.let { it + done }
                state.update { it.copy(done = done, total = total ?: it.total) }
                var shown = 0L
                FileOutputStream(partial, true).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            // The card redraws a few times a second at most, not for every piece.
                            if (done - shown >= SHOW_EVERY_BYTES) {
                                shown = done
                                state.update { it.copy(done = done) }
                            }
                        }
                    }
                }
                state.update { it.copy(done = done) }
                return total == null || done >= total
            }
        } finally {
            stop?.dispose()
        }
    }

    /** What is wrong with the fetched [partial], or null when it is the file published and an update of this app. */
    private fun verify(file: ReleaseFile, partial: File): String? {
        if (!UpdateRules.checksumMatches(file.sha256, sha256(partial))) return "The download didn't match the published file, so it wasn't installed."
        val incoming = archiveInfo(partial) ?: return "The download isn't an app Android can read, so it wasn't installed."
        if (incoming.packageName != context.packageName) return "The download isn't Blazix, so it wasn't installed."
        if (versionCodeOf(incoming) <= BuildConfig.VERSION_CODE) return "The download isn't newer than the Blazix you have."
        val mine = signers(installedInfo(), withHistory = false)
        val theirs = signers(incoming, withHistory = true)
        if (!UpdateRules.sameSigner(mine, theirs)) return "The download isn't signed like your Blazix, so it wasn't installed."
        return null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(file.path, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)

    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun installedInfo(): PackageInfo =
        context.packageManager.getPackageInfo(context.packageName, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    /**
     * The SHA-256 of each certificate signing [info]: the keys signing it now, and with [withHistory] the keys a
     * rotated key came from, so an update signed after a key rotation still counts as ours.
     */
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo, withHistory: Boolean): Set<String> {
        val certificates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) signing.apkContentsSigners.toList()
            else signing.apkContentsSigners.toList() + if (withHistory) signing.signingCertificateHistory.orEmpty().toList() else emptyList()
        } else {
            info.signatures.orEmpty().toList()
        }
        return certificates.filterNotNull().map { certificate ->
            MessageDigest.getInstance("SHA-256").digest(certificate.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    // --- Installing -------------------------------------------------------------------------------------------

    /** Hands [file] to the system's installer, after the person lets the app install apps where Android asks that. */
    private fun install(file: File) {
        val release = state.value.release ?: return
        if (!context.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateStatus(UpdateStep.NeedsPermission, release, hidden = false, done = file.length(), total = file.length())
            askToInstall()
            return
        }
        state.value = UpdateStatus(UpdateStep.Ready, release, hidden = false, done = file.length(), total = file.length())
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val open = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(open) }.onFailure {
            Diagnostics.warn("updates", "the installer wouldn't open: ${it.message}")
            state.value = UpdateStatus(UpdateStep.Failed, release, hidden = false, total = file.length(), problem = "Android's installer wouldn't open. Try again.")
        }
    }

    /** Takes the person to where they let Blazix install apps. */
    private fun askToInstall() {
        val own = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(own) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun openPage(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /**
     * A note of the newest version to read instead of the website's, for a test: set from the desk with
     * `adb shell setprop debug.blazix.updates <address>`, which only someone with the phone on adb can do.
     */
    private fun testNote(): String? = runCatching {
        val process = ProcessBuilder("getprop", TEST_PROPERTY).redirectErrorStream(true).start()
        val value = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor(2, TimeUnit.SECONDS)
        value.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }.getOrNull()?.also { Diagnostics.info("updates", "reading the test note at $it") }

    private fun host(url: String) = url.substringAfter("://").substringBefore('/')

    /** A server that said no: asking it again won't change that. */
    private class Refused(message: String) : IOException(message)

    private companion object {
        const val KEPT_RELEASE = "release"
        const val LAST_LOOK = "lastLook"
        const val LATER = "later"
        const val TEST_PROPERTY = "debug.blazix.updates"
        const val APK = "application/vnd.android.package-archive"
        const val TRIES_PER_ADDRESS = 3
        const val RETRY_LOOK_MS = 60 * 60_000L
        const val RETRY_PAUSE_MS = 1_500L
        const val BUFFER = 64 * 1024
        const val SHOW_EVERY_BYTES = 256 * 1024L
        val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val RESTING = setOf(UpdateStep.Idle, UpdateStep.Checking, UpdateStep.UpToDate, UpdateStep.CheckFailed, UpdateStep.Available, UpdateStep.Failed)

        /** Timeouts per read, not for the whole file: tens of megabytes over a slow line can take minutes. */
        val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}
