package com.blazify.video.core.net

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.time.TimeSource

/**
 * Everything that went wrong in the app, small or large, noted as it happens and kept on the device
 * across restarts, so one report holds all of it: requests that failed or were slow, how each video
 * started, playback errors, screens that couldn't load, downloads, casting, and the app ending
 * unexpectedly. Nothing private goes in: no cookies, tokens, account names, search words or full web
 * addresses. The person copies the report from Settings when they want to; nothing is ever sent by itself.
 */
@OptIn(ExperimentalTime::class)
object Diagnostics {

    enum class Level { Info, Warning, Problem }

    /** One thing noted: when, where in the app, how bad, and what. */
    data class Entry(val atMs: Long, val area: String, val level: Level, val text: String)

    private val noted = MutableStateFlow<List<Entry>>(emptyList())

    /** Everything noted, oldest first. */
    val entries: StateFlow<List<Entry>> = noted.asStateFlow()

    private var file: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val toWrite = Channel<String>(Channel.UNLIMITED)
    private var writing = false

    /** Requests made since the app opened, and how many failed or were slow, for the report's summary. */
    private val requests = MutableStateFlow(Triple(0, 0, 0))

    /**
     * Keeps the notes in [folder] from now on, reading back what earlier runs noted. Notes that the app
     * ended unexpectedly last time, when it neither left nor closed properly. Called once as the app starts.
     */
    fun keepIn(folder: String, about: String) {
        if (file != null) return
        val path = "$folder/$FILE_NAME"
        file = path
        val earlier = runCatching {
            if (SystemFileSystem.exists(Path(path))) SystemFileSystem.source(Path(path)).buffered().use { it.readString() } else ""
        }.getOrDefault("").lines().mapNotNull(::readLine).takeLast(KEPT)
        noted.value = earlier + noted.value
        val last = earlier.lastOrNull()
        if (last != null && last.area == AREA_APP && !last.text.startsWith(LEFT) && !last.text.startsWith(CRASHED)) {
            add(AREA_APP, Level.Problem, "the app ended unexpectedly last time, after: ${last.text}")
        }
        startWriting()
        // A file grown long is cut back to its newest notes as the app starts.
        if (earlier.size >= KEPT) rewrite()
        add(AREA_APP, Level.Info, "$STARTED $about")
        installCrashHook()
    }

    fun info(area: String, text: String) = add(area, Level.Info, text)

    fun warn(area: String, text: String) = add(area, Level.Warning, text)

    fun problem(area: String, text: String) = add(area, Level.Problem, text)

    /** Notes that the app went to the background, so a stop after this isn't taken for a crash. */
    fun left() {
        inFront = false
        turns++
        add(AREA_APP, Level.Info, LEFT)
    }

    fun back() {
        inFront = true
        turns++
        add(AREA_APP, Level.Info, "came back to the front")
    }

    /**
     * Says the app started with nothing on screen, as when the system starts it for a job of its own, so the
     * screen isn't checked for freezes until [back] says it is in front. Call it before [watchFreezes], on a
     * platform that calls [back] each time the app comes to the front, the first time too.
     */
    fun startsUnseen() {
        inFront = false
    }

    /** Whether the app is in front, and how many times it went and came back, so a pause in the background isn't taken for a freeze. */
    private var inFront = true
    private var turns = 0

    /**
     * Notes each time the screen stops answering touches for a while: [onMain] runs what it is given on
     * the thread that draws the screen. A freeze still going on is noted at once, so one that ends the
     * app is in the next report too. Called once as the app starts.
     */
    fun watchFreezes(onMain: (() -> Unit) -> Unit) {
        if (watching) return
        watching = true
        scope.launch {
            while (true) {
                delay(FREEZE_CHECK_MS)
                if (!inFront) continue
                val turn = turns
                val asked = TimeSource.Monotonic.markNow()
                val answered = CompletableDeferred<Unit>()
                onMain { answered.complete(Unit) }
                val quick = withTimeoutOrNull(FREEZE_MS) { answered.await() }
                if (quick == null && turn == turns) add(AREA_SCREEN, Level.Warning, "the screen has not answered for ${FREEZE_MS / 1000} s")
                answered.await()
                val ms = asked.elapsedNow().inWholeMilliseconds
                if (ms >= STUCK_MS && turn == turns) add(AREA_SCREEN, if (ms >= FROZEN_MS) Level.Problem else Level.Warning, "the screen froze for $ms ms")
            }
        }
    }

