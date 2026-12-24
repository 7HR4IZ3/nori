package app.thraize.nori.feature.home

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import app.thraize.nori.core.ui.components.TagChip
import app.thraize.nori.core.ui.components.CoverWash
import app.thraize.nori.core.ui.components.Wordmark
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.HorizontalPager
import app.thraize.nori.core.ui.components.LazyRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.LocalLandscape
import app.thraize.nori.core.ui.components.PullToRefresh
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.ui.components.StatChip
import app.thraize.nori.core.ui.components.StatusDot
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.compactCount
import app.thraize.nori.core.util.ratingText
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.domain.source
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.downloads.DownloadState
import androidx.compose.ui.graphics.vector.ImageVector
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.util.timeAgo
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs

/** Resting width of the Home search pill, before it expands in the pinned header. */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    viewModel: HomeViewModel = koinViewModel(),
    onSearchClick: () -> Unit = {},
    onOpenOffline: () -> Unit = {},
    onOpenManga: (Manga) -> Unit = {},
    onContinue: (mangaId: String, chapterId: String) -> Unit = { _, _ -> },
    /** The arrow at the end of a row's title: open that row as a page. */
    onOpenRail: (Rail) -> Unit = {},
    /** A source or genre chip: open that list. */
    onOpenBrowse: (BrowseSpec) -> Unit = {},
    /** The arrow on "New chapters for you": the Updates tab. */
    onOpenUpdates: () -> Unit = {},
    progressStore: ProgressStore = koinInject(),
    downloads: DownloadManager = koinInject(),
) {
    val state by viewModel.state.collectAsState()
    val offline by viewModel.offlineSources.collectAsState()
    val progress by progressStore.progress.collectAsState()
    val saved by downloads.saved.collectAsState()

    // Quick actions pinned at the top: search, pick up where you left off, and your saved chapters.
    val lastRead = progress.entries.maxByOrNull { it.value.sequence }
    val downloading = saved.values.any { m ->
        m.chapters.any { it.state == DownloadState.Downloading || it.state == DownloadState.Queued }
    }
    val stuck by remember { derivedStateOf { listState.canScrollBackward } }

    PullToRefresh(
        refreshing = state.loading && (state.hero.isNotEmpty() || state.sections.isNotEmpty()),
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        indicatorTop = 84.dp,
    ) {
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = Desk.bottomRoom),
    ) {
        stickyHeader(key = "sticky") {
            if (Desk.roomy) DeskBar(stuck, downloading, onSearchClick, viewModel::refresh, onOpenOffline) else StickyBar(
                stuck = stuck,
                canContinue = lastRead != null,
                downloading = downloading,
                onSearch = onSearchClick,
                onContinue = { lastRead?.let { onContinue(it.key, it.value.lastChapterId) } },
                onOffline = onOpenOffline,
            )
        }
        if (offline.isNotEmpty()) {
            item(key = "offline") { OfflineStrip(offline, onRetry = viewModel::retry) }
        }
        when {
            state.hero.isNotEmpty() || state.sections.isNotEmpty() -> {
                if (state.hero.isNotEmpty()) {
                    item(key = "hero") {
                        if (Desk.roomy) HeroBanner(state.hero, state.stats, onOpenManga) else HeroCarousel(state.hero, state.stats, onOpenManga)
                    }
                }
                items(state.sections, key = { it.id }) { section ->
                    when (section) {
                        is RailSection -> RailRow(section.rail, state.stats, onOpenManga, onMore = { onOpenRail(section.rail) })
                        is NewChaptersSection -> NewChaptersRow(section.items, onContinue, onMore = onOpenUpdates)
                        is ChipsSection -> ChipStrip(section) { chip ->
                            chip.source?.let { onOpenBrowse(BrowseSpec.Source(it)) }
                                ?: chip.tag?.let { onOpenBrowse(BrowseSpec.Tag(it.name, it.id)) }
                        }
                    }
                }
            }
            state.error -> item(key = "error") {
                EmptyState(
                    icon = NoriIcons.CloudOff,
                    title = "Can't reach MangaDex",
                    hint = "Check your connection. Saved chapters still work offline.",
                    tint = Nori.colors.pastels[5],
                    modifier = Modifier.padding(top = 80.dp),
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PillButton(onClick = viewModel::load, text = "Retry", icon = NoriIcons.Refresh)
                            PillButton(onClick = onOpenOffline, text = "Saved", icon = NoriIcons.Download, filled = false)
                        }
                    },
                )
            }
            else -> {
                item(key = "hero-skeleton") { HeroSkeleton() }
                item(key = "rail-skeleton") { RailSkeleton() }
            }
        }
    }
    PageScrollbar(listState)
    }
    }
}

