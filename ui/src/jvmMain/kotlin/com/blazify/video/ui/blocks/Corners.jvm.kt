package com.blazify.video.ui.blocks

import coil3.request.ImageRequest

// Desktop computers clip pictures cheaply, so the corners are clipped as they are drawn.
actual fun ImageRequest.Builder.bakedCorners(radiusPx: Float): ImageRequest.Builder = this

actual val bakesCorners: Boolean = false

internal actual val fadesEachDrawing: Boolean = false
