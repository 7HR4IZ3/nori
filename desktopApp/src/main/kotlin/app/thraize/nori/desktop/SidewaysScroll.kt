package app.thraize.nori.desktop

import androidx.compose.ui.input.pointer.PointerButton
import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent

private val linux = System.getProperty("os.name").orEmpty().startsWith("Linux")

/** The mouse's back button. Java numbers it differently on Linux, where 4 and 5 are taken: see [SidewaysScroll]. */
internal val BackButton: PointerButton = if (linux) PointerButton(5) else PointerButton.Back

/**
 * On Linux, Java reports sideways scrolling as presses of mouse buttons 4 and 5, and 4 is "back" everywhere else: two
 * fingers moving left to right on a touchpad closed the page you were on. This turns those presses into what they were,
 * a scroll to the side (which Java writes as the wheel with Shift held).
 */
private class SidewaysScroll : EventQueue() {
    override fun dispatchEvent(event: AWTEvent) {
        if (event !is MouseEvent || event is MouseWheelEvent || event.button != LEFT && event.button != RIGHT) {
            return super.dispatchEvent(event)
        }
        // One step arrives as a press, a release and a click. Only the first counts.
        if (event.id != MouseEvent.MOUSE_PRESSED) return
        super.dispatchEvent(
            MouseWheelEvent(
                event.component, MouseEvent.MOUSE_WHEEL, event.`when`, InputEvent.SHIFT_DOWN_MASK,
                event.x, event.y, event.xOnScreen, event.yOnScreen, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, SCROLL_AMOUNT, if (event.button == LEFT) -1 else 1,
            ),
        )
    }

    private companion object {
        const val LEFT = 4
        const val RIGHT = 5
        const val SCROLL_AMOUNT = 3 // what Java gives an ordinary wheel step
    }
}

/** Call before the window opens. */
internal fun fixSidewaysScroll() {
    if (linux) Toolkit.getDefaultToolkit().systemEventQueue.push(SidewaysScroll())
}
