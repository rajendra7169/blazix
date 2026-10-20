package com.blazify.video

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import com.blazify.video.core.library.LibraryState

/**
 * The long press on the app's icon: Search, Shorts and Offline come from the manifest, and
 * "Continue" is the video last left unfinished, kept up to date each time the app is left.
 */
object AppShortcuts {

    /** Puts the video last left unfinished first among the shortcuts, or takes it away when there is none. */
    fun refresh(context: Context, library: LibraryState) {
        val shortcuts = context.getSystemService(ShortcutManager::class.java) ?: return
        val video = library.unfinished.firstOrNull { it.title.isNotBlank() }
        runCatching {
            if (video == null) {
                shortcuts.removeDynamicShortcuts(listOf(CONTINUE))
                return
            }
            val open = Intent(Intent.ACTION_VIEW, Uri.parse("blazix://watch?v=${video.id}&t=${video.positionSeconds}"))
                .setClass(context, MainActivity::class.java)
            val shortcut = ShortcutInfo.Builder(context, CONTINUE)
                .setShortLabel(video.title.take(SHORT_LABEL))
                .setLongLabel("Continue: ${video.title}".take(LONG_LABEL))
                .setIcon(Icon.createWithResource(context, R.drawable.shortcut_play))
                .setIntent(open)
                .setRank(0)
                .build()
            shortcuts.dynamicShortcuts = listOf(shortcut)
        }
    }

    private const val CONTINUE = "continue"
    // Launchers cut labels longer than these.
    private const val SHORT_LABEL = 25
    private const val LONG_LABEL = 45
}
