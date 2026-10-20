package com.blazify.video.core.video

import com.blazify.video.core.browse.CaptionLine
import kotlin.math.roundToInt

/**
 * Auto speed, worked out from what is said rather than guessed: the words in the captions over the next
 * stretch of a video, against the time they take, give how fast the person talks, and the video plays
 * just fast enough to bring slow talk up to an easy listening pace. It never plays slower than normal,
 * and never faster than the limit asked for.
 */
object AutoSpeed {
    /** How far ahead the talking is measured. */
    const val WINDOW_MS = 30_000L

    /** An easy pace to listen at, about 200 words a minute. */
    const val WORDS_PER_SECOND = 3.3

    /** The fastest auto speed goes unless asked otherwise. */
    const val MAX = 2f

    /** The speed for the stretch from [positionMs] in a video with these caption [lines]; null when too little is said to tell. */
    fun speedAt(lines: List<CaptionLine>, positionMs: Long, max: Float = MAX): Float? {
        val rate = rateAt(lines, positionMs) ?: return null
        if (rate <= 0.0) return null
        val speed = (WORDS_PER_SECOND / rate).coerceIn(1.0, max.toDouble())
        return (speed / STEP).roundToInt() * 5 / 100f
    }

    /** How fast they talk from [positionMs], in words a second to one decimal, for the problem report; 0 when it can't tell. */
    fun wordsPerSecond(lines: List<CaptionLine>, positionMs: Long): Double =
        rateAt(lines, positionMs)?.let { (it * 10).roundToInt() / 10.0 } ?: 0.0

    /** Words a second over the stretch from [positionMs]; null when too little is said to tell. */
    private fun rateAt(lines: List<CaptionLine>, positionMs: Long): Double? {
        val ahead = lines.filter { it.startMs < positionMs + WINDOW_MS && it.startMs + it.durationMs > positionMs }
        if (ahead.size < MIN_LINES) return null
        val from = maxOf(positionMs, ahead.first().startMs)
        val to = minOf(positionMs + WINDOW_MS, ahead.maxOf { it.startMs + it.durationMs })
        val seconds = (to - from) / 1000.0
        if (seconds < MIN_SECONDS) return null
        return ahead.sumOf { wordsIn(it.text) } / seconds
    }

    /**
     * Words said in [text]: spaces between them, or for writing without spaces, about one for every two and
     * a half characters. Sounds in brackets, such as [Music], aren't talk.
     */
    internal fun wordsIn(text: String): Double {
        val said = text.replace(SOUNDS, " ")
        val spaced = said.split(Regex("\\s+")).count { word -> word.any { it.isLetterOrDigit() } }
        val letters = said.count { it.isLetterOrDigit() }
        return if (spaced <= 1 && letters > SPACELESS_LETTERS) letters / 2.5 else spaced.toDouble()
    }

    private val SOUNDS = Regex("\\[[^\\]]*]")
    private const val STEP = 0.05
    private const val MIN_LINES = 3
    private const val MIN_SECONDS = 8.0
    private const val SPACELESS_LETTERS = 8
}
