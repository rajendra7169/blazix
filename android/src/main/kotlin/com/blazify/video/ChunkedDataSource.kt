package com.blazify.video

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Reads a media file as a run of bounded requests instead of one open-ended
 * one, while the player still sees a single continuous stream.
 *
 * The media server paces an open-ended request to about the video's own
 * bitrate, so a player that asks for "everything from here" starves the moment
 * it needs more than real time: at the start, after a seek, or whenever the
 * connection hiccups. A bounded request for a few megabytes is served at full
 * speed (measured on 2026-10-18: 11.7 Mbit/s open-ended against 70 Mbit/s for a
 * 10 MB piece of the same file).
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long = DEFAULT_CHUNK_BYTES,
) : DataSource {

    private var spec: DataSpec? = null
    private var position = 0L
    /** Where the caller's request ends, exclusive, or unset when it runs to the end of the file. */
    private var requestEnd = C.LENGTH_UNSET.toLong()
    /** The whole file's size, when known. */
    private var fileSize = C.LENGTH_UNSET.toLong()
    private var chunkEnd = 0L

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        requestEnd = if (dataSpec.length == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else dataSpec.position + dataSpec.length
        fileSize = declaredSize(dataSpec.uri)
        openChunk()
        return when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            fileSize != C.LENGTH_UNSET.toLong() -> fileSize - position
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            val read = upstream.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                return read
            }
            // A piece ran out. A short piece means the file itself ended.
            if (position < chunkEnd || isFinished()) return C.RESULT_END_OF_INPUT
            upstream.close()
            openChunk()
        }
    }

    private fun isFinished() =
        (requestEnd != C.LENGTH_UNSET.toLong() && position >= requestEnd) ||
            (fileSize != C.LENGTH_UNSET.toLong() && position >= fileSize)

    private fun openChunk() {
        val dataSpec = checkNotNull(spec)
        val limit = listOf(requestEnd, fileSize).filter { it != C.LENGTH_UNSET.toLong() }.minOrNull()
        val length = if (limit == null) chunkBytes else minOf(chunkBytes, limit - position)
        upstream.open(dataSpec.subrange(position - dataSpec.position, length))
        chunkEnd = position + length
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        upstream.close()
        spec = null
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource())
    }

    private companion object {
        const val DEFAULT_CHUNK_BYTES = 10L * 1024 * 1024

        /** The service writes each file's size into its link as `clen`. */
        fun declaredSize(uri: Uri): Long =
            uri.getQueryParameter("clen")?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
    }
}
