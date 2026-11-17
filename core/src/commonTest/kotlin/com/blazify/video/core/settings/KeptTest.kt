package com.blazify.video.core.settings

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals

class KeptTest {

    private fun numbers(settings: MapSettings) = Kept(settings, "numbers", ListSerializer(Int.serializer())) { emptyList() }

    @Test
    fun changesMadeAtOnceFromManyThreadsAreAllKept() = runTest {
        withContext(Dispatchers.Default) {
            val settings = MapSettings()
            val kept = numbers(settings)
            var lastTold: List<Int>? = null
            kept.watch { lastTold = it }
            coroutineScope { repeat(500) { n -> launch { kept.change { it + n } } } }

            assertEquals((0 until 500).toSet(), kept.value.toSet(), "none lost to another change made at the same moment")
            assertEquals(500, kept.value.size)
            assertEquals(kept.value, lastTold, "the watchers were told the newest last")
            assertEquals(kept.value, numbers(settings).value, "and the newest was saved")
        }
    }

    @Test
    fun aWatcherThatChangesTheValueIsHeardAfterItReturns() {
        val kept = numbers(MapSettings())
        val heard = mutableListOf<List<Int>>()
        kept.watch { value ->
            heard += value
            if (value == listOf(1)) kept.change { it + 2 }
        }
        kept.change { it + 1 }
        assertEquals(listOf(emptyList(), listOf(1), listOf(1, 2)), heard)
        assertEquals(listOf(1, 2), kept.value)
    }
}
