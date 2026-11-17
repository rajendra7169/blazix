package com.blazify.video.ui.blocks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.theme.Blazix

/**
 * The names the old round spinner went by, kept so that anything still asking for a spinner shows the loading mark,
 * [LogoLoader], instead. The mark sets its own line width from its size, so [stroke] is not used.
 */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 40.dp, @Suppress("UNUSED_PARAMETER") stroke: Dp = 3.dp, color: Color = Blazix.colors.accent) {
    LogoLoader(modifier, size = size, color = color)
}

/** The loading mark over a video, by the old spinner's name: see [PictureLoader]. */
@Composable
fun PictureSpinner(modifier: Modifier = Modifier, size: Dp = 40.dp, @Suppress("UNUSED_PARAMETER") stroke: Dp = 3.dp) {
    PictureLoader(modifier, size = size)
}

/** The loading mark over a video after a moment's wait, by the old spinner's name: see [LatePictureLoader]. */
@Composable
fun LatePictureSpinner(modifier: Modifier = Modifier) {
    LatePictureLoader(modifier)
}
