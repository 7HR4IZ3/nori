package app.thraize.nori.core.ui.components

import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.onRightClick
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.LocalTitleMenu
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.ratingText
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import app.thraize.nori.domain.coverUrl

fun MangaStatus.label(): String = when (this) {
    MangaStatus.Ongoing -> "Ongoing"
    MangaStatus.Completed -> "Completed"
    MangaStatus.Hiatus -> "Hiatus"
    MangaStatus.Cancelled -> "Cancelled"
    MangaStatus.Unknown -> ""
}

/** A source's mark: its colour and a single glyph. Drawn in the app, so there are no logos to fetch or ship. */
private data class SourceMark(val color: Color, val glyph: String)

private fun SourceKind.mark(): SourceMark = when (this) {
    SourceKind.MangaDex -> SourceMark(Color(0xFFE0713A), "D")
    SourceKind.MangaPlus -> SourceMark(Color(0xFFD32F4A), "+")
    SourceKind.Webtoon -> SourceMark(Color(0xFF14A557), "W")
    SourceKind.MangaPill -> SourceMark(Color(0xFF8A5CF5), "P")
    SourceKind.WeebCentral -> SourceMark(Color(0xFF2F7DF6), "C")
    SourceKind.Local -> SourceMark(Color(0xFF5B6472), "F")
    SourceKind.NHentai -> SourceMark(Color(0xFFED2553), "N")
    SourceKind.OmegaScans -> SourceMark(Color(0xFF1F1F27), "Ω")
}

/** The source of a title as a tiny round icon (say what it is with [contentDescription] for screen readers). */
@Composable
fun SourceIcon(kind: SourceKind, modifier: Modifier = Modifier, size: Dp = 16.dp, ring: Boolean = true) {
    val mark = kind.mark()
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(mark.color)
            // The white ring keeps the icon legible over cover art; on a plain surface it is just noise.
            .then(if (ring) Modifier.border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape) else Modifier)
            .semantics { contentDescription = kind.title },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            mark.glyph,
            color = Color.White,
            style = NoriType.chip.copy(fontSize = (size.value * 0.58f).sp, lineHeight = (size.value * 0.58f).sp),
            maxLines = 1,
        )
    }
}

/** The title's own source icon, then small overlapping icons for the other sources that carry it too. */
@Composable
fun SourceStack(main: SourceKind, others: List<SourceKind>, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        SourceIcon(main, size = 17.dp)
        others.take(3).forEach { kind ->
            // Overlap the icons with a negative offset (negative padding is not allowed).
            SourceIcon(kind, Modifier.offset(x = (-5).dp), size = 14.dp)
        }
    }
}

/** Cover + rating badge + 2-line title. Width comes from the caller's [modifier]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaCard(
    manga: Manga,
    stats: MangaStats?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Optional small line under the title (e.g. "Ch. 12"). */
    subtitle: String? = null,
    /** Chapters not read yet, shown as a small badge when above zero. */
    unread: Int = 0,
    /** Long press (e.g. to organise the title on the shelf). */
    onLongClick: (() -> Unit)? = null,
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(16.dp)
    // Holding a title opens the shared title menu, unless the caller wants the hold for something else.
    val menu = LocalTitleMenu.current
    val haptics = rememberHaptics()
    val onHold = onLongClick ?: menu?.let { m -> { haptics.soft(); m.show(manga) } }
    // Pressing a cover sinks it a little, and it springs back on release.
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f))
    // A mouse over it lifts the cover: the picture grows inside its frame, and the edge takes the accent.
    val desktop = LocalDesktop.current
    val hovered by press.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (hovered && desktop) 1f else 0f, tween(160))
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onRightClick(desktop && onHold != null) { onHold?.invoke() }
            .then(if (desktop) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .combinedClickable(interactionSource = press, indication = null, role = Role.Button, onClick = onClick, onLongClick = onHold),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(8.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.16f))
                .clip(shape)
                .border(if (hovered && desktop) 1.5.dp else 1.dp, if (hovered && desktop) c.accent else c.hairline, shape),
        ) {
            CoverImage(
                url = manga.coverUrl(CoverSize.Medium512),
                seed = manga.id,
                contentDescription = manga.title,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1f + 0.05f * lift; scaleY = 1f + 0.05f * lift },
            )
            // The frame again, over the picture that grew past it.
            if (desktop && hovered) Box(Modifier.fillMaxSize().border(1.5.dp, c.accent, shape))
            SourceStack(manga.source, manga.alsoOn, Modifier.align(Alignment.BottomStart).padding(7.dp))
            if (unread > 0) {
                Text(
                    if (unread > 99) "99+" else "$unread",
                    style = NoriType.chip,
                    color = c.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(c.accent)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            // What a right click opens, for whoever doesn't think to try one.
            if (desktop && hovered && onHold != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(7.dp).size(30.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.94f))
                        .clickable(role = Role.Button, onClickLabel = "More", onClick = onHold),
                    contentAlignment = Alignment.Center,
                ) { Icon(NoriIcons.More, "More", tint = c.ink, modifier = Modifier.size(18.dp)) }
            }
            stats?.rating?.let { rating ->
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(c.surface.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NoriIcons.Star, null, tint = c.star, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(ratingText(rating), style = NoriType.chip, color = c.ink)
                }
            }
        }
        Text(
            manga.title,
            style = if (Desk.roomy) NoriType.cardTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp) else NoriType.cardTitle,
            color = c.ink,
            // Always two lines tall: a long title scrolling into view in a row must not change the row's height.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = NoriType.small,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun StatChip(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, style = NoriType.chip, color = Nori.colors.ink)
    }
}

