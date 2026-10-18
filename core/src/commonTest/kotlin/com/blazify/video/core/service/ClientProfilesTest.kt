package com.blazify.video.core.service

import com.blazify.video.core.net.EngineJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class ClientProfilesTest {

    private val defaults = ClientProfiles.defaults

    @Test
    fun everyDefaultDoorHasItsOwnKey() {
        val keys = defaults.profiles.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun aTableSurvivesTheRoundTrip() {
        val text = EngineJson.encodeToString(ClientProfileTable.serializer(), defaults)
        assertEquals(defaults, ClientProfiles.decode(text))
    }

    @Test
    fun aTableWithNewFieldsStillReads() {
        val text = """
            {"version":7,"somethingNew":true,"profiles":[
              {"key":"vr","clientName":"ANDROID_VR","clientVersion":"9.9","clientNameId":28,
               "userAgent":"agent","alsoNew":1}
            ]}
        """
        val table = assertNotNull(ClientProfiles.decode(text))
        assertEquals("9.9", table.profiles.single().clientVersion)
    }

    @Test
    fun aBrokenTableIsRefused() {
        assertNull(ClientProfiles.decode("not json"))
        assertNull(ClientProfiles.decode("""{"version":2,"profiles":[]}"""))
        val twice = """{"key":"a","clientName":"X","clientVersion":"1","clientNameId":1,"userAgent":"u"}"""
        assertNull(ClientProfiles.decode("""{"version":2,"profiles":[$twice,$twice]}"""))
    }

    @Test
    fun anOlderTableNeverReplacesANewerOne() {
        val older = defaults.copy(version = defaults.version - 1)
        val newer = defaults.copy(version = defaults.version + 1)
        assertSame(defaults, ClientProfiles.newer(defaults, older))
        assertSame(defaults, ClientProfiles.newer(defaults, null))
        assertSame(newer, ClientProfiles.newer(defaults, newer))
    }
}
