@file:OptIn(ExperimentalSettingsImplementation::class, ExperimentalForeignApi::class)

package com.blazify.video.core.settings

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.Settings
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.CFBridgingRetain
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlock
import platform.Security.kSecAttrService

/**
 * The Keychain, readable once the phone has been unlocked after starting, so work the system wakes the
 * app for while it is locked still finds the sign-in.
 */
internal actual fun secretSettings(): Settings = KeychainSettings(
    kSecAttrService to CFBridgingRetain("com.blazify.video.secrets"),
    kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlock,
)
