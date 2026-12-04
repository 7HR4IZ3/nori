package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable

/** System back (Android back button / gesture). iOS has no system back, so screens carry their own back button. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
