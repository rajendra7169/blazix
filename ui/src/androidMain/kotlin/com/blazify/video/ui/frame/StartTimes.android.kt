package com.blazify.video.ui.frame

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.TimeZone

internal actual fun utcOffsetMinutes(atSeconds: Long): Int = TimeZone.getDefault().getOffset(atSeconds * 1000) / 60_000

@Composable
internal actual fun twelveHourClock(): Boolean = !DateFormat.is24HourFormat(LocalContext.current)
