package app.thraize.nori.core.ui

/**
 * Keeps what is on screen out of the system's view of the app: the thumbnail in the app switcher, recents and
 * screenshots. Switched on with Noir mode (see `NoirMode`).
 */
interface PrivacyScreen {
    /** Whether this platform can do it at all; where it can't, the setting isn't shown. */
    val supported: Boolean get() = true

    fun setCover(on: Boolean)
}

/** Does nothing: tests, previews. */
object NoPrivacyScreen : PrivacyScreen {
    override fun setCover(on: Boolean) = Unit
}
