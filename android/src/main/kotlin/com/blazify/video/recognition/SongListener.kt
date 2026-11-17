package com.blazify.video.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.blazify.video.core.music.SongAnswer
import com.blazify.video.core.music.SongFinder
import com.blazify.video.core.music.SongOutcome
import com.blazify.video.core.music.SongSignature
import com.blazify.video.core.net.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone

/**
 * Listens through the microphone for the song playing nearby and names it. The recording side of the same maker's
 * Blazify music app, whose recognition is based on the MusicRecognizer project by Aleksey Saenko
 * (https://github.com/aleksey-saenko/MusicRecognizer, GPL-3.0); thanks to him.
 *
 * It asks after four seconds of sound, again after eight and last after twelve, each time with everything heard
 * so far, so a clear song is named quickly and a hard one still gets the whole twelve seconds. The sound stays on
 * the phone: only its fingerprint is sent.
 */
internal class SongListener(private val finder: SongFinder) {

    /** Listens and names the song; the microphone permission must already be granted. */
    @SuppressLint("MissingPermission")
    suspend fun listen(): SongAnswer = coroutineScope {
        val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (least <= 0) return@coroutineScope unheard("the microphone has no way to record")
        val record = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(least, RATE))
        }.getOrNull()
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            record?.release()
            return@coroutineScope unheard("the microphone couldn't be opened")
        }
        val heard = ShortArray(RATE * TRIES.last())
        val sound = Heard()
        val recording = launch(Dispatchers.IO) {
            try {
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    sound.failed = true
                    return@launch
                }
                val chunk = maxOf(least / 2, 1024)
                while (isActive && sound.count < heard.size) {
                    val read = record.read(heard, sound.count, minOf(chunk, heard.size - sound.count))
                    if (read < 0) {
                        sound.failed = true
                        return@launch
                    }
                    sound.count += read
                }
            } finally {
                runCatching { record.stop() }
                record.release()
                sound.done = true
            }
        }
        var answer = SongAnswer(SongOutcome.Unknown)
        for (seconds in TRIES) {
            while (sound.count < seconds * RATE && !sound.done) delay(WAIT_MS)
            if (sound.failed || sound.count < RATE) {
                answer = unheard("the microphone stopped giving sound")
                break
            }
            val count = sound.count
            val signature = withContext(Dispatchers.Default) {
                SongSignature.of(SongSignature.resample(heard.copyOf(count), RATE, SongSignature.SAMPLE_RATE))
            }
            answer = finder.find(signature, count * 1000L / RATE, TimeZone.getDefault().id)
            if (answer.outcome != SongOutcome.Unknown || sound.done) break
        }
        recording.cancel()
        Diagnostics.info("songs", "identify a song: ${answer.outcome.name.lowercase()} after ${sound.count / RATE} s of sound")
        answer
    }

    private fun unheard(why: String): SongAnswer {
        Diagnostics.warn("songs", why)
        return SongAnswer(SongOutcome.Unheard)
    }

    /** How much sound is in so far, and whether the recording has ended or failed, shared with the recording. */
    private class Heard {
        @Volatile var count = 0
        @Volatile var done = false
        @Volatile var failed = false
    }

    private companion object {
        /** The rate every Android phone can record at; the fingerprint is made at its own lower rate from it. */
        const val RATE = 44_100

        /** After how many seconds of sound the song finder is asked. */
        val TRIES = listOf(4, 8, 12)

        const val WAIT_MS = 100L
    }
}
