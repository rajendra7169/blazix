package com.blazify.video.core.settings

import com.russhwolf.settings.Settings

/** The desktop has no secret storage of its own here, so the ordinary settings. */
internal actual fun secretSettings(): Settings = Settings()
