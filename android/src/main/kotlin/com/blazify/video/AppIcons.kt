package com.blazify.video

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.blazify.video.ui.frame.APP_ICONS
import com.blazify.video.ui.frame.AppIcon

/**
 * The home screen icon, as one launcher entry per look in the manifest, each opening the same
 * activity: the chosen one is turned on and the others off. Turning off the entry the app was
 * opened from closes the app, so a choice waits until the person leaves the app ([applyChosen]).
 * The launcher can take a few seconds to show the change, and some put the icon back in the
 * app drawer rather than where it was.
 */
class AppIcons(private val context: Context) : AppIcon {

    /** A look chosen and not yet put on the home screen. */
    private var chosen: String? = null

    private val packages get() = context.packageManager

    private fun entry(name: String) = ComponentName(context, "${context.packageName}.icon.$name")

    override val current: String
        get() = chosen ?: shown

    /** The look the home screen has now. */
    private val shown: String
        get() = APP_ICONS.firstOrNull(::isOn) ?: APP_ICONS.first()

    /** Whether the launcher entry for [name] is on. */
    private fun isOn(name: String): Boolean = when (packages.getComponentEnabledSetting(entry(name))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        // Untouched, an entry is as the manifest says: only Classic is on.
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> name == APP_ICONS.first()
        else -> false
    }

    /**
     * Turns Classic back on when no look's entry is on, so the app always has an icon in the launcher.
     * An icon chosen in an older version and since taken out of the app leaves every remaining entry
     * off after the update, and the app would otherwise be missing from the home screen and app drawer.
     */
    fun keepOneOn() {
        if (chosen != null || APP_ICONS.any(::isOn)) return
        packages.setComponentEnabledSetting(entry(APP_ICONS.first()), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
    }

    override fun use(name: String) {
        if (name in APP_ICONS) chosen = name.takeIf { it != shown }
    }

    /** Puts the chosen look on the home screen, once the app is out of sight. */
    fun applyChosen() {
        val name = chosen ?: return
        chosen = null
        // The new one first, so there is never a moment with no icon at all.
        packages.setComponentEnabledSetting(entry(name), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        APP_ICONS.filter { it != name }.forEach { other ->
            packages.setComponentEnabledSetting(entry(other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
