package com.blazify.video.ui.blocks

import com.blazify.video.core.browse.Item
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.blazify.video.core.browse.Branding
import com.blazify.video.core.browse.calmTitle
import com.blazify.video.ui.frame.rememberPreferences
import com.blazify.video.ui.frame.services

/** What viewers gave the video [id] in place of clickbait, while that is asked for; null until known, or when off. */
@Composable
private fun rememberBranding(id: String): Branding? {
    val on = rememberPreferences().dearrow
    val services = services
    val branding by produceState<Branding?>(null, id, on) {
        value = if (on) offScreen { services.engine.dearrow.branding(id) } else null
    }
    return branding
}

/**
 * The title shown for the video [id]: viewers' own in place of clickbait, else the one its maker wrote where
 * the service shows it translated and that is known, and shouting calmed, as asked for.
 */
@Composable
fun shownTitle(id: String, title: String): String {
    val prefs = rememberPreferences()
    val original = if (prefs.originalTitles) services.engine.originalTitles.titles.collectAsState().value[id] else null
    val given = rememberBranding(id)?.title ?: original ?: title
    return if (prefs.calmTitles) remember(given) { calmTitle(given) } else given
}

/** The picture shown for the video [id]: a frame from the moment viewers picked, in place of clickbait, when asked for. */
@Composable
fun shownPicture(id: String, picture: String?): String? = when (rememberPreferences().thumbnails) {
    // A still from the middle of the video, one of the frames the service keeps for every video.
    "frame" -> "https://i.ytimg.com/vi/$id/mq2.jpg"
    "hidden" -> null
    else -> rememberBranding(id)?.pictureFor(id) ?: picture
}

/**
 * The service's own larger picture of a video, when [listed], what shows for it now, is its ordinary picture. A list
 * names nothing past 720 across, which goes soft on a phone's full width or a large screen; most videos also have one
 * 1280 across, at an address that isn't listed. Nil for a live video, a chosen frame or a picture viewers gave it.
 */
fun largerPicture(id: String, listed: String?): String? =
    listed?.takeIf { "/vi/$id/" in it && "_live" !in it && "/mq2." !in it }?.let { "https://i.ytimg.com/vi/$id/hq720.jpg" }

/** The picture to ask for first, for a card this many pixels [across]: the larger one where what's listed would be stretched. */
fun Item.Video.pictureAcross(across: Int, listed: String?): String? =
    if ((thumbnails.firstOrNull()?.width ?: 0) < across) largerPicture(id.value, listed) ?: listed else listed
