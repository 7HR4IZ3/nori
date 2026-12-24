package app.thraize.nori.feature.browse

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.LazyRow
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.components.PullToRefresh
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.ui.components.SourceMenu
import app.thraize.nori.core.ui.components.SourceMenuDivider
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.components.SourceSelectorButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.domain.Manga
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * A list that loads more as you reach the bottom: a tag across every source, one source, or a Home / title-page row.
 * When more than one source can contribute, a source picker sits at the top right (All by default).
 */
@Composable
fun BrowseScreen(
    spec: BrowseSpec,
    onBack: () -> Unit,
    onOpenManga: (Manga) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = koinViewModel(key = "browse:${spec.hashCode()}", parameters = { parametersOf(spec) }),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val gridState = rememberLazyGridState()
    val placeholders = if (Desk.roomy) 24 else 9
    var showSources by remember { mutableStateOf(false) }
    PlatformBackHandler(showSources) { showSources = false }
    HideDockWhile(showSources)

    // Reaching the last few titles asks for the next page, and keeps asking until the sources run out.
    LaunchedEffect(gridState, ui.items.size, ui.endReached) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= ui.items.size - 8) viewModel.loadMore() }
    }

    PullToRefresh(
        refreshing = ui.loading,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        enabled = !showSources,
        indicatorTop = 64.dp,
    ) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = if (Desk.roomy) Desk.gutter else 16.dp, end = Desk.gutter, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
                Text(spec.title, style = NoriType.screenTitle, color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
                if (viewModel.sources.size > 1) {
                    SourceSelectorButton(
                        contentDescription = "Choose sources",
                        count = ui.scope.size,
                        onClick = { showSources = !showSources },
                    ) {
                        if (ui.scope.isEmpty()) {
                            Icon(NoriIcons.Library, "All sources", tint = c.ink, modifier = Modifier.size(22.dp))
                        } else {
                            SourceIcon(ui.scope.minBy { it.ordinal }, size = 26.dp, ring = false)
                        }
                    }
                }
            }

            if (viewModel.sorts.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 2.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(viewModel.sorts.size) { i ->
                        val sort = viewModel.sorts[i]
                        val on = sort == ui.sort
                        Text(
                            sort.label,
                            style = NoriType.chip,
                            color = if (on) c.onAccent else c.ink,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (on) c.accent else c.accentSoft)
                                .clickable(role = Role.RadioButton) { viewModel.setSort(sort) }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            when {
                ui.loading -> LazyVerticalGrid(
                    columns = Desk.covers(),
                    contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 18.dp, bottom = Desk.bottomRoom),
                    horizontalArrangement = Arrangement.spacedBy(Desk.cardGap),
                    verticalArrangement = Arrangement.spacedBy(Desk.rowGap),
                    userScrollEnabled = false,
                ) {
                    items(placeholders) { i ->
                        Box(
                            Modifier.fillMaxWidth().then(if (Desk.roomy) Modifier.aspectRatio(2f / 3f) else Modifier.height(170.dp)).breathing()
                                .clip(RoundedCornerShape(16.dp))
                                .background(c.pastels[i % c.pastels.size]),
                        )
                    }
                }
                ui.error -> EmptyState(
                    icon = NoriIcons.CloudOff,
                    title = "Can't load this right now",
                    hint = "Check your connection and try again.",
                    tint = c.pastels[5],
                    modifier = Modifier.padding(top = 60.dp),
                    action = { PillButton(onClick = viewModel::reload, text = "Retry", icon = NoriIcons.Refresh) },
                )
                ui.items.isEmpty() -> EmptyState(
                    icon = NoriIcons.Search,
                    title = "Nothing here yet",
                    hint = "No titles found in the chosen sources.",
                    modifier = Modifier.padding(top = 60.dp),
                )
                else -> Box(Modifier.fillMaxSize()) { LazyVerticalGrid(
                    state = gridState,
                    columns = Desk.covers(),
                    contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 18.dp, bottom = Desk.bottomRoom),
                    horizontalArrangement = Arrangement.spacedBy(Desk.cardGap),
                    verticalArrangement = Arrangement.spacedBy(Desk.rowGap),
                ) {
                    items(ui.items, key = { it.id }) { manga ->
                        MangaCard(manga, ui.stats[manga.id], modifier = Modifier.animateItem(), onClick = { onOpenManga(manga) })
                    }
                    if (ui.loadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(28.dp).breathing().clip(CircleShape).background(c.pastels[1]))
                            }
                        }
                    }
                }
                PageScrollbar(gridState) }
            }
        }

        // The source picker: tap outside to close.
        AnimatedVisibility(showSources, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showSources = false },
            )
        }
        AnimatedVisibility(
            showSources,
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 64.dp, end = Desk.gutter),
            enter = fadeIn() + scaleIn(transformOrigin = TransformOrigin(1f, 0f), initialScale = 0.9f),
            exit = fadeOut(),
        ) {
            SourceMenu(label = "Show from") {
                SourceMenuRow(
                    label = "All sources",
                    selected = ui.scope.isEmpty(),
                    onClick = { viewModel.setScope(emptySet()) },
                ) { Icon(NoriIcons.Library, null, tint = c.ink, modifier = Modifier.size(22.dp)) }
                SourceMenuDivider()
                viewModel.sources.forEach { kind ->
                    SourceMenuRow(
                        label = kind.title,
                        selected = kind in ui.scope,
                        onClick = { viewModel.toggleScope(kind) },
                    ) { SourceIcon(kind, size = 24.dp, ring = false) }
                }
            }
        }
    }
    }
}
