package com.blazify.video.ui.blocks

import coil3.request.ImageRequest

// Desktop computers clip pictures cheaply, so the corners are clipped as they are drawn.
actual fun ImageRequest.Builder.bakedCorners(radiusPx: Float): ImageRequest.Builder = this

actual val bakesCorners: Boolean = false

internal actual val fadesEachDrawing: Boolean = false

internal actual val hasMouse: Boolean = true

/** One clear pixel as the pointer, made once. Nothing to show it on, as in a test, leaves the usual one. */
private val clearPointer: androidx.compose.ui.input.pointer.PointerIcon by lazy {
    runCatching {
        val clear = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        androidx.compose.ui.input.pointer.PointerIcon(java.awt.Toolkit.getDefaultToolkit().createCustomCursor(clear, java.awt.Point(0, 0), "hidden"))
    }.getOrDefault(androidx.compose.ui.input.pointer.PointerIcon.Default)
}

internal actual fun hiddenPointer(): androidx.compose.ui.input.pointer.PointerIcon = clearPointer
