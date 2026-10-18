package com.blazify.video.core.video

import kotlin.math.pow

/**
 * The volume, from 0 to 1, that brings a video [loudnessDb] louder than the
 * service's target down to the target, so one video isn't a shock after another.
 * Quieter videos are left as they are, as raising them would distort; a video
 * with no measure plays at full volume.
 */
fun levelledVolume(loudnessDb: Double?): Float {
    if (loudnessDb == null || loudnessDb <= 0.0) return 1f
    return 10.0.pow(-loudnessDb / 20.0).toFloat().coerceIn(MINIMUM, 1f)
}

/** However loud a video says it is, it never plays quieter than this. */
private const val MINIMUM = 0.25f
