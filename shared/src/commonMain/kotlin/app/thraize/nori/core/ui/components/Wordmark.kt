package app.thraize.nori.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.Settings
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject

/** How long the wordmark has to be held to flip Noir mode. */
private const val NOIR_HOLD_MS = 3_000L

/** The app's name. [short] is just its first letter, for a sidebar too narrow for the word. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, short: Boolean = false) {
    val c = Nori.colors
    val settings: Settings = koinInject()
    val noirMode: NoirMode = koinInject()
    val haptics = rememberHaptics()
    val noir by settings.noir.collectAsState(settings.current.noir)
    // A hidden switch: hold the wordmark for a few seconds to turn Noir mode on, and again to turn it off. Only a buzz
    // answers it, no text.
    Row(
        modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    val stillHeld = withTimeoutOrNull(NOIR_HOLD_MS) { tryAwaitRelease() } == null
                    if (stillHeld) {
                        if (noirMode.active) noirMode.deactivate() else noirMode.activate()
                        haptics.soft()
                        tryAwaitRelease() // one hold is one switch
                    }
                },
            )
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = if (noir) "noir" else "nori"
        Text(if (short) name.take(1) else name, style = NoriType.wordmark, color = c.ink)
        Box(
            Modifier
                .padding(start = 3.dp, top = 14.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(c.accent),
        )
    }
}
