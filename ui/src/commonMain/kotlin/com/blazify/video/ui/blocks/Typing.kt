package com.blazify.video.ui.blocks

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint

/**
 * For a box to type in. A computer's window hears a key twice, as it goes down and as the letter it types, and a box
 * takes only the letter: the key going down carried on to the player's keys, so a space typed into the search paused
 * the video, and an F filled the screen. A key that types something stays with the box; the rest, such as Escape, go on.
 */
fun Modifier.keepsTypedKeys(): Modifier = onFocusChanged { boxHasTheKeys = it.hasFocus }.onKeyEvent { event ->
    event.type == KeyEventType.KeyDown && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
        event.utf16CodePoint.let { it in FIRST_TYPED..LAST_TYPED && it != DELETE }
}

/** Whether a box to type in has the keys now. */
internal var boxHasTheKeys = false

/** The space, the first character that types something, and the last before the code that means no character at all. */
private const val FIRST_TYPED = 0x20
private const val LAST_TYPED = 0xFFFE
private const val DELETE = 0x7F
