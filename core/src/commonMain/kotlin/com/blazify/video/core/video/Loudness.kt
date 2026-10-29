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

/**
 * How much louder than the service's target a video is, read from its list of pieces, which gives each picture's
 * loudness as measured, such as -8.29; null when the list doesn't say. The target is -14, so that video is 5.71 dB
 * too loud, the figure the service's own player shows for it.
 */
fun loudnessFromList(list: String): Double? =
    LIST_LOUDNESS.find(list)?.groupValues?.get(1)?.toDoubleOrNull()?.let { it - TARGET_LOUDNESS }

private val LIST_LOUDNESS = Regex("YT-EXT-ABSOLUTE-LOUDNESS=(-?[0-9.]+)")
private const val TARGET_LOUDNESS = -14.0

/** However loud a video says it is, it never plays quieter than this. */
private const val MINIMUM = 0.25f
