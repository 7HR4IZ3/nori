package app.thraize.nori.core.ui.components

import androidx.compose.runtime.remember
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType

/**
 * The round source control used wherever a source can be picked (title page, search bar): a quiet
 * surface circle with the current source's icon. Several selected sources add a small count.
 */
@Composable
fun SourceSelectorButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Number of selected sources; shown as a small badge only when more than one. */
    count: Int = 0,
    icon: @Composable () -> Unit,
) {
    val c = Nori.colors
    val source = remember { MutableInteractionSource() }
    Tooltip(contentDescription, source, modifier = modifier) {
    Box(
        Modifier
            .size(if (LocalDesktop.current) 40.dp else 44.dp)
            .shadow(6.dp, CircleShape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.14f))
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(source, LocalIndication.current, role = Role.DropdownList, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
        // No "dropdown" glyph: the icon alone is the control. When several sources are chosen, a small count says so.
        if (count > 1) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 1.dp, bottom = 1.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(1.dp, c.hairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$count", style = NoriType.chip.copy(fontSize = 9.sp, lineHeight = 9.sp), color = c.ink)
            }
        }
    }
    }
}

/** The popup behind [SourceSelectorButton]: a soft card with an optional small-caps label over its rows. */
@Composable
fun SourceMenu(
    modifier: Modifier = Modifier,
    label: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(if (LocalDesktop.current) 16.dp else 22.dp)
    Column(
        modifier
            .width(236.dp)
            .shadow(20.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.22f))
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hairline, shape)
            .padding(6.dp),
    ) {
        if (label != null) {
            Text(
                label.uppercase(),
                style = NoriType.small.copy(letterSpacing = 1.sp),
                color = c.inkSoft,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        content()
    }
}

/** One choice in a [SourceMenu]: the chosen row sits in a soft inset pill and carries a tick. */
@Composable
fun SourceMenuRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** A quiet second line under the name (e.g. "128 chapters · 2d"). */
    detail: String? = null,
    leading: @Composable () -> Unit,
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(if (LocalDesktop.current) 10.dp else 16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (LocalDesktop.current) (if (detail == null) 38.dp else 46.dp) else 48.dp)
            .clip(shape)
            .background(if (selected) c.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = NoriType.button,
                color = if (selected) c.accent else c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(detail, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Icon(NoriIcons.Check, "Selected", tint = c.accent, modifier = Modifier.size(18.dp))
    }
}

/** A hairline between groups of rows in a [SourceMenu]. */
@Composable
fun SourceMenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Nori.colors.hairline))
}
