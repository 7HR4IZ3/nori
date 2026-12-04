package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable

/**
 * Keeps status / navigation bar icons readable against the current theme
 * (dark icons on the light canvas, light icons on the dark one), regardless of the device theme.
 */
@Composable
expect fun SystemBarsEffect(darkTheme: Boolean)
