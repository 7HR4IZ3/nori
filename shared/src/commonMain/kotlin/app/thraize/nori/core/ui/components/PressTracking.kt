package app.thraize.nori.core.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Reports whether a finger or mouse button is down, without using the event. A mouse wheel scrolls with nothing down. */
fun Modifier.trackPress(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            onChange(awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed })
        }
    }
}
