package app.thraize.nori.core.util

import kotlinx.coroutines.flow.MutableStateFlow

/** Something the user asked for from outside the app UI (home-screen quick action, notification). */
data class QuickAction(
    val kind: Kind,
    val mangaId: String? = null,
    val chapterId: String? = null,
) {
    enum class Kind { Updates, Continue, Surprise, Read }
}

/**
 * A one-shot inbox between the platform (iOS quick actions / notification taps) and Compose.
 * The app collects [pending], performs the action, then calls [consume].
 */
object QuickActions {
    val pending = MutableStateFlow<QuickAction?>(null)

    fun offer(action: QuickAction) {
        pending.value = action
    }

    fun consume() {
        pending.value = null
    }

    fun kind(raw: String?): QuickAction.Kind? = when (raw) {
        "updates" -> QuickAction.Kind.Updates
        "continue" -> QuickAction.Kind.Continue
        "surprise" -> QuickAction.Kind.Surprise
        "read" -> QuickAction.Kind.Read
        else -> null
    }
}
