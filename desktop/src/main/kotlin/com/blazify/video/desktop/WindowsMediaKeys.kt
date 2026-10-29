package com.blazify.video.desktop

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser

/**
 * The keyboard's play, pause, next and previous keys on Windows, heard while Blazix is behind other windows or in
 * the tray, as Linux hears them through MPRIS. Each key is taken for Blazix while it runs; one another app took
 * first stays that app's.
 */
internal class WindowsMediaKeys(private val onKey: (Key) -> Unit) {

    enum class Key { PlayPause, Next, Previous, Stop }

    fun start() {
        if (!Computer.windows) return
        // The keys are told to the thread that took them, which waits for them from then on.
        Thread({
            val user32 = runCatching { User32.INSTANCE }.getOrNull() ?: return@Thread
            val taken = KEYS.filter { (id, key) -> user32.RegisterHotKey(null, id, MOD_NOREPEAT, key.first) }
            if (taken.isEmpty()) return@Thread
            val message = WinUser.MSG()
            while (user32.GetMessage(message, null, 0, 0) > 0) {
                if (message.message == WinUser.WM_HOTKEY) taken[message.wParam.toInt()]?.second?.let(onKey)
            }
        }, "media-keys").apply { isDaemon = true }.start()
    }

    private companion object {
        const val MOD_NOREPEAT = 0x4000
        val KEYS = mapOf(
            1 to (0xB3 to Key.PlayPause),
            2 to (0xB0 to Key.Next),
            3 to (0xB1 to Key.Previous),
            4 to (0xB2 to Key.Stop),
        )
    }
}