    private var watching = false

    /**
     * Notes a crash at once, written straight to the file before the app goes, for the platform's
     * crash handler: the next start reports it.
     */
    fun crashed(what: String) {
        val entry = Entry(nowMs(), AREA_APP, Level.Problem, "$CRASHED ${what.take(CRASH_TEXT)}")
        noted.update { it + entry }
        val path = file ?: return
        runCatching { SystemFileSystem.sink(Path(path), append = true).buffered().use { it.writeString(writeLine(entry) + "\n") } }
    }

    /** Counts a request to the service, noting it when it failed or was slow. */
    internal fun request(where: String, status: Int?, ms: Long, problem: String? = null) {
        // The lookups that answer 404 for "nothing here", such as a video with no sponsor parts, haven't failed.
        val nothingThere = status == 404 && NOTHING_THERE.any { where.startsWith(it) }
        val failed = !nothingThere && (problem != null || (status != null && status >= 400))
        val slow = ms >= SLOW_MS
        requests.update { (all, bad, late) -> Triple(all + 1, bad + if (failed) 1 else 0, late + if (slow) 1 else 0) }
        when {
            problem != null -> add(AREA_NETWORK, Level.Problem, "$where failed after $ms ms: $problem")
            failed -> add(AREA_NETWORK, if (where.contains("googlevideo")) Level.Info else Level.Warning, "$where answered $status in $ms ms")
            slow -> add(AREA_NETWORK, Level.Warning, "$where took $ms ms")
        }
    }

    /** Forgets everything noted. */
    fun clear() {
        noted.value = emptyList()
        requests.value = Triple(0, 0, 0)
        rewrite()
    }

    /**
     * The bug report as one text to copy or share: what the person said went wrong ([kind] and [happened], both
     * optional), the app and the phone ([about], from the platform), a count of what went wrong where, the
     * important notes (problems and warnings, newest first, with each crash's stack), then the recent log.
     */
    fun report(about: Map<String, String>, kind: String? = null, happened: String = ""): String {
        val all = noted.value
        val out = StringBuilder()
        out.append("Blazix bug report, ").append(clock(nowMs())).append('\n')
        kind?.takeIf { it.isNotBlank() }?.let { out.append("Problem: ").append(it).append('\n') }
        happened.replace('\n', ' ').trim().take(HAPPENED).takeIf { it.isNotEmpty() }?.let { out.append("What happened: ").append(it).append('\n') }
        out.append('\n')
        about.forEach { (key, value) -> out.append(key).append(": ").append(value).append('\n') }
        val (sent, failed, slow) = requests.value
        out.append("\nSince the app opened: ").append(sent).append(" requests to the service, ").append(failed).append(" failed, ").append(slow).append(" slow\n")
        val problems = all.filter { it.level != Level.Info }
        out.append("\nWhat went wrong, by area (").append(problems.size).append(" of ").append(all.size).append(" notes):\n")
        if (problems.isEmpty()) out.append("  nothing\n")
        problems.groupBy { it.area }.entries.sortedByDescending { it.value.size }.forEach { (area, list) ->
            val worst = list.count { it.level == Level.Problem }
            out.append("  ").append(area).append(": ").append(list.size).append(if (worst > 0) " ($worst serious)" else "").append('\n')
        }
        val important = problems.takeLast(IMPORTANT)
        out.append("\nImportant, newest first (").append(important.size).append(" of ").append(problems.size).append(" problems and warnings):\n")
        if (important.isEmpty()) out.append("  nothing\n")
        important.asReversed().forEach { out.append(line(it)) }
        val recent = all.takeLast(RECENT)
        out.append("\nRecent log, newest first (").append(recent.size).append(" of ").append(all.size).append(" notes):\n")
        recent.asReversed().forEach { out.append(line(it)) }
        return out.toString()
    }

