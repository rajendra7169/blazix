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
}

/** How the small player above the tabs looks. */
enum class MiniPlayerStyle { Floating, Bar, Pill }

/** How the seek bar under a video looks. */
enum class SeekBarStyle { Slim, Chapters, Wave }

/** The shape of the floating popup player. */
enum class PopupStyle { Card, Rounded, Circle }

/** The layout of the full player page. */
enum class PlayerStyle { Classic, Cinema, Minimal }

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
    val miniPlayer: MiniPlayerStyle = MiniPlayerStyle.Floating,
    val seekBar: SeekBarStyle = SeekBarStyle.Chapters,
    val popup: PopupStyle = PopupStyle.Card,
    val player: PlayerStyle = PlayerStyle.Classic,
    val cards: CardLayout = CardLayout.Large,
    val motion: MotionLevel = MotionLevel.Full,
) {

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
