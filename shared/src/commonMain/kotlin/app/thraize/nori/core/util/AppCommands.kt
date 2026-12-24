package app.thraize.nori.core.util

import app.thraize.nori.core.ui.components.Tab
import kotlinx.coroutines.flow.MutableSharedFlow

/** What a keyboard shortcut asks of the whole app, whichever screen is in front. */
sealed interface AppCommand {
    data object Search : AppCommand
    data class Open(val tab: Tab) : AppCommand
    data object Import : AppCommand
}

object AppCommands {
    val requests = MutableSharedFlow<AppCommand>(extraBufferCapacity = 4)

    fun send(command: AppCommand): Boolean = requests.tryEmit(command)
}