    private fun line(entry: Entry): String =
        clock(entry.atMs) + ' ' + MARK.getValue(entry.level) + ' ' + entry.area + ": " + entry.text + '\n'

    private fun add(area: String, level: Level, text: String) {
        val entry = Entry(nowMs(), area, level, text.replace('\n', ' ').take(ENTRY_TEXT))
        noted.update { (it + entry).takeLast(KEPT) }
        if (file != null) toWrite.trySend(writeLine(entry))
    }

    private fun startWriting() {
        if (writing) return
        writing = true
        scope.launch(Dispatchers.IO) {
            for (line in toWrite) {
                val path = file ?: continue
                runCatching { SystemFileSystem.sink(Path(path), append = true).buffered().use { it.writeString(line + "\n") } }
            }
        }
    }

    private fun rewrite() {
        val path = file ?: return
        val lines = noted.value.takeLast(KEPT).joinToString("") { writeLine(it) + "\n" }
        scope.launch(Dispatchers.IO) { runCatching { SystemFileSystem.sink(Path(path)).buffered().use { it.writeString(lines) } } }
    }

    private fun writeLine(entry: Entry) = "${entry.atMs}\t${entry.level.name}\t${entry.area}\t${entry.text}"

    private fun readLine(line: String): Entry? {
        val parts = line.split('\t', limit = 4)
        if (parts.size < 4) return null
        val at = parts[0].toLongOrNull() ?: return null
        val level = Level.entries.firstOrNull { it.name == parts[1] } ?: return null
        return Entry(at, parts[2], level, parts[3])
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    /** A time as "2026-10-19 19:41:05", in UTC, the same on every device. */
    private fun clock(ms: Long): String = kotlin.time.Instant.fromEpochMilliseconds(ms).toString().substringBefore('.').replace('T', ' ') + " UTC"

    /** The one-tap answers to "what's wrong?", the same words on every platform. */
    val PROBLEM_KINDS: List<String> = listOf("Video won't play", "No sound", "Stops or buffers", "A page won't load", "App closes or freezes", "Something else")

    /** Services that answer 404 when they simply have nothing for a video. */
    private val NOTHING_THERE = listOf("sponsor.ajay.app", "lrclib.net", "returnyoutubedislikeapi.com")

    private const val FILE_NAME = "diagnostics.log"
    private const val KEPT = 800
    /** The newest problems and warnings the report puts first, and the newest notes of the log it ends with. */
    private const val IMPORTANT = 60
    /** The longest of what the person wrote about what happened, kept to one line in the report. */
    private const val HAPPENED = 1000
    private const val RECENT = 200
    private const val ENTRY_TEXT = 600
    private const val CRASH_TEXT = 4000
    private const val SLOW_MS = 4_000L
    private const val AREA_APP = "app"
    private const val AREA_NETWORK = "network"
    private const val AREA_SCREEN = "screen"
    private const val FREEZE_CHECK_MS = 1_000L
    private const val STUCK_MS = 700L
    private const val FREEZE_MS = 2_000L
    private const val FROZEN_MS = 5_000L
    private const val STARTED = "started"
    private const val LEFT = "went to the background"
    private const val CRASHED = "CRASHED:"
    private val MARK = mapOf(Level.Info to "·", Level.Warning to "!", Level.Problem to "✗")
}

/** Catches what would end the app on this platform and notes it before the app goes. */
internal expect fun installCrashHook()
