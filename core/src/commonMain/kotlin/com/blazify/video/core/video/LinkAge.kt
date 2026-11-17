package com.blazify.video.core.video

/**
 * Whether a video's links, found [ageSeconds] ago, may no longer play. The service says how long they last
 * ([validForSeconds], about six hours); they are taken as gone a quarter of an hour before that, so a video
 * paused for hours is found afresh on the way back rather than failing as it goes on. When the service doesn't
 * say, they are counted on for five hours.
 */
fun linksStale(validForSeconds: Long?, ageSeconds: Long): Boolean {
    val lasts = validForSeconds?.takeIf { it > 0 } ?: UNKNOWN_LINKS_LAST_S
    return ageSeconds >= maxOf(lasts - LINKS_MARGIN_S, lasts / 2)
}

/** How long links are counted on when the service doesn't say. */
private const val UNKNOWN_LINKS_LAST_S = 5 * 60 * 60L

/** How long before they run out links are no longer counted on. */
private const val LINKS_MARGIN_S = 15 * 60L
