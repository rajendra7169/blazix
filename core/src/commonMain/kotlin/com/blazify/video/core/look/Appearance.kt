package com.blazify.video.core.look

import kotlinx.serialization.Serializable

// Everything a person can change about how Blazix looks and moves. It lives in
// the shared engine so Android, iPhone and desktop read the same choices and
// build the same colours from them.

enum class ThemeMode { System, Light, Dark }

/** Where the accent colour comes from. */
enum class ColorSource {
    /** The accent chosen below. */
    Accent,

    /** The picture of whatever is playing, so the app takes on each video's colour. */
    Artwork,

    /** The phone's wallpaper colours, where the system offers them. */
    Wallpaper,
}

/** The fixed accents to choose from, as ARGB colours. */
enum class Accent(val argb: Int) {
    Ember(0xFFFF8A3D.toInt()),
    Amber(0xFFFFB020.toInt()),
    Sky(0xFF7C9CFF.toInt()),
    Mint(0xFF3DD6B0.toInt()),
    Rose(0xFFFF6B8B.toInt()),
    Violet(0xFFB28CFF.toInt()),
    Blaze(0xFFFFA726.toInt()),
    Red(0xFFFF5A52.toInt()),
    Teal(0xFF26C6DA.toInt()),
    Lime(0xFFA8E05F.toInt()),
    Blue(0xFF4F8BFF.toInt()),
    Pink(0xFFFF7AC6.toInt()),
}

/**
 * How the seek bar under a video looks: a thin line, the standard bar with its
 * chapter gaps, a wave while it plays, a thick rounded bar, or a bar with its dot always showing.
 */
enum class SeekBarStyle { Slim, Chapters, Wave, Bold, Dot }

/**
 * The shape of the popup player that floats over other apps: a card with
 * small corners, a softer rounded one, or a circle with the video filling it.
 */
enum class PopupStyle { Card, Rounded, Circle }

/**
 * How the controls over a video are laid out: big round buttons in the middle,
 * one row along the bottom as on a cinema screen, or only play and the bar.
 */
enum class PlayerStyle { Classic, Cinema, Minimal }

/** How big the words are everywhere, as a share of the standard size. */
enum class TextScale(val factor: Float) { Small(0.9f), Standard(1f), Large(1.12f), Largest(1.25f) }

/** Which tabs in the bottom bar show their name under the icon. */
enum class TabLabels { Always, Selected, Never }

/** How big captions are, as a share of the standard size. */
enum class CaptionSize(val factor: Float) { Small(0.85f), Standard(1f), Large(1.25f), Largest(1.5f) }

/**
 * How captions are drawn: white words on a dark box, white words with a shadow
 * and no box, or yellow words on a dark box, the easiest of all to read; or
 * Custom, the person's own letters, colours and edges.
 */
enum class CaptionLook {
    Box,
    Shadow,
    Yellow,
    Custom,
    ;

    /** Every caption choice this look sets, or null for Custom, which keeps the person's own. */
    val preset: CaptionStyle?
        get() = when (this) {
            Box -> CaptionStyle()
            Shadow -> CaptionStyle(backgroundOpacity = CaptionOpacity.Clear, edge = CaptionEdge.Shadow)
            Yellow -> CaptionStyle(color = CaptionColor.Yellow)
            Custom -> null
        }
}

/** How lists of videos are laid out. */
enum class CardLayout { Large, List, Grid }

/** How much things move. Reduced keeps fades, Off keeps nothing moving. */
enum class MotionLevel { Full, Reduced, Off }

