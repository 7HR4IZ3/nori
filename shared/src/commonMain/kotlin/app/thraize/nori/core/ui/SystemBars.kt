package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable

/**
 * Keeps status / navigation bar icons readable against the current theme
 * (dark icons on the light canvas, light icons on the dark one), regardless of the device theme.
 */
@Composable
expect fun SystemBarsEffect(
    darkTheme: Boolean,
    /**
     * The Appearance setting is "System": the app must follow the device, so it must not force a light or dark
     * interface style of its own (a forced style would make "system" keep reading the last forced value).
     */
    followSystem: Boolean = false,
)
