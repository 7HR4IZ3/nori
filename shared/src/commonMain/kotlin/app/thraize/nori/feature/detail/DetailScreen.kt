package app.thraize.nori.feature.detail

import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.Segmented
import app.thraize.nori.core.ui.components.CoverWash
import app.thraize.nori.core.ui.onRightClick
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.SheetLayer
import app.thraize.nori.core.ui.components.LazyRow
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.data.ChapterElsewhere
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.LocalLandscape
import app.thraize.nori.core.ui.LocalWide
import app.thraize.nori.core.ui.horizontalSafeArea
import app.thraize.nori.core.ui.components.PullToRefresh
import app.thraize.nori.data.Recommendation
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.NoriDialog
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.ProgressRing
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.StatChip
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.util.timeAgo
import app.thraize.nori.core.ui.components.SourceMenu
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.components.SourceSelectorButton
import app.thraize.nori.core.ui.components.StatusDot
import app.thraize.nori.core.ui.components.TagChip
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.components.label
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.compactCount
import app.thraize.nori.core.util.ratingText
import app.thraize.nori.domain.Chapter
import app.thraize.nori.data.today
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.AllLanguages
import app.thraize.nori.domain.MangaLanguage
import app.thraize.nori.domain.MangaLanguages
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import app.thraize.nori.domain.languageSelection
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    mangaId: String,
    onBack: () -> Unit,
    onRead: (chapterId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenManga: (mangaId: String) -> Unit = {},
    /** A tag was tapped: show more titles with it. */
    onOpenTag: (MangaTag) -> Unit = {},
    /** The source label was tapped: show more titles from that source. */
    onOpenSource: (SourceKind) -> Unit = {},
    /** The arrow on "More like this": the whole list as a page, with more loading below it. */
    onOpenSimilar: (BrowseSpec) -> Unit = {},
    /** "Read on <source>" from the chapter menu: that source's copy of this chapter. */
    onReadElsewhere: (mangaId: String, chapterId: String) -> Unit = { _, _ -> },
    viewModel: DetailViewModel = koinViewModel(key = mangaId, parameters = { parametersOf(mangaId) }),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val listState = rememberLazyListState()
    var removeChapter by remember { mutableStateOf<ChapterRow?>(null) }
    // The menu that opens when a chapter is held down, the details dialog it can lead to, and merged parts shown in place.
    var menuRow by remember { mutableStateOf<ChapterRow?>(null) }
    var detailsOf by remember { mutableStateOf<ChapterRow?>(null) }
    var blockGroupAsk by remember { mutableStateOf<String?>(null) }
    var expandedParts by remember { mutableStateOf(setOf<String>()) }
    var elsewhere by remember { mutableStateOf<List<ChapterElsewhere>>(emptyList()) }
    // First page of the held chapter, for the menu's preview; null while it loads (or if it can't be reached).
    var preview by remember { mutableStateOf<String?>(null) }
    var previewPending by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    LaunchedEffect(menuRow?.chapter?.id) {
        elsewhere = emptyList()
        preview = null
        val row = menuRow ?: return@LaunchedEffect
        previewPending = true
        launch {
            preview = viewModel.previewOf(row.chapter)
            previewPending = false
        }
        elsewhere = viewModel.elsewhere(row.chapter)
    }
    var removeAll by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showLanguages by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    PlatformBackHandler(showSources) { showSources = false }
    /** With two panes: the right one shows similar titles instead of the chapters. */
    var showMore by rememberSaveable { mutableStateOf(false) }
    val supportsLanguages = ui.manga?.source == SourceKind.MangaDex

    // Multi-select: long-press a chapter (or tap "Select") to pick several, then save or remove them together.
    var selectMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    /** What was already selected when a drag began; the dragged range is added on top of it. */
    var dragBase by remember { mutableStateOf(setOf<String>()) }
    val rowsNow by rememberUpdatedState(ui.rows)
    val scope = rememberCoroutineScope()
    fun exitSelect() { selectMode = false; selected = emptySet() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    fun toggleAll() { selected = if (selected.size == ui.rows.size) emptySet() else ui.rows.map { it.chapter.id }.toSet() }
    PlatformBackHandler(selectMode) { exitSelect() }
    // Sheets, dialogs and the selection bar need the whole bottom edge: tuck the dock away meanwhile.
    HideDockWhile(selectMode || showLanguages || showSources || removeAll || removeChapter != null || menuRow != null || detailsOf != null)

    // The floating top bar turns solid once the hero scrolls away, so it never sits over text.
    val pastHero by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 520 } }
    val barAlpha by animateFloatAsState(if (pastHero || selectMode) 1f else 0f)

    // The chapters and everything that acts on them: the end of the page on a phone, a column of its own on a computer.
    val chapterItems: LazyListScope.() -> Unit = {
        item(key = "chapters-header") {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Chapters",
                        style = NoriType.sectionTitle,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (ui.rows.isNotEmpty()) {
                        Text("  ${ui.rows.size}", style = NoriType.sectionTitle, color = c.inkSoft, maxLines = 1)
                    }
                }
                // Only MangaDex lets you pick a chapter language; every other source serves its own edition.
                if (supportsLanguages) {
                    LanguageButton(
                        language = languageSelection(ui.languages),
                        onClick = { showLanguages = true },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                RoundIconButton(
                    icon = NoriIcons.Sort,
                    contentDescription = if (ui.descending) "Newest first" else "Oldest first",
                    onClick = viewModel::toggleSort,
                )
            }
        }

        if (ui.offline) {
            item(key = "offline") {
                Row(
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.pastels[4])
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(NoriIcons.CloudOff, null, tint = c.ink, modifier = Modifier.size(20.dp))
                    Text("Offline: showing saved chapters", style = NoriType.chip, color = c.ink)
                }
            }
        }

        if (ui.rows.isNotEmpty() && !ui.offline) {
            item(key = "save-bar") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { ActionChip("Select", NoriIcons.SelectAll) { selectMode = true } }
                    item { ActionChip("Save all", NoriIcons.Download, viewModel::saveAll) }
                    item { ActionChip("Save unread", NoriIcons.Download, viewModel::saveUnread) }
                    item { ActionChip("Next 10", NoriIcons.Download) { viewModel.saveNext(10) } }
                    if (ui.savedCount > 0) {
                        item { ActionChip("Remove saved", NoriIcons.Trash) { removeAll = true } }
                    }
                }
            }
        }

        when {
            ui.loadingChapters -> items(5, key = { "sk$it" }) { ChapterSkeleton() }
            ui.rows.isEmpty() -> item(key = "none") {
                val alternatives = ui.alternatives
                val here = ui.manga?.source?.title ?: "this source"
                EmptyState(
                    icon = NoriIcons.Library,
                    title = "Nothing to read here",
                    hint = if (alternatives.isNotEmpty()) {
                        "$here has no free chapters in your language, but the same title is available elsewhere."
                    } else {
                        "$here has no free chapters in your language. The title may be licensed or removed."
                    },
                    tint = c.pastels[4],
                    modifier = Modifier.padding(vertical = 28.dp),
                    action = alternatives.takeIf { it.isNotEmpty() }?.let { found ->
                        {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                found.forEach { match ->
                                    PillButton(
                                        onClick = { onOpenManga(match.id) },
                                        text = "Read on ${match.source.title}",
                                        icon = NoriIcons.Play,
                                    )
                                }
                            }
                        }
                    },
                )
            }
            else -> {
                // A merged chapter can be opened up to show its parts right under it.
                val entries = ui.rows.flatMap { row ->
                    listOf(row to false) + if (row.chapter.id in expandedParts) row.partRows.map { it to true } else emptyList()
                }
                items(entries, key = { (row, isPart) -> if (isPart) "part:${row.chapter.id}" else row.chapter.id }) { (row, isPart) ->
                    Box(Modifier.animateItem()) {
                    ChapterItem(
                        row = row,
                        isPart = isPart,
                        selectMode = selectMode,
                        isSelected = !isPart && row.chapter.id in selected,
                        onClick = {
                            when {
                                selectMode -> if (!isPart) toggle(row.chapter.id)
                                else -> onRead(row.chapter.id)
                            }
                        },
                        onDownload = { viewModel.download(row) },
                        onRemove = { removeChapter = row },
                        onCancel = { viewModel.removeDownload(row) },
                        onRetry = viewModel::retryDownloads,
                        onMenu = if (isPart || selectMode) null else ({ menuRow = row }),
                    )
                    }
                }
            }
        }
    }

    val selectable = Modifier.dragSelect(
        selecting = selectMode,
        listState = listState,
        scope = scope,
        zoneWidth = 96.dp,
        edge = 110.dp,
        topEdgeExtra = 70.dp, // the solid top bar covers the first rows
        rowIndexForKey = { key -> rowsNow.indexOfFirst { it.chapter.id == key } },
        onBegin = { selectMode = true; dragBase = selected },
        onLongPress = { index ->
            haptics.soft()
            rowsNow.getOrNull(index)?.let { menuRow = it }
        },
        onRange = { anchor, current ->
            val lo = minOf(anchor, current)
            val hi = maxOf(anchor, current)
            selected = dragBase + rowsNow.subList(lo, hi + 1).map { it.chapter.id }
        },
    )

    PullToRefresh(
        refreshing = ui.loadingChapters,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        enabled = !selectMode,
        indicatorTop = 64.dp,
    ) {
    BoxWithConstraints(Modifier.fillMaxSize().background(c.canvas).horizontalSafeArea()) {
        val manga = ui.manga
        val panes = LocalDesktop.current && maxWidth >= TWO_PANES
        val storyWidth = if (maxWidth >= 1200.dp) 380.dp else 320.dp
        when {
            ui.error -> EmptyState(
                icon = NoriIcons.CloudOff,
                title = "Couldn't load this story",
                hint = "Check your connection and try again.",
                tint = c.pastels[5],
                modifier = Modifier.align(Alignment.Center),
                action = { PillButton(onClick = viewModel::load, text = "Retry", icon = NoriIcons.Refresh) },
            )
            manga == null && panes -> DetailSkeleton()
            manga == null -> Box(Modifier.fillMaxSize().breathing().background(c.pastels[1]))
            panes -> Row(Modifier.fillMaxSize()) {
                StoryPane(
                    ui = ui,
                    manga = manga,
                    onBack = onBack,
                    onRead = onRead,
                    onToggleLibrary = viewModel::toggleLibrary,
                    onOpenTag = onOpenTag,
                    onOpenSource = onOpenSource,
                    onSwitchSource = if (ui.alternatives.isNotEmpty() || ui.otherSourcesExist) ({ showSources = true; viewModel.openSourceMenu() }) else null,
                    modifier = Modifier.width(storyWidth),
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(c.hairline))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val hasMore = ui.similar.isNotEmpty() || ui.recommendationsAvailable
                    if (selectMode) {
                        SelectionBar(selected.size, onCancel = ::exitSelect, onAll = ::toggleAll)
                    } else if (hasMore) {
                        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 8.dp)) {
                            Segmented(listOf("Chapters", "More like this"), if (showMore) 1 else 0, { showMore = it == 1 })
                        }
                    }
                    if (showMore && hasMore && !selectMode) {
                        MoreLikeThis(ui, onOpenManga, viewModel::loadRecommendations) { onOpenSimilar(BrowseSpec.Search(it.title)) }
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(
                                Modifier.fillMaxSize().then(selectable),
                                state = listState,
                                contentPadding = PaddingValues(bottom = if (selectMode) 110.dp else 48.dp),
                                content = chapterItems,
                            )
                            PageScrollbar(listState)
                        }
                    }
                }
            }
            else -> LazyColumn(
                Modifier
                    .fillMaxHeight()
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .then(selectable),
                state = listState,
                // The tab dock floats over the bottom (the selection bar takes its place while selecting), so leave room under the last row.
                contentPadding = PaddingValues(
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                        if (selectMode) 110.dp else if (LocalWide.current) 48.dp else 140.dp,
                ),
            ) {
                item(key = "hero") {
                    Box(Modifier.fillMaxWidth().height(if (LocalLandscape.current) 250.dp else 430.dp)) {
                        CoverImage(
                            url = manga.coverUrl(CoverSize.Original),
                            seed = manga.id,
                            contentDescription = manga.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.5f to Color.Transparent,
                                    0.92f to c.canvas,
                                    1f to c.canvas,
                                ),
                            ),
                        )
                        Column(
                            Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(manga.title, style = NoriType.screenTitle, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (manga.authors.isNotEmpty()) {
                                Text(manga.authors.joinToString(", "), style = NoriType.caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                item(key = "stats") {
                    Row(
                        Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ui.stats?.rating?.let { StatChip(NoriIcons.Star, ratingText(it), c.star) }
                        ui.stats?.follows?.let { StatChip(NoriIcons.Heart, compactCount(it), c.statusCancelled) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusDot(manga.status)
                            val label = manga.status.label()
                            if (label.isNotEmpty()) Text(label, style = NoriType.chip, color = c.ink)
                        }
                        manga.year?.let { Text("$it", style = NoriType.chip, color = c.inkSoft) }
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = "More from ${manga.source.title}") { onOpenSource(manga.source) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            SourceIcon(manga.source, size = 16.dp)
                            Text(manga.source.title, style = NoriType.chip, color = c.inkSoft)
                            Icon(NoriIcons.ChevronRight, null, tint = c.inkSoft, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                ui.cadence?.let { cadence ->
                    item(key = "cadence") {
                        Row(
                            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(NoriIcons.Clock, null, tint = c.inkSoft, modifier = Modifier.size(15.dp))
                            Text(cadence.describe(today()), style = NoriType.small, color = c.inkSoft)
                        }
                    }
                }

                if (manga.tags.isNotEmpty()) {
                    item(key = "tags") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(manga.tags.take(8), key = { it.id }) { tag ->
                                TagChip(
                                    tag.name,
                                    c.pastels[(tag.id.hashCode() and Int.MAX_VALUE) % c.pastels.size],
                                    onClick = { onOpenTag(tag) },
                                )
                            }
                        }
                    }
                }

                if (manga.description.isNotBlank()) {
                    item(key = "description") {
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                            Text(
                                manga.description.trim(),
                                style = NoriType.body,
                                color = c.ink.copy(alpha = 0.85f),
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (expanded) "Less" else "More",
                                style = NoriType.chip,
                                color = c.accent,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { expanded = !expanded }
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                }

                item(key = "actions") {
                    Row(
                        Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReadButton(ui, onRead, Modifier.weight(1f))
                        LibraryButton(ui.inLibrary, viewModel::toggleLibrary)
                    }
                }

                if (ui.similar.isNotEmpty()) {
                    item(key = "similar") {
                        SimilarRail(
                            ui.similar, onOpenManga,
                            onMore = {
                                val tag = manga.tags.firstOrNull { it.group.equals("genre", ignoreCase = true) } ?: manga.tags.firstOrNull()
                                onOpenSimilar(
                                    BrowseSpec.Section(
                                        id = "similar", title = "More like this", items = ui.similar,
                                        like = tag?.let { BrowseSpec.Tag(it.name, it.id) }, exclude = manga.id,
                                    ),
                                )
                            },
                        )
                    }
                }

                if (ui.recommendationsAvailable) {
                    item(key = "recs") {
                        RecommendationsRow(
                            items = ui.recommendations,
                            loading = ui.loadingRecommendations,
                            onLoad = viewModel::loadRecommendations,
                            onPick = { onOpenSimilar(BrowseSpec.Search(it.title)) },
                        )
                    }
                }

                chapterItems()
            }
        }

        // Top bar: transparent over the hero, solid (with the title) once you scroll. With two panes it has nothing to cover.
        if (!panes || manga == null) Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(c.canvas.copy(alpha = barAlpha), c.canvas.copy(alpha = barAlpha))))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectMode && !panes) {
                RoundIconButton(NoriIcons.Close, "Cancel selection", ::exitSelect)
                Text(
                    if (selected.isEmpty()) "Tap or drag to select" else "${selected.size} selected",
                    style = NoriType.sectionTitle,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                RoundIconButton(
                    icon = NoriIcons.SelectAll,
                    contentDescription = "Select all",
                    onClick = ::toggleAll,
                )
            } else {
                RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
                Text(
                    ui.manga?.title.orEmpty(),
                    style = NoriType.sectionTitle,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).alpha(barAlpha),
                )
                val current = ui.manga
                if (current != null && (ui.alternatives.isNotEmpty() || ui.otherSourcesExist)) {
                    SourceSelectorButton(
                        contentDescription = "Switch source",
                        onClick = {
                            showSources = !showSources
                            // The other sources are searched now, the first time the menu opens, not when the title loads.
                            if (showSources) viewModel.openSourceMenu()
                        },
                    ) {
                        SourceIcon(current.source, size = 26.dp, ring = false)
                    }
                }
            }
        }

        // Source dropdown, anchored under the top-right control.
        AnimatedVisibility(showSources, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showSources = false },
            )
        }
        val menuManga = ui.manga
        AnimatedVisibility(
            showSources && menuManga != null,
            if (panes) Modifier.align(Alignment.TopStart).padding(top = 66.dp, start = 24.dp) else Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 62.dp, end = 16.dp),
            enter = fadeIn() + scaleIn(transformOrigin = TransformOrigin(if (panes) 0f else 1f, 0f), initialScale = 0.9f),
            exit = fadeOut(),
        ) {
            if (menuManga != null) {
                SourceMenu(label = "Read from") {
                    (listOf(menuManga) + ui.alternatives).forEach { item ->
                        val active = item.id == menuManga.id
                        SourceMenuRow(
                            label = item.source.title,
                            selected = active,
                            enabled = !active,
                            detail = ui.availability[item.id]?.let { a ->
                                when {
                                    a.failed -> "Couldn't check"
                                    a.chapters == null -> "Checking…"
                                    a.chapters == 0 -> "No chapters"
                                    else -> listOfNotNull(
                                        "${a.chapters} chapters",
                                        timeAgo(a.newestAt)?.let { "newest $it ago" },
                                    ).joinToString(" · ")
                                }
                            } ?: "Checking…",
                            onClick = {
                                showSources = false
                                onOpenManga(item.id)
                            },
                        ) { SourceIcon(item.source, size = 24.dp, ring = false) }
                    }
                    // The search is done when the menu opens: say so while it runs, and when it found nothing.
                    if (!ui.alternativesLoaded) {
                        SourceMenuRow(label = "Looking on other sources…", selected = false, enabled = false, onClick = {}) {
                            Icon(NoriIcons.Refresh, null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
                        }
                    } else if (ui.alternatives.isEmpty()) {
                        SourceMenuRow(label = "Not found on other sources", selected = false, enabled = false, onClick = {}) {
                            Icon(NoriIcons.Close, null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        // The chapter menu (hold a chapter): dim the page, slide the sheet up from the bottom.
        // Kept after the row is gone so the sheet slides out with its content instead of collapsing.
        var lastMenuRow by remember { mutableStateOf<ChapterRow?>(null) }
        if (menuRow != null) lastMenuRow = menuRow
        SheetLayer(menuRow != null, onDismiss = { menuRow = null }, atPointer = true) {
            lastMenuRow?.let { row ->
                ChapterMenuSheet(
                    row = row,
                    continuingHere = ui.resume?.let { r -> r.continuing && row.all.any { it.id == r.chapterId } } == true,
                    partsShown = row.chapter.id in expandedParts,
                    elsewhere = elsewhere,
                    preview = preview,
                    previewPending = previewPending,
                    onDismiss = { menuRow = null },
                    onRead = { onRead(row.chapter.id) },
                    onStartOver = { viewModel.startOver(row.chapter); onRead(row.chapter.id) },
                    onToggleRead = { viewModel.markRead(setOf(row.chapter.id), read = !row.read) },
                    onReadUpTo = { viewModel.readUpTo(row) },
                    onSave = { viewModel.download(row) },
                    onCancel = { viewModel.removeDownload(row) },
                    onRetry = viewModel::retryDownloads,
                    onRemove = { removeChapter = row },
                    onSaveNext = { viewModel.saveFrom(row, 5) },
                    onSelect = { selectMode = true; selected = setOf(row.chapter.id) },
                    onToggleParts = {
                        expandedParts = if (row.chapter.id in expandedParts) expandedParts - row.chapter.id else expandedParts + row.chapter.id
                    },
                    onReadElsewhere = { e -> onReadElsewhere(e.manga.id, e.chapter.id) },
                    onDetails = { detailsOf = row },
                    onBlockGroup = if (row.chapter.source == SourceKind.MangaDex) ({ blockGroupAsk = row.chapter.group }) else null,
                )
            }
        }

        // Language picker: dim the page, slide the sheet up from the bottom.
        SheetLayer(showLanguages, onDismiss = { showLanguages = false }) {
            NoriSheet(onDismiss = { showLanguages = false }) {
                LanguagePicker(
                    selected = ui.languages.firstOrNull() ?: "",
                    onPick = { code ->
                        showLanguages = false
                        viewModel.selectLanguage(code)
                    },
                )
            }
        }

        // Selection actions.
        val picked = ui.rows.filter { it.chapter.id in selected }
        val toSave = picked.filter { it.status == DlStatus.None || it.status == DlStatus.Failed || it.status == DlStatus.Paused }
        val toRemove = picked.filter { it.status != DlStatus.None }
        AnimatedVisibility(
            visible = selectMode && picked.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            Row(
                Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
                    .shadow(16.dp, CircleShape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.22f))
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(1.dp, c.hairline, CircleShape)
                    .widthIn(max = 380.dp)
                    .horizontalScroll(rememberScrollState())
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val allRead = picked.isNotEmpty() && picked.all { it.read }
                PillButton(
                    onClick = { viewModel.markRead(selected, read = !allRead); exitSelect() },
                    text = if (allRead) "Unread" else "Read",
                    icon = NoriIcons.Check,
                    filled = false,
                )
                if (picked.size == 1) {
                    PillButton(
                        onClick = { viewModel.readUpTo(picked.first().chapter.id); exitSelect() },
                        text = "Read up to here",
                        icon = NoriIcons.Check,
                        filled = false,
                    )
                }
                if (toSave.isNotEmpty()) {
                    PillButton(
                        onClick = { viewModel.downloadMany(selected); exitSelect() },
                        text = "Save ${toSave.size}",
                        icon = NoriIcons.Download,
                    )
                }
                if (toRemove.isNotEmpty()) {
                    PillButton(
                        onClick = { viewModel.removeMany(selected); exitSelect() },
                        text = "Remove ${toRemove.size}",
                        icon = NoriIcons.Trash,
                        filled = false,
                    )
                }
            }
        }
    }
    }

    removeChapter?.let { row ->
        ConfirmDialog(
            title = "Remove ${row.chapter.label}${if (row.parts.isEmpty()) "" else " and its ${row.parts.size} merged"}?",
            body = "It will be deleted from this device. You can save it again later.",
            confirm = "Remove",
            onConfirm = { viewModel.removeDownload(row); removeChapter = null },
            onDismiss = { removeChapter = null },
        )
    }
    blockGroupAsk?.let { group ->
        NoriDialog(
            title = "Hide $group?",
            body = "Chapters uploaded by this group disappear from every title, and another group's upload of the same chapter shows instead. You can bring them back in You.",
            confirm = "Hide",
            destructive = true,
            onConfirm = { viewModel.blockGroup(group); blockGroupAsk = null },
            onDismiss = { blockGroupAsk = null },
        )
    }
    detailsOf?.let { row ->
        NoriDialog(
            title = row.chapter.label,
            body = chapterDetails(row.chapter, row.parts),
            confirm = "Close",
            onConfirm = { detailsOf = null },
            onDismiss = { detailsOf = null },
        )
    }
    if (removeAll) {
        ConfirmDialog(
            title = "Remove all saved chapters?",
            body = "${ui.savedCount} saved chapters will be deleted from this device.",
            confirm = "Remove all",
            onConfirm = { viewModel.removeAllDownloads(); removeAll = false },
            onDismiss = { removeAll = false },
        )
    }
}

/** From here up the story and its chapters sit side by side. */
private val TWO_PANES = 820.dp

/** The left side of the page on a computer: the cover, what the story is and the button to read it. It scrolls by itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryPane(
    ui: DetailUi,
    manga: Manga,
    onBack: () -> Unit,
    onRead: (chapterId: String) -> Unit,
    onToggleLibrary: () -> Unit,
    onOpenTag: (MangaTag) -> Unit,
    onOpenSource: (SourceKind) -> Unit,
    onSwitchSource: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    val scroll = rememberScrollState()
    Box(modifier.fillMaxHeight()) {
        CoverWash(manga.coverUrl(CoverSize.Thumb256), manga.id, Modifier.fillMaxWidth().height(360.dp).alpha(if (c.isDark) 0.45f else 0.6f))
        Box(Modifier.fillMaxWidth().height(361.dp).background(Brush.verticalGradient(listOf(c.canvas.copy(alpha = 0.2f), c.canvas))))
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
                Spacer(Modifier.weight(1f))
                if (onSwitchSource != null) {
                    SourceSelectorButton("Switch source", onSwitchSource) { SourceIcon(manga.source, size = 24.dp, ring = false) }
                }
            }
            val shape = RoundedCornerShape(18.dp)
            CoverImage(
                url = manga.coverUrl(CoverSize.Medium512),
                seed = manga.id,
                contentDescription = manga.title,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(220.dp)
                    .aspectRatio(2f / 3f)
                    .shadow(20.dp, shape, spotColor = Color.Black.copy(alpha = 0.5f))
                    .clip(shape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectionContainer {
                    Text(manga.title, style = NoriType.screenTitle.copy(fontSize = 26.sp, lineHeight = 32.sp), color = c.ink, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                if (manga.authors.isNotEmpty()) {
                    Text(manga.authors.joinToString(", "), style = NoriType.caption, color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ReadButton(ui, onRead, Modifier.weight(1f))
                LibraryButton(ui.inLibrary, onToggleLibrary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.stats?.rating?.let { StatChip(NoriIcons.Star, ratingText(it), c.star) }
                ui.stats?.follows?.let { StatChip(NoriIcons.Heart, compactCount(it), c.statusCancelled) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(manga.status)
                    val label = manga.status.label()
                    if (label.isNotEmpty()) Text(label, style = NoriType.chip, color = c.ink)
                }
                manga.year?.let { Text("$it", style = NoriType.chip, color = c.inkSoft) }
                Row(
                    Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "More from ${manga.source.title}") { onOpenSource(manga.source) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SourceIcon(manga.source, size = 16.dp)
                    Text(manga.source.title, style = NoriType.chip, color = c.inkSoft)
                }
            }
            ui.cadence?.let { cadence ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(NoriIcons.Clock, null, tint = c.inkSoft, modifier = Modifier.size(15.dp))
                    Text(cadence.describe(today()), style = NoriType.small, color = c.inkSoft)
                }
            }
            if (manga.description.isNotBlank()) {
                SelectionContainer { Text(manga.description.trim(), style = NoriType.body, color = c.ink.copy(alpha = 0.85f)) }
            }
            if (manga.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    manga.tags.forEach { tag ->
                        TagChip(tag.name, c.pastels[(tag.id.hashCode() and Int.MAX_VALUE) % c.pastels.size], onClick = { onOpenTag(tag) })
                    }
                }
            }
        }
        PageScrollbar(scroll)
    }
}

/** What a computer shows while the story loads: the shape of the page to come. */
@Composable
private fun DetailSkeleton() {
    val c = Nori.colors
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).padding(start = 24.dp, end = 24.dp, top = 72.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(220.dp).aspectRatio(2f / 3f).breathing().clip(RoundedCornerShape(18.dp)).background(c.pastels[1]))
            Box(Modifier.fillMaxWidth().height(26.dp).breathing().clip(CircleShape).background(c.pastels[1]))
            Box(Modifier.fillMaxWidth().height(46.dp).breathing().clip(CircleShape).background(c.pastels[1]))
        }
        Column(Modifier.weight(1f).padding(top = 72.dp)) { repeat(8) { ChapterSkeleton() } }
    }
}

