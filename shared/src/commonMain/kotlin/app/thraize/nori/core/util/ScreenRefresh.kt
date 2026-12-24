package app.thraize.nori.core.util

/** The keyboard's way to pull to refresh: the screen in front registers its reload here, and F5 runs it. */
object ScreenRefresh {
    private val handlers = mutableListOf<() -> Unit>()

    /** Returns the function that takes [handler] away again. The latest one registered is the one in front. */
    fun register(handler: () -> Unit): () -> Unit {
        handlers += handler
        return { handlers -= handler }
    }

    /** Reloads the screen in front. False when it has nothing to reload. */
    fun refresh(): Boolean {
        val front = handlers.lastOrNull() ?: return false
        front()
        return true
    }
}
