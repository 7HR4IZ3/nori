package app.thraize.nori.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType

/*
 * The building blocks of every settings surface (the You page, its sub-pages and the reader's popup), so they
 * all look and behave the same: a quiet title over a control that spans the width, or a switch on the right.
 */

/** A title (and, at the right, the current value) above a control that takes the full width. */
@Composable
fun SettingBlock(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    content: @Composable () -> Unit,
) {
    val c = Nori.colors
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = NoriType.button, color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = NoriType.small, color = c.inkSoft, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/**
 * A handful of choices as one pill that spans the width, the chosen one tinted. Icons are optional; every option
 * keeps its words so nothing has to be decoded.
 */
@Composable
fun ChoiceRow(
    options: List<Pair<ImageVector?, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(c.inkSoft.copy(alpha = 0.08f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, (icon, label) ->
            val on = i == selected
            val bg by animateColorAsState(if (on) c.accentSoft else c.accentSoft.copy(alpha = 0f))
            Row(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(role = Role.RadioButton) { onSelect(i) }
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(icon, null, tint = if (on) c.accent else c.inkSoft, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text(label, style = NoriType.chip, color = if (on) c.accent else c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A switch with its name: no icon, no hint, so a list of them stays calm. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    val c = Nori.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = NoriType.button, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        NoriSwitch(checked, onChange)
    }
}

/** A row that opens a page: icon, name and a chevron. */
@Composable
fun NavRow(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(19.dp))
        }
        Text(title, style = NoriType.button, color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
        Icon(NoriIcons.ChevronRight, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
    }
}

/** A name and a button for the one thing it does. */
@Composable
fun ActionRow(
    title: String,
    action: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = Nori.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = NoriType.button, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        PillButton(onClick = onClick, text = action, filled = false)
    }
}

/** A hairline between two blocks inside a card. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Nori.colors.hairline))
}

/** The rounded card every group of settings sits in. [padded] adds room above and below for stacked blocks. */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, padded: Boolean = false, content: @Composable () -> Unit) {
    val c = Nori.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hairline, shape)
            .padding(horizontal = 16.dp, vertical = if (padded) 18.dp else 6.dp),
        verticalArrangement = if (padded) Arrangement.spacedBy(18.dp) else Arrangement.Top,
    ) { content() }
}

/** The small heading over a card. */
@Composable
fun SettingsTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = NoriType.sectionTitle, color = Nori.colors.ink, modifier = modifier.padding(start = 4.dp, bottom = 10.dp))
}
