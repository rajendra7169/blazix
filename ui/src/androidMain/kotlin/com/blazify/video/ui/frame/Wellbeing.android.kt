package com.blazify.video.ui.frame

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.LocalTime

internal actual fun localDay(): Long = LocalDate.now().toEpochDay()

internal actual fun localHour(): Int = LocalTime.now().hour

internal actual fun localDayOf(millis: Long): Long = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
