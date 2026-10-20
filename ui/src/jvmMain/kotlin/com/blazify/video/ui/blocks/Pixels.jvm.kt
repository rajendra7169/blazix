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

internal actual fun pixelsIn(image: Image, left: Float, top: Float, right: Float, bottom: Float): IntArray? {
    val bitmap = (image as? BitmapImage)?.bitmap ?: return null
    if (bitmap.width == 0 || bitmap.height == 0) return null
    return IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT) { index ->
        val x = ((left + (right - left) * (index % SAMPLE_WIDTH) / SAMPLE_WIDTH) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val y = ((top + (bottom - top) * (index / SAMPLE_WIDTH) / SAMPLE_HEIGHT) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        bitmap.getColor(x, y)
    }
}
