package app.thraize.nori.core.ui

/**
 * Swaps the launcher icon between the regular one and the dark Noir one. Android toggles two launcher
 * aliases; iOS picks an alternate icon (the system shows its own "icon changed" notice).
 */
interface AppIconSwitcher {
    fun setNoir(on: Boolean)
}
