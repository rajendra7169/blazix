package com.blazify.video.desktop

import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent

/**
 * Scrolling sideways on a touchpad, or tilting a wheel, reaches Java on Linux as two mouse buttons rather than a wheel,
 * so no row moved. Each press is handed on as a wheel turned with Shift held, which is how the window hears sideways.
 * One that comes just after scrolling up or down is a finger drifting, and the row it passes over stays where it is.
 */
internal fun hearSidewaysScroll() {
    if (!Computer.linux) return
    var upOrDownAt = 0L
    Toolkit.getDefaultToolkit().addAWTEventListener({ event ->
        when {
            event is MouseWheelEvent -> if (!event.isShiftDown) upOrDownAt = event.`when`
            event is MouseEvent && (event.button == SCROLL_LEFT || event.button == SCROLL_RIGHT) -> {
                event.consume()
                if (event.id == MouseEvent.MOUSE_PRESSED && event.`when` - upOrDownAt > DRIFT_MS) {
                    Toolkit.getDefaultToolkit().systemEventQueue.postEvent(
                        MouseWheelEvent(
                            event.component, MouseEvent.MOUSE_WHEEL, event.`when`, InputEvent.SHIFT_DOWN_MASK,
                            event.x, event.y, event.xOnScreen, event.yOnScreen, 0, false,
                            MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, if (event.button == SCROLL_RIGHT) 1 else -1,
                        ),
                    )
                }
            }
        }
    }, AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK)
}

/** The numbers Java gives them there, just ahead of the mouse's side buttons: see [MOUSE_BACK]. */
private const val SCROLL_LEFT = 4
private const val SCROLL_RIGHT = 5
private const val DRIFT_MS = 200L
