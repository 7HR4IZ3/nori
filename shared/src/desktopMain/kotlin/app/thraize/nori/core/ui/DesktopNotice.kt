package app.thraize.nori.core.ui

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/** One-line answers to things a phone would show in a system sheet ("Saved to ..."). The window shows them for a moment. */
object DesktopNotice {
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun show(message: String) {
        messages.tryEmit(message)
    }
}
