package app.thraize.nori.feature.genre

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.domain.Manga
import app.thraize.nori.feature.explore.ExploreSort
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A single tag's catalogue: Explore's grid, filtered to that tag. */
@Composable
fun GenreScreen(
    tagId: String,
    title: String,
    onBack: () -> Unit,
    onOpenManga: (Manga) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GenreViewModel = koinViewModel(key = tagId, parameters = { parametersOf(tagId) }),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val gridState = rememberLazyGridState()

    LaunchedEffect(gridState, ui.items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= ui.items.size - 6) viewModel.loadMore() }
    }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
            Text(title, style = NoriType.screenTitle, color = c.ink, maxLines = 1)
        }

        LazyRow(
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ExploreSort.entries.size) { i ->
                val sort = ExploreSort.entries[i]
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

        when {
            ui.loading -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                userScrollEnabled = false,
            ) {
                items(9) { i ->
                    Box(
                        Modifier.fillMaxWidth().height(170.dp).breathing()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.pastels[i % c.pastels.size]),
                    )
                }
            }
            ui.error -> EmptyState(
                icon = NoriIcons.CloudOff,
                title = "Can't reach MangaDex",
                hint = "Check your connection and try again.",
                tint = c.pastels[5],
                modifier = Modifier.padding(top = 60.dp),
                action = { PillButton(onClick = viewModel::reload, text = "Retry", icon = NoriIcons.Refresh) },
            )
            ui.items.isEmpty() -> EmptyState(
                icon = NoriIcons.Search,
                title = "Nothing here yet",
                hint = "No titles match this tag in your languages.",
                modifier = Modifier.padding(top = 60.dp),
            )
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(ui.items, key = { it.id }) { manga ->
                    MangaCard(manga, ui.stats[manga.id], onClick = { onOpenManga(manga) })
                }
                if (ui.loadingMore) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(28.dp).breathing().clip(CircleShape).background(c.pastels[1]))
                        }
                    }
                }
            }
        }
    }
}
