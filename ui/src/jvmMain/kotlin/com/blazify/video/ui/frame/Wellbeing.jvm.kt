package com.blazify.video.ui.frame

import java.time.LocalDate

internal actual fun localDay(): Long = LocalDate.now().toEpochDay()
