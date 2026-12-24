package app.thraize.nori.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.theme.Nori

/** The scrollbar Compose has on a computer, in the app's colors. */
object DesktopScrollbar : ScrollbarHost {
    @Composable
    override fun Vertical(state: ScrollableState, modifier: Modifier) {
        val c = Nori.colors
        val style = ScrollbarStyle(
            minimalHeight = 36.dp,
            thickness = 8.dp,
            shape = CircleShape,
            hoverDurationMillis = 200,
            unhoverColor = c.inkSoft.copy(alpha = 0.28f),
            hoverColor = c.inkSoft.copy(alpha = 0.6f),
        )
        when (state) {
            is LazyListState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
            is LazyGridState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
            is ScrollState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
        }
    }
}
