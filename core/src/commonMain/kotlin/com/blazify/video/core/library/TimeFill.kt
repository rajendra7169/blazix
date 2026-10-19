package com.blazify.video.core.library

/**
 * The videos from [candidates], in their order, that together fit in [minutes]: each one that
 * still fits in the time left is taken, so a long one that doesn't fit gives way to shorter ones
 * after it. A video started before counts only what is left of it; one of unknown length, a short
 * video, or the same video twice is left out.
 */
fun fillTime(candidates: List<SavedVideo>, minutes: Int): List<SavedVideo> {
    var left = minutes * 60L
    val seen = HashSet<String>()
    return candidates.filter { video ->
        val length = video.secondsLeft() ?: return@filter false
        if (video.isShort || length <= 0 || length > left || !seen.add(video.id)) return@filter false
        left -= length
        true
    }
}

/** How long [video] has still to play, in seconds, or null when its length isn't known. */
fun SavedVideo.secondsLeft(): Long? = lengthSeconds?.let { length -> if (isUnfinished) length - positionSeconds else length }
