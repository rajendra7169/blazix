package com.blazify.video.core.music

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * The fingerprint of a few seconds of sound, in the form the song finder reads, made from the sound itself
 * on the phone, so only the fingerprint ever leaves it, never the recording.
 *
 * Brought over from the same maker's Blazify music app, whose recogniser ports the vibra signature library
 * (https://github.com/marin-m/SongRec, GPL-3.0) to Kotlin; Blazify's recognition is based on the MusicRecognizer
 * project by Aleksey Saenko (https://github.com/aleksey-saenko/MusicRecognizer, GPL-3.0). Thanks to both.
 * Here it runs on every platform, with no Java parts.
 */
object SongSignature {

    /** The sample rate the fingerprint is made at. */
    const val SAMPLE_RATE = 16_000

    /**
     * The fingerprint of [samples], mono 16-bit sound at [SAMPLE_RATE], as the `data:` address the song finder
     * takes. At most twelve seconds of it are read.
     */
    fun of(samples: ShortArray): String {
        require(samples.isNotEmpty()) { "no sound to fingerprint" }
        return Fingerprint().process(samples)
    }

    /**
     * [samples] of mono sound at [from] samples a second, made [to] samples a second by drawing a straight line
     * between each two, which is all a fingerprint needs.
     */
    fun resample(samples: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || samples.isEmpty()) return samples
        val ratio = to.toDouble() / from
        val length = (samples.size * ratio).toInt()
        return ShortArray(length) { i ->
            val at = i / ratio
            val index = at.toInt()
            val part = at - index
            if (index + 1 < samples.size) {
                (samples[index] * (1.0 - part) + samples[index + 1] * part).toInt().toShort()
            } else {
                samples[index.coerceAtMost(samples.size - 1)]
            }
        }
    }

    private const val FFT_SIZE = 2048
    private const val FFT_OUTPUT_SIZE = FFT_SIZE / 2 + 1
    private const val MAX_PEAKS = 255
    private const val MAX_SECONDS = 12.0
    private const val RING = 256

    /** The Hanning window the library uses: w[i] = 0.5 × (1 − cos(2π(i+1)/2049)). */
    private val HANNING = DoubleArray(FFT_SIZE) { i -> 0.5 * (1.0 - cos(2.0 * PI * (i + 1).toDouble() / 2049.0)) }

    private val OTHER_OFFSETS = intArrayOf(-53, -45, 165, 172, 179, 186, 193, 200, 214, 221, 228, 235, 242, 249)
    private val NEIGHBOURS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
    private val SPREAD_BACK = intArrayOf(-1, -3, -6)

    private class Peak(val pass: Int, val magnitude: Int, val bin: Int)

    private class Fingerprint {
        private val samplesRing = IntArray(FFT_SIZE)
        private var samplesAt = 0
        private val ffts = Array(RING) { DoubleArray(FFT_OUTPUT_SIZE) }
        private var fftAt = 0
        private val spreads = Array(RING) { DoubleArray(FFT_OUTPUT_SIZE) }
        private var spreadAt = 0
        private var spreadsWritten = 0
        private var sampleCount = 0
        /** The peaks found in each of the four frequency bands: 250–520, 520–1450, 1450–3500 and 3500–5500 Hz. */
        private val bands = Array(4) { mutableListOf<Peak>() }
        private var peakCount = 0

        fun process(pcm: ShortArray): String {
            var offset = 0
            while (offset + 128 <= pcm.size) {
                // As the library does: stop once both twelve seconds and enough peaks are in.
                if (sampleCount.toDouble() / SAMPLE_RATE >= MAX_SECONDS && peakCount >= MAX_PEAKS) break
                sampleCount += 128
                for (k in offset until offset + 128) {
                    samplesRing[samplesAt] = pcm[k].toInt()
                    samplesAt = (samplesAt + 1) % FFT_SIZE
                }
                transform()
                spread()
                if (spreadsWritten >= 47) findPeaks()
                offset += 128
            }
            return encode()
        }

        private fun transform() {
            val windowed = DoubleArray(FFT_SIZE) { i -> samplesRing[(samplesAt + i) % FFT_SIZE].toDouble() * HANNING[i] }
            realFft(windowed).copyInto(ffts[fftAt])
            fftAt = (fftAt + 1) % RING
        }

        private fun spread() {
            val spread = ffts[(fftAt - 1 + RING) % RING].copyOf()
            // Across frequencies: the largest of each three neighbours.
            for (pos in 0 until FFT_OUTPUT_SIZE - 2) spread[pos] = maxOf(spread[pos], spread[pos + 1], spread[pos + 2])
            // Across time: older spreads take the largest of themselves and what came after; the new one keeps
            // only its spreading across frequencies, as in the library.
            for (pos in 0 until FFT_OUTPUT_SIZE) {
                var most = spread[pos]
                for (back in SPREAD_BACK) {
                    val older = spreads[((spreadAt + back) % RING + RING) % RING]
                    if (older[pos] > most) most = older[pos]
                    older[pos] = most
                }
            }
            spread.copyInto(spreads[spreadAt])
            spreadAt = (spreadAt + 1) % RING
            spreadsWritten++
        }

        private fun findPeaks() {
            val fft46 = ffts[(fftAt - 46 + RING * 2) % RING]
            val spread49 = spreads[(spreadAt - 49 + RING * 2) % RING]
            for (bin in 10 until FFT_OUTPUT_SIZE - 8) {
                val value = fft46[bin]
                if (value < 1.0 / 64.0 || value < spread49[bin]) continue
                var around = 0.0
                for (n in NEIGHBOURS) if (spread49[bin + n] > around) around = spread49[bin + n]
                if (value <= around) continue
                for (other in OTHER_OFFSETS) {
                    val v = spreads[((spreadAt + other) % RING + RING) % RING][bin - 1]
                    if (v > around) around = v
                }
                if (value <= around) continue

                val pass = spreadsWritten - 46
                val magnitude = ln(max(1.0 / 64.0, value)) * 1477.3 + 6144
                val before = ln(max(1.0 / 64.0, fft46[bin - 1])) * 1477.3 + 6144
                val after = ln(max(1.0 / 64.0, fft46[bin + 1])) * 1477.3 + 6144
                val variation1 = magnitude * 2 - before - after
                val variation2 = (after - before) * 32 / variation1
                val correctedBin = bin * 64.0 + variation2
                val hertz = correctedBin * (16000.0 / 2.0 / 1024.0 / 64.0)
                val band = when {
                    hertz < 250.0 -> continue
                    hertz < 520.0 -> 0
                    hertz < 1450.0 -> 1
                    hertz < 3500.0 -> 2
                    hertz <= 5500.0 -> 3
                    else -> continue
                }
                bands[band] += Peak(pass, magnitude.toInt(), correctedBin.toInt())
                peakCount++
            }
        }

        @OptIn(ExperimentalEncodingApi::class)
        private fun encode(): String {
            val contents = Bytes()
            for (band in 0..3) {
                val peaks = bands[band]
                if (peaks.isEmpty()) continue
                val written = Bytes()
                var lastPass = 0
                for (peak in peaks) {
                    if (peak.pass - lastPass >= 255) {
                        written.byte(0xFF)
                        written.int(peak.pass)
                        lastPass = peak.pass
                    }
                    written.byte(peak.pass - lastPass)
                    written.short(peak.magnitude)
                    written.short(peak.bin)
                    lastPass = peak.pass
                }
                contents.int(0x60030040 + band)
                contents.int(written.size)
                contents.bytes(written.toArray())
                repeat((4 - written.size % 4) % 4) { contents.byte(0) }
            }
            val body = contents.toArray()
            val whole = Bytes()
            whole.int(0xcafe2580.toInt())
            whole.int(0) // The checksum, filled in below.
            whole.int(body.size + 8)
            whole.int(0x94119c00.toInt())
            repeat(3) { whole.int(0) }
            whole.int(3 shl 27) // The sample rate, 16 kHz.
            repeat(2) { whole.int(0) }
            whole.int((sampleCount + SAMPLE_RATE * 0.24).toInt())
            whole.int((15 shl 19) + 0x40000)
            whole.int(0x40000000)
            whole.int(body.size + 8)
            whole.bytes(body)
            val out = whole.toArray()
            val check = crc32(out, 8)
            for (i in 0..3) out[4 + i] = (check ushr (8 * i) and 0xFF).toByte()
            return "data:audio/vnd.shazam.sig;base64," + Base64.encode(out)
        }
    }

    /** Bytes written one after another, numbers little-endian. */
    private class Bytes {
        private var data = ByteArray(1024)
        var size = 0
            private set

        fun byte(value: Int) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value.toByte()
        }

        fun short(value: Int) {
            byte(value and 0xFF)
            byte(value ushr 8 and 0xFF)
        }

        fun int(value: Int) {
            for (i in 0..3) byte(value ushr (8 * i) and 0xFF)
        }

        fun bytes(values: ByteArray) = values.forEach { byte(it.toInt()) }

        fun toArray() = data.copyOf(size)
    }

    /** The standard CRC-32 of [bytes] from [from] on. */
    internal fun crc32(bytes: ByteArray, from: Int = 0): Int {
        var crc = 0xFFFFFFFF.toInt()
        for (i in from until bytes.size) crc = CRC_TABLE[(crc xor bytes[i].toInt()) and 0xFF] xor (crc ushr 8)
        return crc.inv()
    }

    private val CRC_TABLE = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (0xEDB88320.toInt() xor (c ushr 1)) else c ushr 1 }
        c
    }

    /**
     * The strength of each frequency in [windowed] (2048 values), as the library's FFTW output gives it:
     * (re² + im²) / 2¹⁷ for each of the 1025 lowest, never below 1e-10. An iterative radix-2 transform.
     */
    private fun realFft(windowed: DoubleArray): DoubleArray {
        val n = windowed.size
        val re = windowed.copyOf()
        val im = DoubleArray(n)
        var j = 0
        for (i in 1 until n) {
            var bit = n ushr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit ushr 1
            }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var length = 2
        while (length <= n) {
            val half = length ushr 1
            val angle = -PI / half
            val stepRe = cos(angle)
            val stepIm = sin(angle)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until half) {
                    val u = i + k
                    val v = u + half
                    val oddRe = re[v] * wRe - im[v] * wIm
                    val oddIm = re[v] * wIm + im[v] * wRe
                    re[v] = re[u] - oddRe
                    im[v] = im[u] - oddIm
                    re[u] += oddRe
                    im[u] += oddIm
                    val nextRe = wRe * stepRe - wIm * stepIm
                    wIm = wRe * stepIm + wIm * stepRe
                    wRe = nextRe
                }
                i += length
            }
            length = length shl 1
        }
        val scale = 1.0 / (1 shl 17)
        return DoubleArray(FFT_OUTPUT_SIZE) { k -> max((re[k] * re[k] + im[k] * im[k]) * scale, 1e-10) }
    }
}
