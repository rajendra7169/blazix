package com.blazify.video.ui.blocks

import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.transform.RoundedCornersTransformation

actual fun ImageRequest.Builder.bakedCorners(radiusPx: Float): ImageRequest.Builder =
    transformations(RoundedCornersTransformation(radiusPx))

actual val bakesCorners: Boolean = true

internal actual val fadesEachDrawing: Boolean = true

internal actual val hasMouse: Boolean = false

internal actual fun hiddenPointer(): androidx.compose.ui.input.pointer.PointerIcon = androidx.compose.ui.input.pointer.PointerIcon.Default
