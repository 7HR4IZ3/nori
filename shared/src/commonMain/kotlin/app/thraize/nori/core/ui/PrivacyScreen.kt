package app.thraize.nori.core.ui

/**
 * Keeps what is on screen out of the system's view of the app: the thumbnail in the app switcher, recents and
 * screenshots. Switched on with Noir mode (see `NoirMode`).
 */
interface PrivacyScreen {
    fun setCover(on: Boolean)
}

/** Does nothing: tests, previews. */
object NoPrivacyScreen : PrivacyScreen {
    override fun setCover(on: Boolean) = Unit
}
