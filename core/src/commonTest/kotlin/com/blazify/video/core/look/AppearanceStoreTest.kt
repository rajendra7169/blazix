package com.blazify.video.core.look

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class AppearanceStoreTest {

    @Test
    fun startsWithTheDefaults() {
        assertEquals(Appearance(), AppearanceStore(MapSettings()).current)
    }

    @Test
    fun aChangeIsKeptForTheNextStart() {
        val storage = MapSettings()
        AppearanceStore(storage).update { it.copy(mode = ThemeMode.Light, pureBlack = true, miniPlayer = MiniPlayerStyle.Pill) }
        val reopened = AppearanceStore(storage).current
        assertEquals(ThemeMode.Light, reopened.mode)
        assertEquals(true, reopened.pureBlack)
        assertEquals(MiniPlayerStyle.Pill, reopened.miniPlayer)
    }

    @Test
    fun watchersHearTheCurrentChoicesAndEveryChangeUntilTheyStop() {
        val store = AppearanceStore(MapSettings())
        val heard = mutableListOf<ThemeMode>()
        val handle = store.watch { heard += it.mode }
        store.update { it.copy(mode = ThemeMode.Dark) }
        store.update { it.copy(mode = ThemeMode.Dark) }
        handle.close()
        store.update { it.copy(mode = ThemeMode.Light) }
        assertEquals(listOf(ThemeMode.System, ThemeMode.Dark), heard, "no repeat for an unchanged value, nothing after closing")
    }

    @Test
    fun anUnreadableValueFallsBackToTheDefaults() {
        val storage = MapSettings("appearance" to "not json")
        assertEquals(Appearance(), AppearanceStore(storage).current)
    }

    @Test
    fun aValueWithChoicesThisVersionDoesNotKnowStillReads() {
        val storage = MapSettings("appearance" to """{"mode":"Dark","somethingNewer":42}""")
        assertEquals(ThemeMode.Dark, AppearanceStore(storage).current.mode)
    }
}
