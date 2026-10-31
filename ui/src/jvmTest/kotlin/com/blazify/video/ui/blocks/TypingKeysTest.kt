package com.blazify.video.ui.blocks

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class TypingKeysTest {

    /** A window with one box holding the typing; [press] says whether anything took the key, as the window's keys hear what nothing did. */
    private class Box(keeps: Boolean) {
        val scene = ImageComposeScene(400, 200).apply {
            setContent {
                var text by remember { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(text, { text = it }, Modifier.then(if (keeps) Modifier.keepsTypedKeys() else Modifier).focusRequester(focus))
            }
            render()
            render(16_000_000)
        }

        fun press(key: Key, char: Char, ctrl: Boolean = false) =
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, char.code, isCtrlPressed = ctrl))
    }

    @Test
    fun aBoxAloneLetsTheKeyGoOn() {
        // Why it is needed: a box takes the letter a key types, not the key going down, which went on to the player.
        assertFalse(Box(keeps = false).press(Key.Spacebar, ' '))
    }

    @Test
    fun whatTypesSomethingStaysWithTheBox() {
        val box = Box(keeps = true)
        assertTrue(box.press(Key.Spacebar, ' '))
        assertTrue(box.press(Key.K, 'k'))
        assertTrue(box.press(Key.F, 'f'))
        assertTrue(box.press(Key.Five, '5'))
        assertTrue(box.press(Key.Slash, '/'))
    }

    @Test
    fun whatTypesNothingGoesOn() {
        val box = Box(keeps = true)
        assertFalse(box.press(Key.Escape, '\u001B'))
        assertFalse(box.press(Key.MediaPlayPause, '￿'))
        assertFalse(box.press(Key.N, 'n', ctrl = true))
    }
}
