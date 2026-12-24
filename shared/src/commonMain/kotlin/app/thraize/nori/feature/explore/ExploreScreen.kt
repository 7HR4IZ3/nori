package app.thraize.nori.feature.explore

import app.thraize.nori.core.ui.leaveOnEscape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.SheetLayer
import app.thraize.nori.core.ui.components.LazyRow
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.components.PullToRefresh
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.ui.components.SourceMenu
import app.thraize.nori.core.ui.components.SourceMenuDivider
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.components.SourceSelectorButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.domain.Manga
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ExploreScreen(
    modifier: Modifier = Modifier,
    viewModel: ExploreViewModel = koinViewModel(),
    /** Above zero when the search field should have the keyboard; a higher number asks again. */
    focusSearch: Int = 0,
    onOpenManga: (Manga) -> Unit = {},
    onOpenGenres: () -> Unit = {},
    /** Bumped by a quick action ("Surprise me" from the home screen) to roll the dice. */
    surpriseSignal: Int = 0,
    /** Called once the signal has been acted on, so it never rolls again on recomposition. */
    onSurpriseHandled: () -> Unit = {},
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val gridState = rememberLazyGridState()
    val placeholders = if (Desk.roomy) 24 else 9
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val haptics = rememberHaptics()

    LaunchedEffect(focusSearch) { if (focusSearch > 0) runCatching { focus.requestFocus() } }
    // A link pasted into the search field resolves to a title: open it.
    LaunchedEffect(viewModel) { viewModel.openTitle.collect { focusManager.clearFocus(); onOpenManga(it) } }

    LaunchedEffect(surpriseSignal) {
        if (surpriseSignal > 0) {
            focusManager.clearFocus()
            haptics.tick()
            viewModel.surprise()
            onSurpriseHandled()
        }
    }

    // A dice roll found a title: open it, then clear so returning to Explore doesn't reopen it.
    LaunchedEffect(ui.surprise) {
        ui.surprise?.let {
            focusManager.clearFocus()
            onOpenManga(it)
            viewModel.clearSurprise()
        }
    }

    // A new search (a different source, sort, filter or text) starts at the top. The grid keeps its scroll state while
    // the skeleton is showing, so without this the old position is applied to the new, shorter list and it
    // appears to jump to the bottom.
    LaunchedEffect(ui.loading) { if (ui.loading) gridState.scrollToItem(0) }

    // Endless scroll: ask for more when the last few cards come into view.
    LaunchedEffect(gridState, ui.items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= ui.items.size - 6) viewModel.loadMore() }
    }
    // Starting to drag the results means the search is done: drop focus so the keyboard goes away.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }
            .collect { scrolling -> if (scrolling) focusManager.clearFocus() }
    }

    var showFilters by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    PlatformBackHandler(showSources) { showSources = false }
    // The filter sheet has an Apply button at the bottom, exactly where the dock sits: tuck the dock away.
    HideDockWhile(showFilters)
    // Genre filters, sorting and year are MangaDex's; they only apply while MangaDex is part of the search.
    val dexInScope = ui.scope.isEmpty() || SourceKind.MangaDex in ui.scope

    PullToRefresh(
        refreshing = ui.loading,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        enabled = !showFilters,
        indicatorTop = 84.dp,
    ) {
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Desk.gutter, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) {
                SearchField(
                    value = ui.query,
                    onValueChange = viewModel::setQuery,
                    focus = focus,
                    modifier = if (Desk.roomy) Modifier.widthIn(max = 720.dp) else Modifier,
                )
            }
            SourceSelectorButton(
                contentDescription = "Choose sources",
                count = ui.scope.size,
                onClick = {
                    focusManager.clearFocus()
                    showSources = !showSources
                },
            ) {
                if (ui.scope.isEmpty()) {
                    Icon(NoriIcons.Library, "All sources", tint = c.ink, modifier = Modifier.size(22.dp))
                } else {
                    SourceIcon(ui.scope.minBy { it.ordinal }, size = 26.dp, ring = false)
                }
            }
            RoundIconButton(
                icon = NoriIcons.Dice,
                contentDescription = "Surprise me",
                onClick = {
                    focusManager.clearFocus()
                    haptics.tick()
                    viewModel.surprise()
                },
            )
            RoundIconButton(
                icon = NoriIcons.Leaf,
                contentDescription = "Browse genres",
                onClick = {
                    focusManager.clearFocus()
                    onOpenGenres()
                },
            )
        }
        // Recent searches: one tap runs it again. Only while the field is empty.
        if (ui.query.isEmpty() && ui.history.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "recent-icon") { Icon(NoriIcons.Clock, "Recent searches", tint = c.inkSoft, modifier = Modifier.size(16.dp)) }
                items(ui.history, key = { "h-$it" }) { q ->
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(c.surface)
                            .border(1.dp, c.hairline, CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Search $q") { viewModel.setQuery(q) }
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(q, style = NoriType.chip, color = c.ink, maxLines = 1)
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Forget $q") { viewModel.removeFromHistory(q) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(NoriIcons.Close, "Forget $q", tint = c.inkSoft, modifier = Modifier.size(12.dp)) }
                    }
                }
                item(key = "recent-clear") {
                    Text(
                        "Clear",
                        style = NoriType.chip,
                        color = c.accent,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { viewModel.clearHistory() }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
        if (dexInScope) LazyRow(
            contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 2.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filters") {
                val active = !ui.filters.isEmpty
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(if (active) c.accentSoft else c.surface)
                        .clickable(role = Role.Button, onClickLabel = "Filters") {
                            focusManager.clearFocus()
                            showFilters = true
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(NoriIcons.Tune, null, tint = if (active) c.accent else c.inkSoft, modifier = Modifier.size(16.dp))
                    Text(
                        if (active) "Filters · ${ui.filters.count}" else "Filters",
                        style = NoriType.chip,
                        color = if (active) c.accent else c.ink,
                    )
                }
            }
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
                        .clickable(role = Role.RadioButton) {
                            focusManager.clearFocus()
                            viewModel.setSort(sort)
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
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
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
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
                title = "No results",
                hint = "Try a different title or sort.",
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
                    MangaCard(manga, ui.stats[manga.id], modifier = Modifier.animateItem(), onClick = {
                        focusManager.clearFocus()
                        onOpenManga(manga)
                    })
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

        // Filter sheet: dim the results, slide the panel up.
        // Source scope menu, under the search bar's right edge.
        AnimatedVisibility(showSources, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showSources = false },
            )
        }
        AnimatedVisibility(
            showSources,
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 76.dp, end = Desk.gutter),
            enter = fadeIn() + scaleIn(transformOrigin = TransformOrigin(1f, 0f), initialScale = 0.9f),
            exit = fadeOut(),
        ) {
            SourceMenu(label = "Search in") {
                SourceMenuRow(
                    label = "All sources",
                    selected = ui.scope.isEmpty(),
                    onClick = { viewModel.setScope(emptySet()) },
                ) { Icon(NoriIcons.Library, null, tint = c.ink, modifier = Modifier.size(22.dp)) }
                SourceMenuDivider()
                ui.sources.forEach { kind ->
                    SourceMenuRow(
                        label = kind.title,
                        selected = kind in ui.scope,
                        onClick = { viewModel.toggleScope(kind) },
                    ) { SourceIcon(kind, size = 24.dp, ring = false) }
                }
                Text(
                    "Tip: type @webtoon or pill: before a title",
                    style = NoriType.small,
                    color = c.inkSoft.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                )
            }
        }
        SheetLayer(showFilters, onDismiss = { showFilters = false }) {
            ExploreFilterSheet(
                    onDismiss = { showFilters = false },
                    initial = ui.filters,
                    tags = ui.tags,
                    allowedRatings = ui.allowedRatings,
                    onApply = {
                        showFilters = false
                        focusManager.clearFocus()
                        haptics.tick()
                        viewModel.applyFilters(it)
                    },
                )
        }
    }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    val focusManager = LocalFocusManager.current
    Row(
        modifier
            .fillMaxWidth()
            .height(if (Desk.roomy) 46.dp else 54.dp)
            .clip(CircleShape)
            .background(c.surface)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NoriIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    "Search stories",
                    style = NoriType.caption.copy(fontSize = 15.sp),
                    color = c.inkSoft,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = NoriType.caption.copy(fontSize = 15.sp, color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).leaveOnEscape(),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Clear") { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(NoriIcons.Close, "Clear", tint = c.inkSoft, modifier = Modifier.size(18.dp)) }
        }
    }
}
