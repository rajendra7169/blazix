package com.blazify.video.ui.blocks

import coil3.request.ImageRequest

/**
 * Cuts rounded corners into a picture as it is decoded, once, so a tilted or
 * moving picture needs no clipping while it is drawn. Clipping a tilted
 * picture every frame is what makes cheaper phones stutter. Where a platform
 * can't, [bakesCorners] is false and the picture is clipped as usual.
 */
expect fun ImageRequest.Builder.bakedCorners(radiusPx: Float): ImageRequest.Builder

expect val bakesCorners: Boolean
