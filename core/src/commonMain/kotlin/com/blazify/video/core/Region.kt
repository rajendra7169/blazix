package com.blazify.video.core

/** The country the phone is set to, as two capital letters such as "NP", or null when it doesn't say. */
internal expect fun phoneCountry(): String?

/**
 * The country feeds, topics, charts and suggestions are for: the phone's own,
 * as the service's own app does, else the United States. Playing asks as before.
 */
internal val feedCountry: String by lazy {
    phoneCountry()?.uppercase()?.takeIf { it.length == 2 && it.all(Char::isLetter) } ?: "US"
}
