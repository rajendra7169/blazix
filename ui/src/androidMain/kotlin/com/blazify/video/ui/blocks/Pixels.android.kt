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