/**
 * Stays pinned while the page scrolls. It turns solid (and clears the status bar) once it reaches the top.
 */
/** One line, only when something is wrong: which sources aren't answering, and a way to try again. */
@Composable
private fun OfflineStrip(offline: List<SourceKind>, onRetry: () -> Unit) {
    val c = Nori.colors
    val names = when (offline.size) {
        1 -> offline[0].title
        2 -> "${offline[0].title} and ${offline[1].title}"
        else -> "${offline.size} sources"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Desk.gutter, vertical = 6.dp)
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(role = Role.Button, onClick = onRetry)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c.statusCancelled))
        Text(
            if (offline.size == 1) "$names isn't responding" else "$names aren't responding",
            style = NoriType.small,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("Retry", style = NoriType.chip, color = c.accent)
    }
}

@Composable
private fun StickyBar(
    stuck: Boolean,
    canContinue: Boolean,
    downloading: Boolean,
    onSearch: () -> Unit,
    onContinue: () -> Unit,
    onOffline: () -> Unit,
) {
    val c = Nori.colors
    val alpha by animateFloatAsState(
        targetValue = if (stuck) 0.97f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "barAlpha",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.canvas.copy(alpha = alpha))
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Desk.gutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SearchPill(stuck = stuck, onSearch = onSearch, modifier = Modifier.weight(1f))
            if (canContinue) {
                RoundIconButton(
                    icon = NoriIcons.Play,
                    contentDescription = "Continue reading",
                    onClick = onContinue,
                    container = c.accent,
                    tint = c.onAccent,
                )
            }
            Box {
                RoundIconButton(NoriIcons.Download, "Saved chapters", onOffline)
                if (downloading) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 2.dp, end = 2.dp)
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(c.canvas)
                            .padding(1.5.dp)
                            .clip(CircleShape)
                            .background(c.accent),
                    )
                }
            }
        }
        if (stuck) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline.copy(alpha = alpha)))
    }
}

/**
 * The wordmark and the search field share one line. Pinning drives a single 0..1 progress: the field grows
 * leftward over the wordmark (which fades and drifts under it) until it fills the line, then settles
 * back the same way when the page returns to the top. Only layout/draw phases read the progress, so the
 * animation never recomposes per frame.
 */
