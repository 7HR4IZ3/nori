package app.thraize.nori.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType

enum class Tab(val icon: ImageVector, val label: String) {
    Home(NoriIcons.Home, "Home"),
    Updates(NoriIcons.Updates, "Updates"),
    Explore(NoriIcons.Explore, "Explore"),
    Library(NoriIcons.Library, "Library"),
    Offline(NoriIcons.Download, "Offline"),
    You(NoriIcons.You, "You"),
}

/**
 * Floating pill dock: icons only. The selected tab gets a soft tinted bubble; a small dot marks
 * a tab with activity (e.g. downloads running). Names are kept as accessibility labels.
 */
@Composable
fun NoriDock(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    /** Tabs that show a small activity dot (e.g. downloads running). */
    badges: Set<Tab> = emptySet(),
) {
    val c = Nori.colors
    val haptics = rememberHaptics()
    Row(
        modifier
            .shadow(
                elevation = 16.dp,
                shape = CircleShape,
                ambientColor = Color.Transparent,
                spotColor = c.ink.copy(alpha = 0.18f),
            )
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            val container by animateColorAsState(
                if (isSelected) c.accentSoft else c.accentSoft.copy(alpha = 0f),
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            )
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(container)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClickLabel = tab.label,
                    ) { haptics.tick(); onSelect(tab) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = if (isSelected) c.accent else c.inkSoft,
                    modifier = Modifier.size(24.dp),
                )
                if (tab in badges) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = 9.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .padding(1.5.dp)
                            .clip(CircleShape)
                            .background(c.accent),
                    )
                }
            }
        }
    }
}

/**
 * Tablet dock: the same tabs as a vertical pill on the left, with the active tab's name spelled out.
 * On an iPad there's plenty of height, so the label costs nothing and makes the icons obvious.
 */
@Composable
fun NoriRail(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    badges: Set<Tab> = emptySet(),
) {
    val c = Nori.colors
    val haptics = rememberHaptics()
    Column(
        modifier
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(30.dp),
                ambientColor = Color.Transparent,
                spotColor = c.ink.copy(alpha = 0.18f),
            )
            .clip(RoundedCornerShape(30.dp))
            .background(c.surface)
            .border(1.dp, c.hairline, RoundedCornerShape(30.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            val container by animateColorAsState(
                if (isSelected) c.accentSoft else c.accentSoft.copy(alpha = 0f),
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            )
            Column(
                Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(container)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClickLabel = tab.label,
                    ) { haptics.tick(); onSelect(tab) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) c.accent else c.inkSoft,
                        modifier = Modifier.size(23.dp),
                    )
                    if (tab in badges) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(c.accent),
                        )
                    }
                }
                Text(
                    tab.label,
                    style = NoriType.caption,
                    color = if (isSelected) c.accent else c.inkSoft,
                    maxLines = 1,
                )
            }
        }
    }
}