@Serializable
data class Appearance(
    val mode: ThemeMode = ThemeMode.System,
    val pureBlack: Boolean = false,
    val colorSource: ColorSource = ColorSource.Artwork,
    val accent: Accent = Accent.Ember,
    val seekBar: SeekBarStyle = SeekBarStyle.Chapters,
    val popup: PopupStyle = PopupStyle.Card,
    val player: PlayerStyle = PlayerStyle.Classic,
    val cards: CardLayout = CardLayout.Large,
    val motion: MotionLevel = MotionLevel.Full,
    val text: TextScale = TextScale.Standard,
    val tabLabels: TabLabels = TabLabels.Always,
    val captionSize: CaptionSize = CaptionSize.Standard,
    val captionLook: CaptionLook = CaptionLook.Box,
    /** The tabs taken out of the bottom bar, by name, such as "Shorts"; Home and the Library always stay. */
    val hiddenTabs: List<String> = emptyList(),
    /**
     * The video's colours glow softly around it on the watch page, as light from a screen would. Off until chosen:
     * the plain page, as on the service's own site, is what most people expect.
     */
    val ambient: Boolean = false,
    /** How many columns the Grid layout has; 0 picks by the screen's width. */
    val gridColumns: Int = 0,
    /** The bottom bar's tabs in the person's order, by name; empty keeps the standard order, and tabs left out come after. */
    val tabOrder: List<String> = emptyList(),
    /** The letters of the person's own caption look; the presets set this and the five after it. */
    val captionFont: CaptionFont = CaptionFont.Sans,
    val captionColor: CaptionColor = CaptionColor.White,
    val captionOpacity: CaptionOpacity = CaptionOpacity.Solid,
    val captionBackground: CaptionColor = CaptionColor.Black,
    val captionBackgroundOpacity: CaptionOpacity = CaptionOpacity.Strong,
    val captionEdge: CaptionEdge = CaptionEdge.Plain,
) {

    /**
     * How captions are drawn now: the chosen look's own style, or for Custom the person's own choices. A look
     * saved before captions had their own choices reads as the very look it was.
     */
    val captionStyle: CaptionStyle
        get() = captionLook.preset
            ?: CaptionStyle(captionFont, captionColor, captionOpacity, captionBackground, captionBackgroundOpacity, captionEdge)

    /**
     * These choices with captions in [look]: a preset sets every caption choice to its own, so the rows below
     * show it; Custom keeps the captions as they look now, to change from there.
     */
    fun withCaptionLook(look: CaptionLook): Appearance = keeping(look.preset ?: captionStyle).copy(captionLook = look)

    /**
     * These choices with captions drawn in [style], as changing one of the rows does: the preset it is, should
     * it be exactly one, otherwise Custom.
     */
    fun withCaptionStyle(style: CaptionStyle): Appearance =
        keeping(style).copy(captionLook = CaptionLook.entries.firstOrNull { it.preset == style } ?: CaptionLook.Custom)

    private fun keeping(style: CaptionStyle) = copy(
        captionFont = style.font,
        captionColor = style.color,
        captionOpacity = style.opacity,
        captionBackground = style.background,
        captionBackgroundOpacity = style.backgroundOpacity,
        captionEdge = style.edge,
    )

    /**
     * The tabs named in [all], in the person's order: those they placed first, as placed, then
     * any they never placed, such as a tab newer than their choice, in the standard order.
     */
    fun tabsInOrder(all: List<String>): List<String> = tabOrder.filter { it in all }.distinct() + all.filter { it !in tabOrder }

    companion object {
        /** Every choice at its default, for platforms that cannot use Kotlin's default arguments. */
        val standard = Appearance()
    }

    fun isDark(systemIsDark: Boolean): Boolean = when (mode) {
        ThemeMode.System -> systemIsDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    /**
     * The colours to draw with right now. [artworkSeed] is the colour picked
     * from what is playing, [wallpaperSeed] the system's, either null when
     * there is none; the chosen accent stands in for a missing one.
     */
    fun palette(systemIsDark: Boolean, artworkSeed: Int? = null, wallpaperSeed: Int? = null): Palette {
        val seed = when (colorSource) {
            ColorSource.Accent -> accent.argb
            ColorSource.Artwork -> artworkSeed ?: accent.argb
            ColorSource.Wallpaper -> wallpaperSeed ?: accent.argb
        }
        return Palettes.build(seed, dark = isDark(systemIsDark), pureBlack = pureBlack)
    }
}
