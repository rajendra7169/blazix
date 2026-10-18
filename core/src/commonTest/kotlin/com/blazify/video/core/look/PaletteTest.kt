package com.blazify.video.core.look

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaletteTest {

    /** Contrast as accessibility guidelines measure it, 1 to 21. */
    private fun contrast(a: Int, b: Int): Double {
        fun channel(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        fun luminance(argb: Int) =
            0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
        val (la, lb) = luminance(a) to luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private val seeds = Accent.entries.map { it.argb } + listOf(
        0xFF2B3A55.toInt(), // a dark blue picture
        0xFF808080.toInt(), // pure grey
        0xFFFFFF00.toInt(), // the brightest yellow
    )

    private fun everyPalette() = seeds.flatMap { seed ->
        listOf(
            Palettes.build(seed, dark = true),
            Palettes.build(seed, dark = true, pureBlack = true),
            Palettes.build(seed, dark = false),
        )
    }

    @Test
    fun textIsReadableWhateverTheSeed() {
        for (p in everyPalette()) {
            assertTrue(contrast(p.text, p.ground) >= 7.0, "text on ground: ${contrast(p.text, p.ground)}")
            assertTrue(contrast(p.text, p.surface) >= 7.0, "text on surface")
            assertTrue(contrast(p.muted, p.ground) >= 4.5, "muted on ground: ${contrast(p.muted, p.ground)}")
            assertTrue(contrast(p.muted, p.surface) >= 4.5, "muted on surface: ${contrast(p.muted, p.surface)}")
        }
    }

    @Test
    fun theAccentCarriesTextAndStandsOut() {
        for (p in everyPalette()) {
            assertTrue(contrast(p.onAccent, p.accent) >= 4.5, "on accent: ${contrast(p.onAccent, p.accent)}")
            assertTrue(contrast(p.accent, p.ground) >= 3.0, "accent on ground: ${contrast(p.accent, p.ground)}")
        }
    }

    @Test
    fun pureBlackIsBlack() {
        val p = Palettes.build(Accent.Ember.argb, dark = true, pureBlack = true)
        assertEquals(0xFF000000.toInt(), p.ground)
        assertEquals(0xFF000000.toInt(), p.bar)
    }

    @Test
    fun theModeFollowsTheChoiceOrTheSystem() {
        assertTrue(Appearance(mode = ThemeMode.System).palette(systemIsDark = true).isDark)
        assertTrue(!Appearance(mode = ThemeMode.System).palette(systemIsDark = false).isDark)
        assertTrue(!Appearance(mode = ThemeMode.Light).palette(systemIsDark = true).isDark)
        assertTrue(Appearance(mode = ThemeMode.Dark).palette(systemIsDark = false).isDark)
    }

    @Test
    fun theSeedComesFromTheChosenSource() {
        val blue = 0xFF1E5BD8.toInt()
        val fromArtwork = Appearance(colorSource = ColorSource.Artwork).palette(true, artworkSeed = blue)
        val withoutArtwork = Appearance(colorSource = ColorSource.Artwork).palette(true, artworkSeed = null)
        val fixed = Appearance(colorSource = ColorSource.Accent).palette(true, artworkSeed = blue)
        assertEquals(Palettes.build(blue, dark = true).accent, fromArtwork.accent)
        assertEquals(Palettes.build(Accent.Ember.argb, dark = true).accent, withoutArtwork.accent, "the accent stands in")
        assertEquals(Palettes.build(Accent.Ember.argb, dark = true).accent, fixed.accent)
    }

    @Test
    fun aPicturesStrongestColourBecomesTheSeed() {
        val red = 0xFFD62828.toInt()
        val grey = 0xFF8A8A8A.toInt()
        val pixels = IntArray(4000) { if (it % 4 == 0) grey else red }
        val seed = assertNotNull(Palettes.seedFrom(pixels))
        assertEquals(red, seed)
        assertNull(Palettes.seedFrom(IntArray(4000) { grey }), "a grey picture has no colour worth using")
        assertNull(Palettes.seedFrom(IntArray(0)))
    }
}
