package app.thraize.nori.data

import app.thraize.nori.core.ui.AppIconSwitcher

/**
 * Noir mode: an opt-in that adds the adult-only sources (see [app.thraize.nori.domain.SourceKind.noirOnly]) and
 * gives the app a dark icon. It is 18+, so switching it on also switches the Mature content setting on; the UI asks
 * for the age confirmation before calling [activate].
 */
class NoirMode(
    private val settings: Settings,
    private val icon: AppIconSwitcher,
) {
    val active: Boolean get() = settings.current.noir

    fun activate() {
        settings.update { it.copy(noir = true, matureEnabled = true) }
        icon.setNoir(true)
    }

    /** Leaves the Mature content setting as it is. */
    fun deactivate() {
        settings.update { it.copy(noir = false) }
        icon.setNoir(false)
    }

    /** Makes the icon match the saved setting (after a restore, or if the system dropped it). Harmless when already right. */
    fun syncIcon() = icon.setNoir(settings.current.noir)
}
