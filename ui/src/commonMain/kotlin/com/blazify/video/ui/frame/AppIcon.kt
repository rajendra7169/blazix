package com.blazify.video.ui.frame

/** The looks the app's icon comes in, by name, in the order Look & feel shows them; Classic is the standard. */
val APP_ICONS = listOf("Classic", "Midnight", "Ember", "Mono")

/** The app's icon on the home screen, where the platform lets the person change it. */
interface AppIcon {
    /** The look in use now, one of [APP_ICONS]. */
    val current: String

    /** Changes the icon to [name], one of [APP_ICONS]. */
    fun use(name: String)
}
