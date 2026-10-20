package com.blazify.video

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.net.Diagnostics
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Saves a download as a copy on the phone, outside the app, to play or send anywhere: its picture and sound
 * joined into one video in Movies, under Blazix, as WebM for VP9 with Opus and MP4 otherwise; a sound-only
 * download copied into Music. The download itself stays in the app.
 */
object DownloadExport {

    /** Saves [item]; true once the copy is complete. */
    suspend fun save(context: Context, item: DownloadItem): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val video = item.videoFile
            val audio = item.audioFile
            if (item.audioOnly || video == null || video == audio) copySound(context, item, audio ?: video ?: return@runCatching false) else join(context, item, video, audio ?: return@runCatching false)
        }.getOrElse {
            Diagnostics.warn("downloads", "${item.id}: a copy couldn't be saved to the phone: ${it::class.simpleName}")
            false
        }
    }

    private fun join(context: Context, item: DownloadItem, videoPath: String, audioPath: String): Boolean {
        val video = MediaExtractor().apply { setDataSource(videoPath) }
        val audio = MediaExtractor().apply { setDataSource(audioPath) }
        try {
            val videoTrack = trackOf(video, "video/") ?: return false
            val audioTrack = trackOf(audio, "audio/") ?: return false
            val videoFormat = video.getTrackFormat(videoTrack)
            val audioFormat = audio.getTrackFormat(audioTrack)
            val videoMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val audioMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val webm = videoMime in WEBM_VIDEO && audioMime in WEBM_AUDIO
            val uri = newEntry(context, item, if (webm) "webm" else "mp4", if (webm) "video/webm" else "video/mp4", movies = true) ?: return false
            val done = context.contentResolver.openFileDescriptor(uri, "rw")?.use { file ->
                val muxer = MediaMuxer(file.fileDescriptor, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    video.selectTrack(videoTrack)
                    audio.selectTrack(audioTrack)
                    val toVideo = muxer.addTrack(videoFormat)
                    val toAudio = muxer.addTrack(audioFormat)
                    muxer.start()
                    copySamples(video, muxer, toVideo)
                    copySamples(audio, muxer, toAudio)
                    muxer.stop()
                    true
                } finally {
                    runCatching { muxer.release() }
                }
            } == true
            finish(context, uri, done)
            if (done) Diagnostics.info("downloads", "${item.id}: a copy was saved to the phone as ${if (webm) "WebM" else "MP4"}")
            return done
        } finally {
            video.release()
            audio.release()
        }
    }

    /**
     * A sound-only download into Music: AAC as it is, in M4A; Opus moved from its WebM into Ogg without being
     * encoded again, the form music players and the phone's own library take.
     */
    private fun copySound(context: Context, item: DownloadItem, path: String): Boolean {
        if (!path.endsWith(".webm")) {
            val uri = newEntry(context, item, "m4a", "audio/mp4", movies = false) ?: return false
            val done = context.contentResolver.openOutputStream(uri)?.use { out -> File(path).inputStream().use { it.copyTo(out) }; true } == true
            finish(context, uri, done)
            if (done) Diagnostics.info("downloads", "${item.id}: its sound was saved to the phone as M4A")
            return done
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val sound = MediaExtractor().apply { setDataSource(path) }
        try {
            val track = trackOf(sound, "audio/") ?: return false
            val format = sound.getTrackFormat(track)
            if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_OPUS) return false
            val uri = newEntry(context, item, "ogg", "audio/ogg", movies = false) ?: return false
            val done = context.contentResolver.openFileDescriptor(uri, "rw")?.use { file ->
                val muxer = MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                try {
                    sound.selectTrack(track)
                    val to = muxer.addTrack(format)
                    muxer.start()
                    copySamples(sound, muxer, to)
                    muxer.stop()
                    true
                } finally {
                    runCatching { muxer.release() }
                }
            } == true
            finish(context, uri, done)
            if (done) Diagnostics.info("downloads", "${item.id}: its sound was saved to the phone as Ogg")
            return done
        } finally {
            sound.release()
        }
    }

    private fun copySamples(from: MediaExtractor, to: MediaMuxer, track: Int) {
        val buffer = ByteBuffer.allocate(SAMPLE_BUFFER)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val size = from.readSampleData(buffer, 0)
            if (size < 0) break
            info.set(0, size, from.sampleTime, if (from.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            to.writeSampleData(track, buffer, info)
            from.advance()
        }
    }

    private fun trackOf(extractor: MediaExtractor, kind: String): Int? =
        (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true }

    /** A new entry in Movies or Music, under Blazix, named after the video; held back from other apps until written. */
    private fun newEntry(context: Context, item: DownloadItem, extension: String, mime: String, movies: Boolean): Uri? {
        val name = item.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifEmpty { item.id }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$extension")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${if (movies) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC}/Blazix")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val collection = if (movies) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        return context.contentResolver.insert(collection, values)
    }

    private fun finish(context: Context, uri: Uri, done: Boolean) {
        if (!done) {
            context.contentResolver.delete(uri, null, null)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
    }

    private val WEBM_VIDEO = setOf(MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
    private val WEBM_AUDIO = setOf(MediaFormat.MIMETYPE_AUDIO_OPUS, MediaFormat.MIMETYPE_AUDIO_VORBIS)
    private const val SAMPLE_BUFFER = 4 * 1024 * 1024
}