/** Takes the place of the switch over the chapters while some are being picked. */
@Composable
private fun SelectionBar(count: Int, onCancel: () -> Unit, onAll: () -> Unit) {
    val c = Nori.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RoundIconButton(NoriIcons.Close, "Cancel selection", onCancel)
        Text(if (count == 0) "Click chapters to select them" else "$count selected", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
        RoundIconButton(NoriIcons.SelectAll, "Select all", onAll)
    }
}

/** Similar titles as a page of covers, with what AniList's readers recommend above them once asked for. */
@Composable
private fun MoreLikeThis(ui: DetailUi, onOpen: (String) -> Unit, onLoadRecommendations: () -> Unit, onPick: (Recommendation) -> Unit) {
    val grid = rememberLazyGridState()
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = Desk.covers(),
            state = grid,
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(Desk.cardGap),
            verticalArrangement = Arrangement.spacedBy(Desk.rowGap),
        ) {
            gridItems(ui.similar, key = { it.id }) { manga -> MangaCard(manga, null, onClick = { onOpen(manga.id) }) }
            if (ui.recommendationsAvailable) {
                item(key = "recs", span = { GridItemSpan(maxLineSpan) }) {
                    RecommendationsRow(ui.recommendations, ui.loadingRecommendations, onLoadRecommendations, onPick, gutter = 0.dp)
                }
            }
        }
        PageScrollbar(grid)
    }
}

