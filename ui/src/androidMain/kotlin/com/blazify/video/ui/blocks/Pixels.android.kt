package com.blazify.video.ui.blocks

import android.graphics.Bitmap
import coil3.BitmapImage
import coil3.Image

internal actual fun pixelsOf(image: Image): IntArray? {
    val bitmap = (image as? BitmapImage)?.bitmap ?: return null
    // Pictures kept on the graphics chip can't be read; a copy in memory can, and at this size costs little.
    val readable = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null else bitmap
    val small = Bitmap.createScaledBitmap(readable, SAMPLE_WIDTH, SAMPLE_HEIGHT, true)
    return IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT).also { small.getPixels(it, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT) }
}

internal actual fun pixelsIn(image: Image, left: Float, top: Float, right: Float, bottom: Float): IntArray? {
    val bitmap = (image as? BitmapImage)?.bitmap ?: return null
    val readable = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null else bitmap
    val x = (left * readable.width).toInt().coerceIn(0, readable.width - 1)
    val y = (top * readable.height).toInt().coerceIn(0, readable.height - 1)
    val w = ((right - left) * readable.width).toInt().coerceIn(1, readable.width - x)
    val h = ((bottom - top) * readable.height).toInt().coerceIn(1, readable.height - y)
    val small = Bitmap.createScaledBitmap(Bitmap.createBitmap(readable, x, y, w, h), SAMPLE_WIDTH, SAMPLE_HEIGHT, true)
    return IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT).also { small.getPixels(it, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT) }
}
