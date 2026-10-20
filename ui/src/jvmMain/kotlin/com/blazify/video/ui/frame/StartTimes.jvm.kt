package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable
import java.util.TimeZone

internal actual fun utcOffsetMinutes(atSeconds: Long): Int = TimeZone.getDefault().getOffset(atSeconds * 1000) / 60_000

@Composable
internal actual fun twelveHourClock(): Boolean = false