/** Starts the story, or picks it up where it was left. */
@Composable
private fun ReadButton(ui: DetailUi, onRead: (chapterId: String) -> Unit, modifier: Modifier = Modifier) {
    val resume = ui.resume
    PillButton(
        onClick = { resume?.let { onRead(it.chapterId) } },
        modifier = modifier,
        text = when {
            resume == null -> if (ui.loadingChapters) "Loading…" else "Unavailable"
            resume.continuing -> "Continue ${resume.label}"
            else -> "Read ${resume.label}"
        },
        icon = NoriIcons.Play,
        enabled = resume != null,
    )
}

@Composable
private fun LibraryButton(inLibrary: Boolean, onToggle: () -> Unit) {
    RoundIconButton(
        icon = if (inLibrary) NoriIcons.BookmarkFilled else NoriIcons.Bookmark,
        contentDescription = if (inLibrary) "Remove from library" else "Add to library",
        onClick = onToggle,
        tint = if (inLibrary) Nori.colors.accent else Nori.colors.ink,
    )
}

/**
 * The chapter-language control: a round button in the same style as the sort button next to it, showing
 * just the flag (a globe for "all languages"). Tapping it opens the language sheet.
 */
@Composable
private fun LanguageButton(language: MangaLanguage, onClick: () -> Unit) {
    val c = Nori.colors
    Box(
        Modifier
            .size(44.dp)
            .shadow(6.dp, CircleShape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.14f))
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Chapter language: ${language.name}", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(language.flag, style = NoriType.chip.copy(fontSize = 24.sp, lineHeight = 28.sp))
    }
}

