package app.thraize.nori.feature.updates

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.PullToRefresh
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.timeAgo
import app.thraize.nori.data.today
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.coverUrl
import org.koin.compose.viewmodel.koinViewModel

/**
 * New chapters across the library and saved shelf. One card per story, filed under the day its newest
 * chapter landed; the recent chapters of a story are chips you can tap to open directly.
 */
@Composable
fun UpdatesScreen(
    modifier: Modifier = Modifier,
    viewModel: UpdatesViewModel = koinViewModel(),
    onOpenChapter: (mangaId: String, chapterId: String) -> Unit = { _, _ -> },
    onOpenManga: (mangaId: String) -> Unit = {},
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val sections = remember(ui.items) { groupUpdates(ui.items, today()) }
    val gridState = rememberLazyGridState()
    val newCount = remember(ui.items) { ui.items.count { it.isNew } }

    PullToRefresh(
        refreshing = ui.loading || ui.refreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        indicatorTop = 60.dp,
    ) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Desk.gutter).padding(top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Updates", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.weight(1f))
            if (ui.hasNew) {
                // One quiet action instead of a sentence: "3 new" doubles as the mark-all-seen button.
                Row(
                    Modifier
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(c.accentSoft)
                        .clickable(role = Role.Button, onClickLabel = "Mark all seen", onClick = viewModel::markAllSeen)
                        .padding(start = 14.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("$newCount new", style = NoriType.chip, color = c.accent)
                    Icon(NoriIcons.Check, null, tint = c.accent, modifier = Modifier.size(15.dp))
                }
            }
            RoundIconButton(NoriIcons.Refresh, "Refresh", viewModel::refresh)
        }

        when {
            ui.loading -> UpdatesSkeleton()
            ui.emptyLibrary -> EmptyState(
                icon = NoriIcons.Library,
                title = "Your shelf is quiet",
                hint = "Add stories to your library or save chapters, and new uploads will show up here.",
                tint = c.pastels[2],
                modifier = Modifier.padding(top = 70.dp),
            )
            ui.error -> EmptyState(
                icon = NoriIcons.CloudOff,
                title = "Can't reach MangaDex",
                hint = "Check your connection and try again.",
                tint = c.pastels[5],
                modifier = Modifier.padding(top = 70.dp),
                action = { PillButton(onClick = viewModel::refresh, text = "Retry", icon = NoriIcons.Refresh) },
            )
            sections.isEmpty() -> EmptyState(
                icon = NoriIcons.Updates,
                title = "Nothing new yet",
                hint = "When a series you keep gets a new chapter, it lands here.",
                tint = c.pastels[1],
                modifier = Modifier.padding(top = 70.dp),
            )
            else -> Box(Modifier.fillMaxSize()) { LazyVerticalGrid(
                state = gridState,
                columns = Desk.wideCards(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 2.dp, bottom = Desk.bottomRoom),
                verticalArrangement = Arrangement.spacedBy(if (Desk.roomy) 14.dp else 10.dp),
            ) {
                sections.forEach { section ->
                    item(key = "h-${section.label}", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(section.label, style = NoriType.sectionTitle, color = c.ink)
                            Text("  ${section.groups.size}", style = NoriType.sectionTitle, color = c.inkSoft)
                        }
                    }
                    items(section.groups, key = { "g-${it.manga.id}" }) { group ->
                        UpdateCard(
                            modifier = Modifier.animateItem(),
                            group = group,
                            onOpenChapter = { chapterId -> onOpenChapter(group.manga.id, chapterId) },
                            onOpenManga = { onOpenManga(group.manga.id) },
                        )
                    }
                }
            }
            PageScrollbar(gridState) }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateCard(group: UpdateGroup, onOpenChapter: (String) -> Unit, onOpenManga: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val latest = group.newest.chapter
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .then(if (group.newCount > 0) Modifier.border(1.dp, c.accent.copy(alpha = 0.35f), shape) else Modifier)
            .padding(10.dp),
    ) {
        CoverImage(
            url = group.manga.coverUrl(CoverSize.Thumb256),
            seed = group.manga.id,
            contentDescription = group.manga.title,
            modifier = Modifier
                .width(62.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClickLabel = "Open story", onClick = onOpenManga),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                group.manga.title,
                style = NoriType.button,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(timeAgo(latest.publishedAt), latest.group?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = NoriType.small,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.chapters.take(MAX_CHIPS).forEachIndexed { i, item ->
                    ChapterChip(
                        label = item.chapter.label,
                        isNew = item.isNew,
                        primary = i == 0,
                        onClick = { onOpenChapter(item.chapter.id) },
                    )
                }
                val more = group.chapters.size - MAX_CHIPS
                if (more > 0) Text("+$more", style = NoriType.chip, color = c.inkSoft, modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp))
            }
        }
    }
}

/** A chapter you can open straight away. The newest one is filled; a dot marks anything unseen. */
@Composable
private fun ChapterChip(label: String, isNew: Boolean, primary: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    Row(
        Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (primary) c.accent else c.canvas)
            .then(if (primary) Modifier else Modifier.border(1.dp, c.hairline, CircleShape))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(start = if (primary) 10.dp else 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (primary) Icon(NoriIcons.Play, null, tint = c.onAccent, modifier = Modifier.size(13.dp))
        Text(label, style = NoriType.chip, color = if (primary) c.onAccent else c.ink, maxLines = 1)
        if (isNew) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (primary) c.onAccent else c.accent),
            )
        }
    }
}

@Composable
private fun UpdatesSkeleton() {
    val c = Nori.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Desk.gutter, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.padding(start = 4.dp, bottom = 2.dp).width(90.dp).height(16.dp).breathing().clip(CircleShape).background(c.pastels[4]))
        repeat(5) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).padding(10.dp),
            ) {
                Box(
                    Modifier.width(62.dp).aspectRatio(2f / 3f).breathing()
                        .clip(RoundedCornerShape(14.dp)).background(c.pastels[1]),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(13.dp).breathing().clip(CircleShape).background(c.pastels[2]))
                    Box(Modifier.fillMaxWidth(0.4f).height(10.dp).breathing().clip(CircleShape).background(c.pastels[4]))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { Box(Modifier.width(56.dp).height(28.dp).breathing().clip(CircleShape).background(c.pastels[3])) }
                    }
                }
            }
        }
    }
}

private const val MAX_CHIPS = 4
