package com.blazify.video.core.settings

import com.russhwolf.settings.Settings

/** Where the app's stores keep what they save: the platform's usual place, unless that can't hold enough. */
internal expect fun appSettings(): Settings