/** Every language as a wrapped set of flag chips; the active one is filled. "All" sits first, full width. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguagePicker(selected: String, onPick: (String) -> Unit) {
    val c = Nori.colors
    Text("Chapter language", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.padding(bottom = 12.dp))
    val allOn = selected.isEmpty()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (allOn) c.accentSoft else c.canvas)
            .border(1.dp, if (allOn) c.accent.copy(alpha = 0.45f) else c.hairline, RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClickLabel = AllLanguages.name) { onPick("") }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(NoriIcons.Globe, null, tint = if (allOn) c.accent else c.inkSoft, modifier = Modifier.size(20.dp))
        Text(
            AllLanguages.name,
            style = NoriType.button,
            color = if (allOn) c.accent else c.ink,
            modifier = Modifier.weight(1f),
        )
        if (allOn) Icon(NoriIcons.Check, "Selected", tint = c.accent, modifier = Modifier.size(18.dp))
    }
    FlowRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MangaLanguages.forEach { language ->
            val on = language.code == selected
            Row(
                Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(if (on) c.accent else c.canvas)
                    .border(1.dp, if (on) c.accent else c.hairline, CircleShape)
                    .clickable(role = Role.RadioButton, onClickLabel = language.name) { onPick(language.code) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(language.flag, style = NoriType.chip)
                Text(language.name, style = NoriType.chip, color = if (on) c.onAccent else c.ink, maxLines = 1)
            }
        }
    }
}

/** A short rail of titles that share this story's tags. */
@Composable
private fun SimilarRail(items: List<Manga>, onOpen: (String) -> Unit, onMore: () -> Unit) {
    val c = Nori.colors
    Column(Modifier.padding(top = 20.dp)) {
        Row(
            Modifier.padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(c.pastels[2]),
                contentAlignment = Alignment.Center,
            ) { Icon(NoriIcons.Sparkle, null, tint = c.ink, modifier = Modifier.size(17.dp)) }
            Text("More like this", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.accentSoft)
                    .clickable(role = Role.Button, onClickLabel = "See all like this", onClick = onMore),
                contentAlignment = Alignment.Center,
            ) { Icon(NoriIcons.ChevronRight, "See all", tint = c.ink, modifier = Modifier.size(18.dp)) }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { it.id }) { manga ->
                MangaCard(
                    manga = manga,
                    stats = null,
                    onClick = { onOpen(manga.id) },
                    modifier = Modifier.width(if (Desk.roomy) Desk.railCard else 118.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionChip(text: String, icon: ImageVector, onClick: () -> Unit) {
    val c = Nori.colors
    Row(
        Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(c.accentSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(16.dp))
        Text(text, style = NoriType.chip, color = c.accent, maxLines = 1)
    }
}

@Composable
private fun ChapterItem(
    row: ChapterRow,
    isPart: Boolean = false,
    selectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    /** The mouse's right button, where there is one. */
    onMenu: (() -> Unit)? = null,
) {
    val c = Nori.colors
    val ch = row.chapter
    Row(
        Modifier
            .fillMaxWidth()
            .onRightClick(LocalDesktop.current && onMenu != null) { onMenu?.invoke() }
            .background(if (isSelected) c.accentSoft.copy(alpha = 0.6f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = if (isPart) 44.dp else 24.dp, end = 16.dp, top = if (isPart) 6.dp else 10.dp, bottom = if (isPart) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).alpha(if (row.read) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ch.label, style = NoriType.sectionTitle, color = c.ink)
                // Merged chapters: a small count of the decimal parts folded into this one.
                if (row.parts.isNotEmpty()) {
                    Text(
                        "+${row.parts.size}",
                        style = NoriType.small,
                        color = c.accent,
                        modifier = Modifier.clip(CircleShape).background(c.accentSoft).padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
                if (ch.volume != null) Text("Vol ${ch.volume}", style = NoriType.small, color = c.inkSoft)
                if (row.read) Icon(NoriIcons.Check, "Read", tint = c.inkSoft, modifier = Modifier.size(14.dp))
            }
            ch.title?.let { Text(it, style = NoriType.caption, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (row.parts.isNotEmpty()) {
                Text(
                    "Includes " + row.parts.joinToString(", ") { it.number ?: it.label },
                    style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // MangaDex requires crediting the scanlation group on every chapter.
            val meta = listOfNotNull(ch.group, ch.pages.takeIf { it > 0 }?.let { "$it pages" }).joinToString(" · ")
            Text(meta, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (selectMode && isPart) {
            Spacer(Modifier.size(42.dp))
        } else if (selectMode) {
            // Same 42 dp slot as the normal save button, so rows keep identical padding and spacing.
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) c.accent else c.accentSoft)
                    .border(1.5.dp, if (isSelected) c.accent else c.hairline, CircleShape)
                    .clickable(role = Role.Checkbox, onClickLabel = if (isSelected) "Deselect" else "Select", onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(NoriIcons.Check, "Selected", tint = c.onAccent, modifier = Modifier.size(20.dp))
                } else {
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, c.inkSoft.copy(alpha = 0.55f), CircleShape),
                    )
                }
            }
        } else {
            when (val s = row.status) {
                DlStatus.None -> StatusButton(NoriIcons.Download, "Save", c.accentSoft, c.accent, onDownload)
                DlStatus.Queued -> StatusButton(NoriIcons.Hourglass, "Queued", c.accentSoft, c.inkSoft, onCancel)
                is DlStatus.Active -> ProgressRing(
                    progress = if (s.total == 0) 0f else s.done.toFloat() / s.total,
                    modifier = Modifier.size(42.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Cancel", onClick = onCancel),
                ) { Icon(NoriIcons.Close, "Cancel", tint = c.accent, modifier = Modifier.size(16.dp)) }
                DlStatus.Done -> StatusButton(NoriIcons.DownloadDone, "Saved. Tap to remove", c.pastels[2], c.ink, onRemove)
                DlStatus.Failed -> StatusButton(NoriIcons.Refresh, "Failed. Retry", c.pastels[5], c.ink, onRetry)
                DlStatus.Paused -> StatusButton(NoriIcons.Play, "Resume", c.pastels[4], c.ink, onRetry)
            }
        }
    }
}

@Composable
private fun StatusButton(icon: ImageVector, description: String, container: Color, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ChapterSkeleton() {
    Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).breathing(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(80.dp).height(14.dp).clip(CircleShape).background(Nori.colors.pastels[1]))
            Box(Modifier.width(140.dp).height(10.dp).clip(CircleShape).background(Nori.colors.pastels[1]))
        }
        Box(Modifier.size(42.dp).breathing().clip(CircleShape).background(Nori.colors.pastels[1]))
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = NoriDialog(title, body, confirm, onConfirm, onDismiss, destructive = true)

/**
 * "People also read", from AniList. It stays a single quiet row until tapped (it costs two requests to a site that is not
 * even a source), then shows the suggestions; tapping one searches every source for it.
 */
@Composable
private fun RecommendationsRow(
    items: List<Recommendation>?,
    loading: Boolean,
    onLoad: () -> Unit,
    onPick: (Recommendation) -> Unit,
    gutter: Dp = 24.dp,
) {
    val c = Nori.colors
    Column(Modifier.padding(top = 20.dp)) {
        Row(
            Modifier
                .padding(horizontal = gutter)
                .then(
                    if (items == null && !loading) {
                        Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Show recommendations", onClick = onLoad)
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(c.pastels[3]),
                contentAlignment = Alignment.Center,
            ) { Icon(NoriIcons.Heart, null, tint = c.ink, modifier = Modifier.size(17.dp)) }
            Text("People also read", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
            if (items == null && !loading) Icon(NoriIcons.ChevronRight, "Show", tint = c.inkSoft, modifier = Modifier.size(20.dp))
        }
        when {
            loading -> Row(Modifier.padding(horizontal = gutter, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(3) {
                    Box(Modifier.width(if (Desk.roomy) Desk.railCard else 118.dp).aspectRatio(2f / 3f).breathing().clip(RoundedCornerShape(14.dp)).background(c.pastels[it + 1]))
                }
            }
            items != null && items.isEmpty() ->
                Text("AniList has nothing for this one.", style = NoriType.small, color = c.inkSoft, modifier = Modifier.padding(horizontal = gutter, vertical = 10.dp))
            items != null -> LazyRow(
                contentPadding = PaddingValues(horizontal = gutter, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(items, key = { it.id }) { rec ->
                    Column(Modifier.width(if (Desk.roomy) Desk.railCard else 118.dp).clickable(role = Role.Button, onClick = { onPick(rec) })) {
                        Box {
                            CoverImage(
                                url = rec.cover,
                                seed = rec.id.toString(),
                                contentDescription = rec.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, c.hairline, RoundedCornerShape(14.dp)),
                            )
                            // The score rides on the cover, like the cards elsewhere, so every item is the same height.
                            rec.score?.let {
                                Row(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .clip(CircleShape)
                                        .background(c.surface.copy(alpha = 0.92f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(NoriIcons.Star, null, tint = c.star, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(ratingText(it / 10.0), style = NoriType.chip, color = c.ink)
                                }
                            }
                        }
                        // Two lines tall whatever the title, longer ones end in an ellipsis.
                        Text(rec.title, style = NoriType.caption, color = c.ink, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
