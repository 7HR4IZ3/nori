package app.thraize.nori.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.coverUrl

/** How wide the sidebar is in a window [windowWidth] wide: with names where there is room, icons only where there isn't. */
fun sidebarWidth(windowWidth: Dp): Dp = if (windowWidth >= 1100.dp) 220.dp else 76.dp

/** The story you were last reading, offered at the foot of the sidebar. */
class ContinueReading(val manga: Manga, val chapterLabel: String, val onClick: () -> Unit)

/** The computer app's navigation: always at the left edge, except while reading. */
@Composable
fun NoriSidebar(
    width: Dp,
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    badges: Set<Tab> = emptySet(),
    continueReading: ContinueReading? = null,
) {
    val c = Nori.colors
    val names = width > 100.dp
    Row(modifier.width(width).fillMaxHeight().background(c.surface)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = if (names) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            Wordmark(Modifier.padding(start = if (names) 12.dp else 0.dp, bottom = 18.dp), short = !names)
            Tab.entries.forEach { tab ->
                SidebarItem(tab, tab == selected, names, tab in badges) { onSelect(tab) }
            }
            Spacer(Modifier.weight(1f))
            if (continueReading != null) ContinueCard(continueReading, names)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.hairline))
    }
}

@Composable
private fun SidebarItem(tab: Tab, selected: Boolean, names: Boolean, badge: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val tint = if (selected) c.accent else if (hovered) c.ink else c.inkSoft
    val fill by animateFloatAsState(if (hovered && !selected) 0.08f else 0f)
    Tooltip(tab.label, source, enabled = !names, side = TooltipSide.End) {
        Row(
            Modifier
                .then(if (names) Modifier.fillMaxWidth() else Modifier.width(48.dp))
                .height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) c.accentSoft else c.inkSoft.copy(alpha = fill))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(source, indication = null, role = Role.Tab, onClickLabel = tab.label, onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (names) Arrangement.spacedBy(14.dp) else Arrangement.Center,
        ) {
            Box {
                Icon(tab.icon, tab.label, tint = tint, modifier = Modifier.size(21.dp))
                if (badge) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(c.accent))
            }
            if (names) Text(tab.label, style = NoriType.button, color = if (selected) c.accent else c.ink, maxLines = 1)
        }
    }
}

@Composable
private fun ContinueCard(item: ContinueReading, names: Boolean) {
    val c = Nori.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Tooltip("Continue ${item.manga.title}", source, enabled = !names, side = TooltipSide.End) {
        Row(
            Modifier
                .then(if (names) Modifier.fillMaxWidth() else Modifier.width(48.dp))
                .clip(shape)
                .background(if (names) c.canvas else Color.Transparent)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(source, indication = null, role = Role.Button, onClickLabel = "Continue reading", onClick = item.onClick)
                .padding(if (names) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.width(if (names) 42.dp else 48.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                CoverImage(item.manga.coverUrl(CoverSize.Thumb256), item.manga.id, Modifier.matchParentSize())
                if (hovered || !names) {
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = if (hovered) 0.5f else 0.25f)))
                    Icon(NoriIcons.Play, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (names) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Continue", style = NoriType.small, color = c.accent, maxLines = 1)
                    Text(item.manga.title, style = NoriType.cardTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.chapterLabel, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
