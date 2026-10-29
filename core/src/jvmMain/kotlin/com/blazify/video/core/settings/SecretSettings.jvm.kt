package com.blazify.video.core.settings

import com.russhwolf.settings.Settings

/**
 * The desktop has no secret storage of its own here, so a file of its own that only this person can read. It
 * must not be the same store as the rest: moving the sign-in over from that would otherwise remove it again.
 */
internal actual fun secretSettings(): Settings = SettingsFiles.secret
