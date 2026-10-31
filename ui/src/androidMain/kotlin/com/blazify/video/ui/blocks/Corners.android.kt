package com.blazify.video.ui.blocks

import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.transform.RoundedCornersTransformation

actual fun ImageRequest.Builder.bakedCorners(radiusPx: Float): ImageRequest.Builder =
    transformations(RoundedCornersTransformation(radiusPx))

actual val bakesCorners: Boolean = true

internal actual val fadesEachDrawing: Boolean = true
