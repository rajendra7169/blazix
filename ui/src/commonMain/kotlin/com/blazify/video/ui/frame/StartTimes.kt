package com.blazify.video.ui.frame

import androidx.compose.runtime.Composable

/** How many minutes the person's own time is ahead of UTC at [atSeconds], for saying when something starts. */
internal expect fun utcOffsetMinutes(atSeconds: Long): Int

/** Whether the device shows the time on a twelve-hour clock, with AM and PM. */
@Composable
internal expect fun twelveHourClock(): Boolean
