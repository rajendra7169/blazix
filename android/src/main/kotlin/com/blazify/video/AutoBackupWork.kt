package com.blazify.video

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.blazify.video.core.library.AutoBackups
import com.blazify.video.core.library.Backups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Backing up by itself on Android: every day or every week, the same file "Back up everything" makes is
 * written into a folder the person picked once, named by its date, and only the newest five made this way
 * are kept there. The system gives the app a turn every few hours, and the app looks too whenever it
 * opens; each time it backs up only once one is due. A folder that can no longer be reached is said so
 * under the setting, to be picked again.
 */
object AutoBackupWork {

    /** Starts the regular look, or stops it. */
    fun schedule(context: Context, on: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) {
            jobs.cancel(JOB)
            return
        }
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, AutoBackupJob::class.java))
                .setPeriodic(LOOK_EVERY_MS)
                .setPersisted(true)
                .build(),
        )
    }

    /** What the setting's row says under it, kept up to date as backups are made and the folder is picked. */
    val status: StateFlow<String> get() = said.asStateFlow()
    private val said = MutableStateFlow("")

    /** The folder backups go into, as the system granted it, or null before one is picked. */
    fun folder(context: Context): Uri? = kept(context).getString(FOLDER, null)?.let(Uri::parse)

    /** Keeps [folder], picked by the person, for every backup from now on, and holds on to the right to write there. */
    fun useFolder(context: Context, folder: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(folder, flags) }
        // The folder picked before is let go, so the app holds on to one only.
        folder(context)?.takeIf { it != folder }?.let { old -> runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) } }
        kept(context).edit().putString(FOLDER, folder.toString()).putBoolean(UNREACHABLE, false).apply()
        refresh(context)
    }

    /**
     * Notes that backups every [days] days were asked for while the person picks a folder, kept with the app
     * rather than the screen, which the system may make afresh while its folder picker is open.
     */
    fun ask(context: Context, days: Int) = kept(context).edit().putInt(ASKED, days).apply()

    /** How often backups were asked for when the folder picker opened. */
    fun asked(context: Context): Int = kept(context).getInt(ASKED, 1)

    /** Whether the folder picked can still be written to: the right to it kept, and the folder still there. */
    fun reachable(context: Context): Boolean {
        val folder = folder(context) ?: return false
        if (context.contentResolver.persistedUriPermissions.none { it.uri == folder && it.isWritePermission }) return false
        return runCatching { nameOf(context, folder) != null }.getOrDefault(false)
    }

    private val backingUp = Mutex()

    /** Backs up now when one is due, or at once with [now], as when a folder has just been picked. True when a backup was made. */
    suspend fun backUp(context: Context, now: Boolean = false): Boolean = backingUp.withLock {
        val app = context.app
        val every = app.preferences.current.autoBackupDays
        val folder = folder(context)
        val today = LocalDate.now().toEpochDay()
        val kept = kept(context)
        if (every <= 0 || folder == null || (!now && !AutoBackups.isDue(kept.getLong(LAST_DAY, -1), today, every))) return false
        // The whole library as text, made away from the screen's thread whoever asks for the backup.
        val text = withContext(Dispatchers.Default) { Backups.export(app.library, app.preferences, app.appearance, System.currentTimeMillis()) }
        val written = withContext(Dispatchers.IO) { runCatching { write(context, folder, AutoBackups.fileName(today), text) }.getOrDefault(false) }
        Log.i(LOG_TAG, if (written) "backed up by itself" else "backing up by itself failed: the folder couldn't be reached")
        kept.edit().apply { if (written) putLong(LAST_DAY, today) }.putBoolean(UNREACHABLE, !written).apply()
        refresh(context)
        written
    }

    /** Words the row's line afresh: off, when the last backup was made and into which folder, or that the folder can't be reached. */
    fun refresh(context: Context) {
        val app = context.app
        val kept = kept(context)
        val folder = folder(context)
        said.value = when {
            app.preferences.current.autoBackupDays <= 0 -> "Every day or every week, into a folder you pick"
            folder == null -> "Pick a folder to keep them in"
            kept.getBoolean(UNREACHABLE, false) || !reachable(context) -> "The folder can't be reached any more. Tap to pick it again"
            else -> {
                val last = AutoBackups.lastText(kept.getLong(LAST_DAY, -1), LocalDate.now().toEpochDay())
                runCatching { nameOf(context, folder) }.getOrNull()?.let { "$last, in $it" } ?: last
            }
        }
    }

    /** The name of the picked [folder], such as "Documents", or null when it can't be found. */
    private fun nameOf(context: Context, folder: Uri): String? {
        val document = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        return context.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
    }

    /**
     * Writes [text] as [name] into [folder], over a file of that name made earlier the same day, then lets go
     * of the backups made this way beyond the newest five. Other files there are never touched.
     */
    private fun write(context: Context, folder: Uri, name: String, text: String): Boolean {
        val resolver = context.contentResolver
        val folderId = DocumentsContract.getTreeDocumentId(folder)
        val there = HashMap<String, Uri>()
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(folder, folderId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { rows ->
            while (rows.moveToNext()) there[rows.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(folder, rows.getString(0))
        } ?: return false
        val file = there[name]
            ?: DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(folder, folderId), "application/json", name)
            ?: return false
        resolver.openOutputStream(file, "wt")?.use { it.write(text.encodeToByteArray()) } ?: return false
        AutoBackups.toLetGo(there.keys.toList() + name).forEach { old -> there[old]?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } } }
        return true
    }

    private fun kept(context: Context) = context.getSharedPreferences("auto-backup", Context.MODE_PRIVATE)

    private const val JOB = 4110
    private const val FOLDER = "folder"
    private const val LAST_DAY = "last-day"
    private const val UNREACHABLE = "unreachable"
    private const val ASKED = "asked"
    private const val LOOK_EVERY_MS = 6 * 60 * 60_000L
}

private const val LOG_TAG = "Blazix"

/** The system's turn, every few hours, to back up when one is due. */
class AutoBackupJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                AutoBackupWork.backUp(this@AutoBackupJob)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "backing up by itself failed", e)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
