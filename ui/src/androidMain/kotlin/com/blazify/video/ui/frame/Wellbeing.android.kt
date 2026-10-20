package com.blazify.video.ui.frame

import java.time.LocalDate
import java.time.LocalTime

internal actual fun localDay(): Long = LocalDate.now().toEpochDay()

internal actual fun localHour(): Int = LocalTime.now().hour
