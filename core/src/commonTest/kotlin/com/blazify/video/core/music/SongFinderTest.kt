package com.blazify.video.core.music

import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SongFinderTest {

    @Test
    fun theChecksumIsTheStandardOne() {
        assertEquals(0xCBF43926.toInt(), SongSignature.crc32("123456789".encodeToByteArray()))
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun aFingerprintHasTheFindersShapeAndChecksOut() {
        val samples = tune()
        val signature = SongSignature.of(samples)
        val prefix = "data:audio/vnd.shazam.sig;base64,"
        assertTrue(signature.startsWith(prefix))
        val bytes = Base64.decode(signature.removePrefix(prefix))
        fun int(at: Int) = (0..3).sumOf { (bytes[at + it].toInt() and 0xFF) shl (8 * it) }
        assertEquals(0xcafe2580.toInt(), int(0))
        assertEquals(SongSignature.crc32(bytes, 8), int(4))
        assertEquals(bytes.size - 48, int(8))
        assertEquals(0x94119c00.toInt(), int(12))
        // The same sound always gives the same fingerprint, and it holds some peaks.
        assertEquals(signature, SongSignature.of(samples))
        assertTrue(bytes.size > 56)
    }

    /** Five seconds of a made-up tune at the fingerprint's own rate: a new note every fifth of a second. */
    private fun tune(): ShortArray {
        val notes = doubleArrayOf(330.0, 392.0, 523.0, 440.0, 659.0, 587.0, 494.0, 784.0, 698.0, 880.0)
        return ShortArray(SongSignature.SAMPLE_RATE * 5) { i ->
            val t = i.toDouble() / SongSignature.SAMPLE_RATE
            val note = notes[(i / (SongSignature.SAMPLE_RATE / 5)) % notes.size]
            ((sin(2 * PI * note * t) + 0.5 * sin(2 * PI * note * 3 * t)) * 8000).toInt().toShort()
        }
    }

    @Test
    fun resamplingKeepsTheLengthInProportion() {
        val samples = ShortArray(44_100) { (it % 100).toShort() }
        assertEquals(16_000, SongSignature.resample(samples, 44_100, 16_000).size)
        assertEquals(samples.toList(), SongSignature.resample(samples, 16_000, 16_000).toList())
    }

    @Test
    fun theSongIsReadFromTheAnswer() {
        val answer = Json.parseToJsonElement(
            """{"track":{"title":"Morning Light","subtitle":"The Example Band","images":{"coverart":"https://example.com/small.jpg","coverarthq":"https://example.com/big.jpg"}}}""",
        )
        assertEquals(HeardSong("Morning Light", "The Example Band", "https://example.com/big.jpg"), readSong(answer))
        assertEquals("Morning Light The Example Band", readSong(answer)?.searchWords)
    }

    @Test
    fun noTrackMeansNoSong() {
        assertNull(readSong(Json.parseToJsonElement("""{"matches":[]}""")))
        assertNull(readSong(Json.parseToJsonElement("""{"track":{"title":""}}""")))
    }

    @Test
    fun theSongPlaysAsTheFirstOrdinaryVideo() {
        fun video(id: String, short: Boolean = false, live: Boolean = false) =
            Item.Video(VideoId.fromLink(id)!!, id, null, null, null, null, null, emptyList(), live, short, emptyList())
        val results = listOf(video("aaaaaaaaaaa", short = true), video("bbbbbbbbbbb", live = true), video("ccccccccccc"), video("ddddddddddd"))
        assertEquals("ccccccccccc", songVideo(results)?.id?.value)
        assertNull(songVideo(results.take(2)))
    }
}
