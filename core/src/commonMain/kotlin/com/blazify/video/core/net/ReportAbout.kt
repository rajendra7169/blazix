package com.blazify.video.core.net

import com.blazify.video.core.cast.Casting
import com.blazify.video.core.download.DownloadItem
import com.blazify.video.core.download.DownloadState
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.look.Appearance
import com.blazify.video.core.settings.Preferences

/**
 * The parts of the problem report that read the same on every platform: the settings, the look,
 * how much the library and downloads hold, and casting. Words the person blocked are left out.
 */
object ReportAbout {

    fun settings(prefs: Preferences): String =
        prefs.copy(blockedWords = List(prefs.blockedWords.size) { "…" }).toString().removePrefix("Preferences")

    fun look(appearance: Appearance): String = appearance.toString().removePrefix("Appearance")

    fun library(library: LibraryState): String =
        "${library.history.size} watched, ${library.liked.size} liked, ${library.watchLater.size} watch later, " +
            "${library.subscriptions.size} followed, ${library.playlists.size} saved playlists, ${library.myPlaylists.size} own playlists"

    fun downloads(items: List<DownloadItem>): String =
        "${items.count { it.isDone }} ready (${items.count { it.isDone && it.picked }} picked), " +
            "${items.count { it.state == DownloadState.Failed }} failed, ${items.count { !it.isDone && it.state != DownloadState.Failed }} waiting, " +
            size(items.sumOf { it.bytesDone })

    fun casting(casting: Casting): String =
        "${casting.targets.value.size} TVs and speakers known, " +
            (casting.connection.value?.let { "connected to ${it.target.name} (${it.link})" } ?: "not connected")

    private fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "${((bytes * 10) shr 30) / 10.0} GB"
        bytes >= 1L shl 20 -> "${bytes shr 20} MB"
        bytes >= 1L shl 10 -> "${bytes shr 10} KB"
        else -> "$bytes B"
    }
}
