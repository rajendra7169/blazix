package com.blazify.video.core.settings

import com.russhwolf.settings.Settings

/**
 * Settings kept where the platform keeps secrets, for the sign-in: the Keychain on the iPhone, values
 * sealed with a key the Android Keystore holds on Android. The ordinary settings are plain files any
 * backup or a rooted phone can read.
 */
internal expect fun secretSettings(): Settings

/**
 * Moves [key] from [plain] into [secret], once, so a value kept before secret storage existed carries
 * on. The plain copy goes only once the secret one reads back, so a failed write loses nothing.
 */
internal fun moveToSecret(plain: Settings, secret: Settings, key: String) {
    val old = plain.getStringOrNull(key) ?: return
    if (!secret.hasKey(key)) secret.putString(key, old)
    if (secret.getStringOrNull(key) != null) plain.remove(key)
}
