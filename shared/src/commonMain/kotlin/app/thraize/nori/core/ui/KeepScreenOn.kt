package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable

/** While [enabled], the screen does not dim or lock by itself (hands-free reading). Released as soon as it leaves composition. */
@Composable
expect fun KeepScreenOn(enabled: Boolean)
