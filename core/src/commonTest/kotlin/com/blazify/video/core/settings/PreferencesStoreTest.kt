package com.blazify.video.core.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferencesStoreTest {

    @Test
    fun startsWithTheDefaultsAndKeepsChanges() {
        val settings = MapSettings()
        val store = PreferencesStore(settings)
        assertEquals(Preferences(), store.current)
        assertEquals(LeaveAction.Popup, store.current.onLeave, "the popup player is the default when leaving the app")

        store.update { it.copy(shortsInFeeds = false, qualityOnMobile = Quality.P480, onLeave = LeaveAction.PictureInPicture) }
        val again = PreferencesStore(settings).current
        assertEquals(false, again.shortsInFeeds)
        assertEquals(Quality.P480, again.qualityOnMobile)
        assertEquals(LeaveAction.PictureInPicture, again.onLeave)
    }

    @Test
    fun watchersHearEveryChangeUntilTheyStop() {
        val store = PreferencesStore(MapSettings())
        val heard = mutableListOf<Boolean>()
        val handle = store.watch { heard += it.autoplay }
        store.update { it.copy(autoplay = false) }
        store.update { it.copy(autoplay = false) }
        handle.close()
        store.update { it.copy(autoplay = true) }
        assertEquals(listOf(true, false), heard, "no repeat for a change that changes nothing, and nothing after closing")
    }

    @Test
    fun anOldOrDamagedValueStillReads() {
        assertEquals(Preferences(), PreferencesStore(MapSettings("preferences" to "{broken")).current)
        assertEquals(false, PreferencesStore(MapSettings("preferences" to """{"autoplay":false,"someday":1}""")).current.autoplay)
    }
}
