package com.blazify.video.core.look

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CaptionsTest {

    @Test
    fun theStandardLookIsWhiteWordsOnADarkBox() {
        val style = Appearance().captionStyle
        assertEquals(CaptionLook.Box.preset, style)
        assertEquals(1f, style.textAlpha)
        assertEquals(0xBF000000.toInt(), style.backgroundArgb, "black, three quarters solid")
        assertTrue(style.hasBox)
        assertEquals(CaptionEdge.Plain, style.edge)
    }

    @Test
    fun looksSavedBeforeTheOwnChoicesReadAsTheSameLook() {
        // Only the look itself was kept then: the choices added later read as their defaults.
        fun saved(look: String) = AppearanceStore(MapSettings("appearance" to """{"captionLook":"$look","captionSize":"Large"}""")).current
        val shadow = saved("Shadow")
        assertEquals(CaptionLook.Shadow, shadow.captionLook)
        assertEquals(CaptionSize.Large, shadow.captionSize)
        assertFalse(shadow.captionStyle.hasBox, "the shadow look has no box")
        assertEquals(CaptionEdge.Shadow, shadow.captionStyle.edge)
        assertEquals(CaptionColor.Yellow, saved("Yellow").captionStyle.color)
        assertEquals(CaptionLook.Box.preset, saved("Box").captionStyle)
    }

    @Test
    fun aPresetSetsEveryRowToItsOwn() {
        val yellow = Appearance(captionFont = CaptionFont.Serif, captionLook = CaptionLook.Custom).withCaptionLook(CaptionLook.Yellow)
        assertEquals(CaptionLook.Yellow, yellow.captionLook)
        assertEquals(CaptionFont.Sans, yellow.captionFont, "the rows below show the preset's letters")
        assertEquals(CaptionColor.Yellow, yellow.captionColor)
        assertEquals(CaptionOpacity.Strong, yellow.captionBackgroundOpacity)
        val shadow = yellow.withCaptionLook(CaptionLook.Shadow)
        assertEquals(CaptionOpacity.Clear, shadow.captionBackgroundOpacity)
        assertEquals(CaptionEdge.Shadow, shadow.captionEdge)
        assertEquals(CaptionColor.White, shadow.captionColor)
    }

    @Test
    fun changingARowMakesTheLookCustomUntilItIsAPresetAgain() {
        val start = Appearance().withCaptionLook(CaptionLook.Yellow)
        val serif = start.withCaptionStyle(start.captionStyle.copy(font = CaptionFont.Serif))
        assertEquals(CaptionLook.Custom, serif.captionLook)
        assertEquals(CaptionFont.Serif, serif.captionStyle.font)
        assertEquals(CaptionColor.Yellow, serif.captionStyle.color, "the rest stays as the preset had it")
        val back = serif.withCaptionStyle(serif.captionStyle.copy(font = CaptionFont.Sans))
        assertEquals(CaptionLook.Yellow, back.captionLook, "exactly a preset's choices are that preset")
    }

    @Test
    fun customKeepsTheCaptionsAsTheyLookNow() {
        val shadow = AppearanceStore(MapSettings("appearance" to """{"captionLook":"Shadow"}""")).current
        val custom = shadow.withCaptionLook(CaptionLook.Custom)
        assertEquals(CaptionLook.Custom, custom.captionLook)
        assertEquals(shadow.captionStyle, custom.captionStyle)
    }

    @Test
    fun theCustomChoicesAreKeptForTheNextStart() {
        val storage = MapSettings()
        AppearanceStore(storage).update { it.withCaptionStyle(CaptionStyle(font = CaptionFont.Mono, color = CaptionColor.Cyan, edge = CaptionEdge.Outline)) }
        val reopened = AppearanceStore(storage).current
        assertEquals(CaptionLook.Custom, reopened.captionLook)
        assertEquals(CaptionStyle(font = CaptionFont.Mono, color = CaptionColor.Cyan, edge = CaptionEdge.Outline), reopened.captionStyle)
    }

    @Test
    fun opacityShowsInTheColoursDrawn() {
        val style = CaptionStyle(color = CaptionColor.Red, opacity = CaptionOpacity.Half, background = CaptionColor.White, backgroundOpacity = CaptionOpacity.Faint)
        assertEquals(0.5f, style.textAlpha)
        assertEquals(0x40FFFFFF, style.backgroundArgb)
        assertFalse(CaptionStyle(backgroundOpacity = CaptionOpacity.Clear).hasBox)
        assertEquals(0xFF000000.toInt(), CaptionStyle(background = CaptionColor.Black, backgroundOpacity = CaptionOpacity.Solid).backgroundArgb)
    }

    @Test
    fun edgesShowAroundDarkWordsToo() {
        assertEquals(0xFF000000.toInt(), CaptionStyle(color = CaptionColor.White).edgeArgb)
        assertEquals(0xFFFFFFFF.toInt(), CaptionStyle(color = CaptionColor.Black).edgeArgb, "black words get a light edge")
        assertEquals(0xFFFFFFFF.toInt(), CaptionStyle(color = CaptionColor.Blue).edgeArgb)
        assertEquals(0xFF000000.toInt(), CaptionStyle(color = CaptionColor.Red).edgeArgb)
        assertEquals(0xFFFFFFFF.toInt(), CaptionStyle(color = CaptionColor.Yellow).highlightArgb, "the lit side is the other one")
        assertEquals(0.25f, CaptionStyle(opacity = CaptionOpacity.Faint).textAlpha)
    }

    @Test
    fun smallCapitalsDrawSmallLettersAsSmallerCapitals() {
        val runs = CaptionStyle(font = CaptionFont.SmallCaps).runs("Hello, NASA 2 you")
        assertEquals(
            listOf(CaptionRun("H", 1f), CaptionRun("ELLO", 0.8f), CaptionRun(", NASA 2 ", 1f), CaptionRun("YOU", 0.8f)),
            runs,
        )
        assertEquals(listOf(CaptionRun("Hello", 1f)), CaptionStyle(font = CaptionFont.Serif).runs("Hello"))
        assertEquals(listOf(CaptionRun("", 1f)), CaptionStyle().runs(""))
        assertNull(CaptionLook.Custom.preset)
    }
}
