package app.thraize.nori.core.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** True when the window is wider than it is tall. Screens use it to tighten vertical layouts. */
val LocalLandscape = staticCompositionLocalOf { false }

/**
 * True on tablets and iPads: the window's short side is at least 600dp. Wide layouts trade the bottom
 * dock for a side rail and give content a comfortable maximum width.
 */
val LocalWide = staticCompositionLocalOf { false }

/**
 * True in the computer app, where the window is as wide as a landscape phone but sits at arm's length: pages are fitted
 * whole instead of filling the width, and a strip keeps a readable column.
 */
val LocalDesktop = staticCompositionLocalOf { false }

/** In landscape the notch sits on the left or right edge; keep content out from under it. */
@Composable
fun Modifier.horizontalSafeArea(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

