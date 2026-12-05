package app.thraize.nori.data

import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.core.ui.NoPrivacyScreen
import app.thraize.nori.core.ui.PrivacyScreen

/**
 * Noir mode: an opt-in that adds the adult-only sources (see [app.thraize.nori.domain.SourceKind.noirOnly]) and
 * gives the app a dark icon. It is 18+, so switching it on also switches the Mature content setting on; the UI asks
 * for the age confirmation before calling [activate].
 */
class NoirMode(
    private val settings: Settings,
    private val icon: AppIconSwitcher,
    private val privacy: PrivacyScreen = NoPrivacyScreen,
) {
    val active: Boolean get() = settings.current.noir

    fun activate() {
        settings.update { it.copy(noir = true, matureEnabled = true) }
        icon.setNoir(true)
        privacy.setCover(settings.current.noirCover)
    }

    /** Leaves the Mature content setting as it is. */
    fun deactivate() {
        settings.update { it.copy(noir = false) }
        icon.setNoir(false)
        privacy.setCover(false)
    }

    /** The "hide in app switcher" choice changed while Noir is on. */
    fun applyCover() = privacy.setCover(settings.current.noir && settings.current.noirCover)

    /** Makes the icon match the saved setting (after a restore, or if the system dropped it). Harmless when already right. */
    fun syncIcon() {
        icon.setNoir(settings.current.noir)
        privacy.setCover(settings.current.noir && settings.current.noirCover)
    }
}
