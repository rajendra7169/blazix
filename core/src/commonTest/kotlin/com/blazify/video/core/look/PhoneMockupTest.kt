package com.blazify.video.core.look

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhoneMockupTest {

    /** The room the page keeps under the phone for the words over it and the section tabs. */
    private val tabs = 120f

    /** The same, with the first choices of a section as well. */
    private val choices = 236f

    private fun near(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.01f, "expected $expected, was $actual")

    @Test
    fun aUsualPhoneShowsTheWholePhoneTheTabsAndTheFirstChoices() {
        // A 411 by 914 phone: the page inside its margins, under the header and above the tabs.
        val phone = phoneMockupFor(371f, 734f)
        assertFalse(phone.beside)
        assertTrue(phone.bodyHeight + choices <= 734f)
        assertTrue(phone.outerWidth <= 371f * 0.62f + 0.01f)
        assertTrue(phone.screenWidth >= 190f, "a usual phone draws a good-sized preview, was ${phone.screenWidth}")
    }

    @Test
    fun aShortPhoneKeepsAComfortableSizeAndStillShowsTheTabs() {
        val phone = phoneMockupFor(320f, 472f)
        assertFalse(phone.beside)
        near(150f, phone.screenWidth)
        assertTrue(phone.bodyHeight + tabs <= 472f)
    }

    @Test
    fun aTinyScreenNeverOverflows() {
        val phone = phoneMockupFor(234f, 300f)
        assertTrue(phone.bodyHeight + tabs <= 300f + 0.01f, "the phone and the tabs fit, was ${phone.bodyHeight}")
        assertTrue(phone.outerWidth <= 234f)
    }

    @Test
    fun theNarrowestPageStillGetsAPhoneThatFitsAcross() {
        val phone = phoneMockupFor(60f, 2000f)
        assertTrue(phone.outerWidth <= 60f + 0.01f)
    }

    @Test
    fun anUprightTabletGetsALargePhoneButNotAGiantOne() {
        val phone = phoneMockupFor(760f, 1100f)
        assertFalse(phone.beside)
        near(300f, phone.screenWidth)
    }

    @Test
    fun aPhoneOnItsSideStandsThePreviewBesideTheChoicesAsTallAsItCan() {
        val phone = phoneMockupFor(874f, 255f)
        assertTrue(phone.beside)
        assertTrue(phone.bodyHeight <= 255f - 32f + 0.01f)
        // Above the choices, it would have had to shrink to almost nothing.
        assertTrue(phone.bodyHeight >= 255f - 32f - 0.5f)
        assertTrue(phone.screenWidth > 95f)
    }

    @Test
    fun aTabletOnItsSideIsNotTiny() {
        val phone = phoneMockupFor(1240f, 700f)
        assertTrue(phone.beside)
        assertTrue(phone.screenWidth >= 250f)
        assertTrue(phone.bodyHeight <= 700f)
    }

    @Test
    fun aWiderPageNeverDrawsASmallerPhone() {
        var before = 0f
        for (width in 200..559 step 7) {
            val phone = phoneMockupFor(width.toFloat(), 800f)
            assertTrue(phone.screenWidth >= before, "at $width the phone shrank from $before to ${phone.screenWidth}")
            before = phone.screenWidth
        }
    }

    @Test
    fun aTallerPageNeverDrawsASmallerPhone() {
        var before = 0f
        for (height in 200..1400 step 9) {
            val phone = phoneMockupFor(371f, height.toFloat())
            assertTrue(phone.screenWidth >= before, "at $height the phone shrank from $before to ${phone.screenWidth}")
            before = phone.screenWidth
        }
    }

    @Test
    fun thePhoneHasAModernShapeAndAnEvenBezel() {
        val phone = phoneMockupFor(371f, 734f)
        near(19.5f / 9f, phone.screenHeight / phone.screenWidth)
        near(19.5f / 9f, phone.canvasHeight / phone.canvasWidth)
        near((phone.bodyWidth - phone.screenWidth) / 2, (phone.bodyHeight - phone.screenHeight) / 2)
        assertTrue(phone.bodyCorner > phone.screenCorner)
        assertTrue(phone.rim < phone.bezel)
        val shape = phone.bodyHeight / phone.bodyWidth
        assertTrue(shape > 2f && shape < 2.2f, "a body as tall for its width as a modern phone's, was $shape")
    }

    @Test
    fun theAppInsideIsScaledToFillTheScreen() {
        val phone = phoneMockupFor(371f, 734f)
        assertEquals(360f, phone.canvasWidth)
        near(phone.screenWidth, phone.canvasWidth * phone.scale)
        near(phone.screenHeight, phone.canvasHeight * phone.scale)
    }
}
