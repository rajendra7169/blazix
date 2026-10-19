package com.blazify.video.ui.blocks

import coil3.BitmapImage
import coil3.Image

internal actual fun pixelsOf(image: Image): IntArray? {
    val bitmap = (image as? BitmapImage)?.bitmap ?: return null
    if (bitmap.width == 0 || bitmap.height == 0) return null
    return IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT) { index ->
        bitmap.getColor(index % SAMPLE_WIDTH * bitmap.width / SAMPLE_WIDTH, index / SAMPLE_WIDTH * bitmap.height / SAMPLE_HEIGHT)
    }
}
