package app.thraize.nori.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType

/**
 * The one settings row used everywhere (You, the reader's popup): an icon in a pastel disc, a title with an
 * optional hint, a flexible gap, and the control pinned to the right edge. [compact] is the same row, tighter,
 * for sheets that sit over the reader.
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    icon: ImageVector? = null,
    tint: Color = Color.Unspecified,
    lead: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    control: @Composable () -> Unit,
) {
    val c = Nori.colors
    val disc = if (compact) 30.dp else 36.dp
    Row(
        modifier.fillMaxWidth().height(if (compact) 50.dp else 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (lead != null) {
            lead()
        } else if (icon != null) {
            Box(
                Modifier.size(disc).clip(CircleShape).background(tint),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = c.ink, modifier = Modifier.size(if (compact) 16.dp else 18.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = NoriType.button, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null && !compact) {
                Text(hint, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        control()
    }
}

/** A hairline between two [SettingRow]s, starting where the text starts so the icons stay uncluttered. */
@Composable
fun SettingDivider(compact: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = if (compact) 42.dp else 48.dp)
            .height(1.dp)
            .background(Nori.colors.hairline),
    )
}
