package com.blazify.video.core.look

// How captions are drawn over a video, worked out once here so Android, iPhone and
// desktop draw the same letters, colours, box and edges from the same choices.

/** The letters captions are drawn in. */
enum class CaptionFont {
    /** The app's own letters. */
    Sans,
    Serif,

    /** Every letter as wide as the next, as on a typewriter. */
    Mono,

    /** Light, handwritten-looking letters. */
    Casual,

    /** Capitals throughout, the small letters as smaller capitals. */
    SmallCaps,
}

/** The colours caption words and their box can take, as ARGB. */
enum class CaptionColor(val argb: Int) {
    White(0xFFFFFFFF.toInt()),
    Yellow(0xFFFFE14D.toInt()),
    Green(0xFF00FF00.toInt()),
    Cyan(0xFF00FFFF.toInt()),
    Blue(0xFF0000FF.toInt()),
    Magenta(0xFFFF00FF.toInt()),
    Red(0xFFFF0000.toInt()),
    Black(0xFF000000.toInt()),
}

/** How see-through caption words or their box are, from not there at all to solid. */
enum class CaptionOpacity(val percent: Int) { Clear(0), Faint(25), Half(50), Strong(75), Solid(100) }

/** How the edges of the letters stand out from the picture. */
enum class CaptionEdge {
    Plain,

    /** A thin dark line around every letter. */
    Outline,

    /** A soft shadow under the letters. */
    Shadow,

    /** Lit from above, so the letters stand up from the picture. */
    Raised,

    /** Lit from below, so the letters look pressed into the picture. */
    Depressed,
}

/** A stretch of caption words drawn at [scale] times the caption size: small capitals are drawn this way. */
data class CaptionRun(val text: String, val scale: Float)

/** Everything about how a caption is drawn, but its size. */
data class CaptionStyle(
    val font: CaptionFont = CaptionFont.Sans,
    val color: CaptionColor = CaptionColor.White,
    val opacity: CaptionOpacity = CaptionOpacity.Solid,
    val background: CaptionColor = CaptionColor.Black,
    val backgroundOpacity: CaptionOpacity = CaptionOpacity.Strong,
    val edge: CaptionEdge = CaptionEdge.Plain,
) {
    /**
     * How solid the words are, from 0 to 1. The words are drawn in their colour with their edge, and the two
     * together then as see-through as this, so a faint word never shows its edge through itself.
     */
    val textAlpha: Float get() = opacity.percent / 100f

    /** The box's colour behind the words, as see-through as chosen, as ARGB. */
    val backgroundArgb: Int get() = withOpacity(background.argb, backgroundOpacity.percent)

    /** Whether there is a box behind the words at all. */
    val hasBox: Boolean get() = backgroundOpacity != CaptionOpacity.Clear

    /** The colour of the letters' outline or shadow: black, or white around words too dark for a black edge to show. */
    val edgeArgb: Int get() = if (isDark(color.argb)) LIGHT else DARK

    /** The colour of the lit side of raised or pressed-in letters: the other one of black and white from the edge's. */
    val highlightArgb: Int get() = if (isDark(color.argb)) DARK else LIGHT

    /**
     * [text] in stretches to draw: all of it at the caption size, or, in small capitals, its capitals at the
     * caption size and its small letters as capitals a little smaller.
     */
    fun runs(text: String): List<CaptionRun> {
        if (font != CaptionFont.SmallCaps) return listOf(CaptionRun(text, 1f))
        val runs = mutableListOf<CaptionRun>()
        val stretch = StringBuilder()
        var small = false
        for (letter in text) {
            val lowered = letter.isLowerCase()
            if (lowered != small && stretch.isNotEmpty()) {
                runs += CaptionRun(stretch.toString(), if (small) SMALL_CAPITALS else 1f)
                stretch.clear()
            }
            small = lowered
            stretch.append(if (lowered) letter.uppercase() else letter.toString())
        }
        if (stretch.isNotEmpty()) runs += CaptionRun(stretch.toString(), if (small) SMALL_CAPITALS else 1f)
        return runs
    }

    private companion object {
        const val SMALL_CAPITALS = 0.8f
        const val DARK = 0xFF000000.toInt()
        const val LIGHT = 0xFFFFFFFF.toInt()

        fun withOpacity(argb: Int, percent: Int): Int = (argb and 0x00FFFFFF) or (((percent * 255 + 50) / 100) shl 24)

        /** Dark enough that a black edge wouldn't show around it, as black and blue are. */
        fun isDark(argb: Int): Boolean {
            val red = (argb shr 16) and 0xFF
            val green = (argb shr 8) and 0xFF
            val blue = argb and 0xFF
            return red * 299 + green * 587 + blue * 114 < 60_000
        }
    }
}
