package com.blazify.video.core.look

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlin.math.max

/**
 * Every colour Blazix draws with, as ARGB. Built from one seed colour, so a
 * new accent, a video's artwork or the wallpaper recolours the whole app at
 * once, and every platform gets exactly the same values.
 */
data class Palette(
    /** The screen behind everything. */
    val ground: Int,
    /** Cards and fields. */
    val surface: Int,
    /** Things that sit on a card: chips, the mini player. */
    val raised: Int,
    val line: Int,
    /** Behind the bottom bar. */
    val bar: Int,
    val text: Int,
    /** Secondary text, readable on the ground and on cards. */
    val muted: Int,
    val faint: Int,
    val accent: Int,
    /** Text and icons placed on the accent. */
    val onAccent: Int,
    val good: Int,
    /** Behind labels placed over pictures, which are dark in both modes. */
    val scrim: Int,
    val isDark: Boolean,
)

object Palettes {

    /**
     * The palette for [seed]. Hue comes from the seed; how light each part is
     * comes from fixed tones chosen so text stays readable whatever the seed.
     * Neutrals carry a whisper of the seed's hue so the greys feel related.
     */
    fun build(seed: Int, dark: Boolean, pureBlack: Boolean = false): Palette {
        val source = Hct.fromInt(seed)
        val hue = source.hue
        val accentChroma = max(source.chroma, 48.0)
        fun neutral(tone: Double, chroma: Double = 4.0) = Hct.from(hue, chroma, tone).toInt()
        fun accentAt(tone: Double, chroma: Double = accentChroma) = Hct.from(hue, chroma, tone).toInt()

        return if (dark) {
            Palette(
                ground = if (pureBlack) BLACK else neutral(4.0, 2.0),
                surface = neutral(if (pureBlack) 7.0 else 9.0),
                raised = neutral(if (pureBlack) 11.0 else 13.0),
                line = neutral(20.0),
                bar = if (pureBlack) BLACK else neutral(6.0, 2.0),
                text = neutral(95.0, 6.0),
                muted = neutral(68.0),
                faint = neutral(52.0),
                accent = accentAt(70.0),
                onAccent = accentAt(10.0, 16.0),
                good = GOOD_DARK,
                scrim = SCRIM,
                isDark = true,
            )
        } else {
            Palette(
                ground = neutral(98.0, 3.0),
                surface = neutral(100.0, 0.0),
                raised = neutral(94.0),
                line = neutral(88.0),
                bar = neutral(97.0, 3.0),
                text = neutral(10.0, 6.0),
                muted = neutral(40.0),
                faint = neutral(55.0),
                accent = accentAt(45.0),
                onAccent = accentAt(99.0, 4.0),
                good = GOOD_LIGHT,
                scrim = SCRIM,
                isDark = false,
            )
        }
    }

    /**
     * The colour that best represents a picture, for theming the app after
     * what is playing. [pixels] are ARGB; a few thousand are plenty. Null when
     * the picture has no colour worth using, such as a grey one.
     */
    fun seedFrom(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        val counts = QuantizerCelebi.quantize(pixels, 128)
        return Score.score(counts, 1, null, true).firstOrNull()
    }

    /**
     * The colours of the glow around a playing video, from a small copy of its picture, [pixels]
     * in ARGB, [width] across: one each for its left, middle and right, made a little livelier so
     * they read as light, and as bright as suits [dark] or light pages. A grey part gives a grey.
     */
    fun ambientFrom(pixels: IntArray, width: Int, dark: Boolean): List<Int> {
        val height = if (width > 0) pixels.size / width else 0
        if (height == 0) return emptyList()
        return (0 until AMBIENT_PARTS).map { part ->
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0
            for (y in 0 until height) for (x in part * width / AMBIENT_PARTS until (part + 1) * width / AMBIENT_PARTS) {
                val c = pixels[y * width + x]
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
                n++
            }
            val mean = if (n == 0) BLACK else (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
            val hct = Hct.fromInt(mean)
            val chroma = if (hct.chroma < GREY_CHROMA) hct.chroma else hct.chroma.coerceIn(AMBIENT_CHROMA_MIN, AMBIENT_CHROMA_MAX)
            Hct.from(hct.hue, chroma, if (dark) AMBIENT_TONE_DARK else AMBIENT_TONE_LIGHT).toInt()
        }
    }

    private const val AMBIENT_PARTS = 3
    private const val GREY_CHROMA = 6.0
    private const val AMBIENT_CHROMA_MIN = 30.0
    private const val AMBIENT_CHROMA_MAX = 70.0
    private const val AMBIENT_TONE_DARK = 45.0
    private const val AMBIENT_TONE_LIGHT = 72.0

    /**
     * The soft colours a playlist card takes from its picture's [seed], as the service's app tints
     * them: the card behind its words, and the two layers of the stack above the picture, the back
     * one lighter. With no colour worth using, the same tones in a quiet grey.
     */
    fun cardTints(seed: Int?, dark: Boolean): CardTints {
        val source = seed?.let(Hct::fromInt)
        val hue = source?.hue ?: 0.0
        fun at(tone: Double, chroma: Double) = Hct.from(hue, if (source == null) 0.0 else minOf(source.chroma, chroma), tone).toInt()
        return if (dark) {
            CardTints(card = at(12.0, 36.0), back = at(36.0, 10.0), front = at(26.0, 10.0))
        } else {
            CardTints(card = at(92.0, 20.0), back = at(74.0, 10.0), front = at(82.0, 10.0))
        }
    }

    private const val BLACK = 0xFF000000.toInt()
    private const val SCRIM = 0xD90A0A0B.toInt()
    private const val GOOD_DARK = 0xFF4CC38A.toInt()
    private const val GOOD_LIGHT = 0xFF1E8A57.toInt()
}

/** A playlist card's colours, as ARGB: the card under its words and the back and front layers of its stack. */
data class CardTints(val card: Int, val back: Int, val front: Int)
