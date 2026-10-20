package com.blazify.video.core.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SecretSettingsTest {

    @Test
    fun aSignInKeptBeforeMovesToTheSecretStoreOnce() {
        val plain = MapSettings("account" to "kept before")
        val secret = MapSettings()
        moveToSecret(plain, secret, "account")
        assertEquals("kept before", secret.getStringOrNull("account"))
        assertFalse(plain.hasKey("account"), "the plain copy is gone once the secret one reads back")
    }

    @Test
    fun aSecretAlreadyThereIsNotOverwritten() {
        val plain = MapSettings("account" to "older")
        val secret = MapSettings("account" to "newer")
        moveToSecret(plain, secret, "account")
        assertEquals("newer", secret.getStringOrNull("account"))
        assertNull(plain.getStringOrNull("account"))
    }

    @Test
    fun nothingKeptBeforeLeavesTheSecretStoreAlone() {
        val secret = MapSettings()
        moveToSecret(MapSettings(), secret, "account")
        assertFalse(secret.hasKey("account"))
    }
}