@Composable
private fun SearchPill(stuck: Boolean, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val density = LocalDensity.current
    val pin = animateFloatAsState(
        targetValue = if (stuck) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "pin",
    )
    var wordmarkWidth by remember { mutableIntStateOf(0) }
    val gap = with(density) { 12.dp.roundToPx() }
    val drift = with(density) { 14.dp.toPx() }
    // The hint swaps once the field is mostly open, so it never reads "Search stories" in a cramped pill.
    val roomy by remember { derivedStateOf { pin.value > 0.55f } }

    Box(modifier, contentAlignment = Alignment.CenterStart) {
        // Underneath: it fades quickly and slips left as the field slides over it.
        Wordmark(
            Modifier
                .onSizeChanged { wordmarkWidth = it.width }
                .graphicsLayer {
                    val t = pin.value
                    alpha = (1f - t * 1.5f).coerceIn(0f, 1f)
                    translationX = -drift * t
                },
        )
        // On top: its left edge starts after the wordmark and glides to the page margin.
        Row(
            Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val start = ((wordmarkWidth + gap) * (1f - pin.value)).roundToInt()
                    val width = (constraints.maxWidth - start).coerceAtLeast(0)
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(start, 0) }
                }
                .height(44.dp)
                .clip(CircleShape)
                .background(c.surface)
                .border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Search", onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(NoriIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
            Text(
                if (roomy) "Search stories" else "Search",
                style = NoriType.caption,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The bar over Home on a computer. The sidebar already has the name and what to continue, so this is search and tools. */
@Composable
private fun DeskBar(stuck: Boolean, downloading: Boolean, onSearch: () -> Unit, onRefresh: () -> Unit, onOffline: () -> Unit) {
    val c = Nori.colors
    val alpha by animateFloatAsState(if (stuck) 0.97f else 0f, tween(200), label = "barAlpha")
    Row(
        Modifier.fillMaxWidth().background(c.canvas.copy(alpha = alpha)).padding(horizontal = Desk.gutter, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(c.surface)
                .border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Search", onClick = onSearch)
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(NoriIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(17.dp))
            Text("Search stories", style = NoriType.caption, color = c.inkSoft, maxLines = 1, modifier = Modifier.weight(1f))
            Text(
                "Ctrl K",
                style = NoriType.small,
                color = c.inkSoft,
                modifier = Modifier.clip(CircleShape).background(c.canvas).padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (downloading) RoundIconButton(NoriIcons.Download, "Downloading", onOffline, tint = c.accent)
        RoundIconButton(NoriIcons.Refresh, "Refresh", onRefresh)
    }
}

// region Hero

private val BANNER_HEIGHT = 380.dp

/**
 * The same stories as [HeroCarousel], for a window much wider than a cover: the cover is shown whole, beside what the
 * story is about, on a wash of its own colors.
 */
@Composable
private fun HeroBanner(items: List<Manga>, stats: Map<String, MangaStats>, onOpen: (Manga) -> Unit) {
    val pager = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    fun turn(by: Int) {
        scope.launch { pager.animateScrollToPage((pager.currentPage + by).mod(items.size), animationSpec = tween(420)) }
    }
    // The stories arrive a source at a time: start over at the first one, unless the mouse is already on the banner.
    LaunchedEffect(items.first().id) { if (!hovered) pager.requestScrollToPage(0) }
    // It moves on by itself, but never while the mouse is on it.
    LaunchedEffect(pager.settledPage, hovered) {
        if (!hovered && items.size > 1) {
            delay(BANNER_REST_MS)
            turn(1)
        }
    }
    Column(Modifier.padding(top = 4.dp)) {
        Box(Modifier.padding(horizontal = Desk.gutter).fillMaxWidth().height(BANNER_HEIGHT).clip(RoundedCornerShape(24.dp)).hoverable(source)) {
            HorizontalPager(state = pager, key = { items[it].id }, modifier = Modifier.fillMaxSize()) { page ->
                BannerPage(items[page], stats[items[page].id]) { onOpen(items[page]) }
            }
            if (items.size > 1) {
                Row(Modifier.align(Alignment.BottomEnd).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundIconButton(NoriIcons.ChevronLeft, "Previous", { turn(-1) })
                    RoundIconButton(NoriIcons.ChevronRight, "Next", { turn(1) })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PagerDots(pager)
    }
}

private const val BANNER_REST_MS = 9_000L

@Composable
private fun BannerPage(manga: Manga, stats: MangaStats?, onClick: () -> Unit) {
    val c = Nori.colors
    Box(Modifier.fillMaxSize().pointerHoverIcon(PointerIcon.Hand).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)) {
        CoverWash(manga.coverUrl(CoverSize.Thumb256), manga.id, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(c.surface.copy(alpha = 0.9f), c.surface.copy(alpha = 0.72f), c.surface.copy(alpha = 0.35f)))))
        Row(Modifier.fillMaxSize().padding(28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(16.dp)
            CoverImage(
                url = manga.coverUrl(CoverSize.Medium512),
                seed = manga.id,
                contentDescription = manga.title,
                modifier = Modifier.fillMaxHeight().aspectRatio(2f / 3f).shadow(18.dp, shape, spotColor = Color.Black.copy(alpha = 0.5f)).clip(shape),
            )
            Column(Modifier.weight(1f).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(manga.title, style = NoriType.screenTitle.copy(lineHeight = 36.sp), color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SourceIcon(manga.source, size = 18.dp)
                    if (manga.authors.isNotEmpty()) Text(manga.authors.take(2).joinToString(", "), style = NoriType.caption, color = c.ink, maxLines = 1)
                    stats?.rating?.let { StatChip(NoriIcons.Star, ratingText(it), c.star) }
                    stats?.follows?.let { StatChip(NoriIcons.Heart, compactCount(it), c.statusCancelled) }
                    StatusDot(manga.status)
                }
                if (manga.description.isNotBlank()) {
                    Text(
                        manga.description.trim(),
                        style = NoriType.body,
                        color = c.ink.copy(alpha = 0.82f),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    manga.tags.take(4).forEach { TagChip(it.name, c.pastels[(it.id.hashCode() and Int.MAX_VALUE) % c.pastels.size]) }
                }
                PillButton(onClick = onClick, text = "Open", icon = NoriIcons.Play, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun HeroCarousel(
    items: List<Manga>,
    stats: Map<String, MangaStats>,
    onOpen: (Manga) -> Unit,
) {
    val pager = rememberPagerState(pageCount = { items.size })
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 30.dp),
            pageSpacing = 14.dp,
            key = { items[it].id },
            modifier = Modifier.fillMaxWidth().height(if (LocalLandscape.current) 330.dp else 470.dp),
        ) { page ->
            val manga = items[page]
            val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            HeroCard(manga, stats[manga.id], offset) { onOpen(manga) }
        }
        PagerDots(pager)
    }
}

@Composable
private fun HeroCard(
    manga: Manga,
    stats: MangaStats?,
    pageOffset: Float,
    onClick: () -> Unit,
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxSize()
            .padding(vertical = 14.dp)
            .graphicsLayer {
                val distance = abs(pageOffset).coerceIn(0f, 1f)
                val s = 1f - 0.07f * distance
                scaleX = s
                scaleY = s
                alpha = 1f - 0.35f * distance
            }
            .shadow(16.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.3f))
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        // Parallax: the cover drifts against the swipe, oversized so its edges never show.
        CoverImage(
            url = manga.coverUrl(CoverSize.Original),
            seed = manga.id,
            contentDescription = manga.title,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationX = pageOffset * size.width * 0.12f
                scaleX = 1.25f
                scaleY = 1.25f
            },
        )
        SourceIcon(manga.source, Modifier.align(Alignment.TopStart).padding(14.dp), size = 20.dp)
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.surface.copy(alpha = 0.96f))
                .padding(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    manga.title,
                    style = NoriType.heroTitle,
                    color = c.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val byline = (manga.authors.take(1) + manga.tags.take(2).map { it.name })
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (byline.isNotEmpty()) {
                    Text(
                        byline,
                        style = NoriType.small,
                        color = c.inkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    stats?.rating?.let { StatChip(NoriIcons.Star, ratingText(it), c.star) }
                    stats?.follows?.let { StatChip(NoriIcons.Heart, compactCount(it), c.statusCancelled) }
                    StatusDot(manga.status)
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(50.dp).clip(CircleShape).background(c.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NoriIcons.Play, "Open", tint = c.onAccent, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun PagerDots(pager: PagerState) {
    val c = Nori.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pager.pageCount) { i ->
            val selected = i == pager.currentPage
            val width = animateDpAsState(if (selected) 22.dp else 6.dp).value
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .height(6.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(if (selected) c.accent else c.inkSoft.copy(alpha = 0.25f)),
            )
        }
    }
}

// endregion

// region Rails

/** The heading of a Home section: a tinted icon, its name, and (when there is more to see) an arrow that opens it. */
@Composable
private fun SectionHeader(id: String, icon: ImageVector, label: String, onMore: (() -> Unit)? = null) {
    val c = Nori.colors
    val tint = c.pastels[(id.hashCode() and 0x7fffffff) % c.pastels.size]
    Row(
        Modifier.padding(horizontal = Desk.gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = NoriType.sectionTitle,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onMore != null) {
            // See the whole section on its own page.
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.accentSoft)
                    .clickable(role = Role.Button, onClickLabel = "See all $label", onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NoriIcons.ChevronRight, "See all", tint = c.ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun RailRow(rail: Rail, stats: Map<String, MangaStats>, onOpen: (Manga) -> Unit, onMore: () -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader(rail.id, rail.icon, rail.label, onMore)
        LazyRow(
            state = rememberRowState(rail.items.firstOrNull()?.id),
            contentPadding = PaddingValues(horizontal = Desk.gutter, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(Desk.cardGap),
        ) {
            items(rail.items, key = { it.id }) { manga ->
                MangaCard(manga, stats[manga.id], onClick = { onOpen(manga) }, modifier = Modifier.width(Desk.railCard))
            }
        }
    }
}

/**
 * A row's titles arrive a source at a time, and each arrival can go in front of what is already there. The list holds on to
 * the title it was showing, so without this a row nobody touched ends up scrolled away from its start.
 */
@Composable
private fun rememberRowState(first: String?): LazyListState {
    val state = rememberLazyListState()
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(state) { snapshotFlow { state.isScrollInProgress }.first { it }; touched = true }
    LaunchedEffect(first) { if (!touched) state.requestScrollToItem(0) }
    return state
}

/** Stories you keep that have chapters you have not seen: tap one to read its newest. The arrow opens the Updates tab. */
@Composable
private fun NewChaptersRow(items: List<NewChapter>, onRead: (mangaId: String, chapterId: String) -> Unit, onMore: () -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader("newchapters", NoriIcons.Updates, "New chapters for you", onMore)
        LazyRow(
            contentPadding = PaddingValues(horizontal = Desk.gutter, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(Desk.cardGap),
        ) {
            items(items, key = { it.manga.id }) { item ->
                MangaCard(
                    manga = item.manga,
                    stats = null,
                    onClick = { onRead(item.manga.id, item.chapter.id) },
                    modifier = Modifier.width(Desk.railCard),
                    // "Ch. 12 · 3h", with a count on the cover when several are new.
                    subtitle = listOfNotNull(item.chapter.label, timeAgo(item.chapter.publishedAt)).joinToString(" · "),
                    unread = item.count,
                )
            }
        }
    }
}

/** Sources or genres as a strip of chips: better picked than scrolled through as rows. */
@Composable
private fun ChipStrip(section: ChipsSection, onTap: (HomeChip) -> Unit) {
    val c = Nori.colors
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader(section.id, section.icon, section.label)
        LazyRow(
            contentPadding = PaddingValues(horizontal = Desk.gutter, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(section.chips, key = { it.key }) { chip ->
                val shape = CircleShape
                Row(
                    Modifier
                        .clip(shape)
                        .background(c.surface)
                        .border(1.dp, c.hairline, shape)
                        .clickable(role = Role.Button) { onTap(chip) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chip.source?.let { SourceIcon(it, size = 18.dp, ring = false) }
                    Text(chip.label, style = NoriType.chip, color = c.ink, maxLines = 1)
                }
            }
        }
    }
}

// endregion

// region Skeletons

@Composable
private fun HeroSkeleton() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (Desk.roomy) Desk.gutter else 30.dp, vertical = if (Desk.roomy) 4.dp else 14.dp)
            .height(if (Desk.roomy) BANNER_HEIGHT else if (LocalLandscape.current) 310.dp else 442.dp)
            .breathing()
            .clip(RoundedCornerShape(28.dp))
            .background(Nori.colors.pastels[1]),
    )
}

@Composable
private fun RailSkeleton() {
    val c = Nori.colors
    Column(Modifier.padding(top = 22.dp)) {
        Box(
            Modifier
                .padding(horizontal = Desk.gutter)
                .size(38.dp)
                .breathing()
                .clip(CircleShape)
                .background(c.pastels[4]),
        )
        Row(
            Modifier.padding(horizontal = Desk.gutter, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            repeat(if (Desk.roomy) 10 else 3) { i ->
                Box(
                    Modifier
                        .width(Desk.railCard)
                        .aspectRatio(2f / 3f)
                        .breathing()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.pastels[(i + 2) % c.pastels.size]),
                )
            }
        }
    }
}

// endregion
