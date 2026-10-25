package com.blazify.video.ui.frame

/**
 * The looks the app's icon comes in, by name, in the order Look & feel shows them; Classic is the
 * standard. YouTube shows the service's own logo, and the app takes the name YouTube with it.
 */
val APP_ICONS = listOf("Classic", "Midnight", "Ember", "Mono", YOUTUBE_ICON)

/** The look that carries the service's own logo and name. */
const val YOUTUBE_ICON = "YouTube"

/** The look chosen, kept here so the header can follow it at once, as the home screen does once the app is left. */
val chosenAppIcon = androidx.compose.runtime.mutableStateOf(APP_ICONS.first())

/** The app's icon on the home screen, where the platform lets the person change it. */
interface AppIcon {
    /** The look in use now, one of [APP_ICONS]. */
    val current: String

    /** Changes the icon to [name], one of [APP_ICONS]. */
    fun use(name: String)
}
