package com.blazify.video.core.browse

import com.blazify.video.core.settings.PreferencesStore
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OriginalTitlesTest {

    @Test
    fun aTitleIsKeptOnlyWhenTheShownOneDiffers() {
        val learnt = withOriginal(emptyMap(), "a", "Hecho a mano", "Made by hand", most = 10)
        assertEquals(mapOf("a" to "Hecho a mano"), learnt)
        assertEquals(learnt, withOriginal(learnt, "b", "Same words", "Same words ", most = 10))
        // The two turn out the same after all: the one kept goes.
        assertEquals(emptyMap(), withOriginal(learnt, "a", "Made by hand", "Made by hand", most = 10))
        assertEquals(learnt, withOriginal(learnt, "c", "", "Anything", most = 10))
    }

    @Test
    fun theNewestAreKept() {
        var known = emptyMap<String, String>()
        (1..5).forEach { known = withOriginal(known, "v$it", "Original $it", "Shown $it", most = 3) }
        assertEquals(listOf("v3", "v4", "v5"), known.keys.toList())
    }

    @Test
    fun bothSidesAreNeededInEitherOrder() = runTest {
        val settings = MapSettings()
        val titles = OriginalTitles(settings)
        titles.heardFromPage("a", "Made by hand")
        assertNull(titles.of("a"))
        titles.heardFromPlayer("a", "Hecho a mano")
        assertEquals("Hecho a mano", titles.of("a"))
        titles.heardFromPlayer("b", "Fait main")
        titles.heardFromPage("b", "Handmade")
        assertEquals("Fait main", titles.of("b"))
        // Kept across restarts.
        assertEquals("Hecho a mano", OriginalTitles(settings).of("a"))
        titles.clear()
        assertNull(OriginalTitles(settings).of("a"))
    }

    @Test
    fun inIncognitoTheyStayOnlyUntilTheAppCloses() = runTest {
        val settings = MapSettings()
        val preferences = PreferencesStore(MapSettings())
        preferences.update { it.copy(incognito = true) }
        val titles = OriginalTitles(settings)
        titles.follow(preferences)
        titles.heardFromPlayer("a", "Hecho a mano")
        titles.heardFromPage("a", "Made by hand")
        assertEquals("Hecho a mano", titles.of("a"))
        assertNull(OriginalTitles(settings).of("a"))
    }
}