@Composable
fun statusColor(status: MangaStatus): Color {
    val c = Nori.colors
    return when (status) {
        MangaStatus.Ongoing -> c.statusOngoing
        MangaStatus.Completed -> c.statusCompleted
        MangaStatus.Hiatus -> c.statusHiatus
        MangaStatus.Cancelled -> c.statusCancelled
        MangaStatus.Unknown -> c.inkSoft.copy(alpha = 0.4f)
    }
}

@Composable
fun StatusDot(status: MangaStatus) {
    Box(
        Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(statusColor(status))
            .semantics { contentDescription = status.label() },
    )
}

/** Small rounded label, e.g. a genre. */
@Composable
fun TagChip(text: String, tint: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = NoriType.chip,
        color = Nori.colors.ink,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(tint)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Pill button: filled (accent) or soft. Icon, text, or both. */
@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
) {
    val c = Nori.colors
    val container = if (filled) c.accent else c.accentSoft
    val content = if (filled) c.onAccent else c.accent
    Row(
        modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(if (enabled) container else c.inkSoft.copy(alpha = 0.15f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, text, tint = content, modifier = Modifier.size(20.dp))
        if (icon != null && text != null) Spacer(Modifier.width(8.dp))
        if (text != null) Text(text, style = NoriType.button, color = content, maxLines = 1)
    }
}

/** Icon in a pastel circle, a short line, an optional hint and action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tint: Color = Nori.colors.pastels[1],
    action: (@Composable () -> Unit)? = null,
) {
    val c = Nori.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(title, style = NoriType.sectionTitle, color = c.ink, textAlign = TextAlign.Center)
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, style = NoriType.caption, color = c.inkSoft, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(22.dp))
            action()
        }
    }
}

/** Compact segmented control. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(c.inkSoft.copy(alpha = 0.10f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                style = NoriType.chip,
                color = if (on) c.accent else c.inkSoft,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) c.surface else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}


/**
 * A row of equal tiles, each an icon with a one-word caption; the chosen one is tinted.
 * Used for every multiple-choice setting so choices read at a glance.
 */
@Composable
fun OptionTiles(
    options: List<Pair<ImageVector, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, (icon, label) ->
            val on = i == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(shape)
                    .background(if (on) c.accentSoft else c.canvas)
                    .border(if (on) 1.5.dp else 1.dp, if (on) c.accent else c.hairline, shape)
                    .clickable(role = Role.RadioButton, onClickLabel = label) { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, null, tint = if (on) c.accent else c.inkSoft, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(6.dp))
                Text(label, style = NoriType.small, color = if (on) c.accent else c.inkSoft, maxLines = 1)
            }
        }
    }
}

/** Small, quiet label above a group of options. */
@Composable
fun OptionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = NoriType.small.copy(letterSpacing = 1.2.sp),
        color = Nori.colors.inkSoft,
        modifier = modifier.padding(bottom = 8.dp),
    )
}
