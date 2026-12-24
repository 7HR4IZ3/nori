package app.thraize.nori.feature.reader

import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import kotlin.math.sqrt
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.max
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import app.thraize.nori.core.ui.components.Tooltip
import app.thraize.nori.core.ui.LocalFullscreen
import app.thraize.nori.core.ui.components.SheetLayer
import app.thraize.nori.core.ui.components.HorizontalPager
import app.thraize.nori.core.ui.KeepScreenOn
import app.thraize.nori.core.ui.components.NoriSlider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.thraize.nori.core.util.ReaderKeys
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.horizontalSafeArea
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.LocalLandscape
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.components.trackPress
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.PairStart
import app.thraize.nori.data.ReaderMode
import app.thraize.nori.data.ReaderTheme
import app.thraize.nori.data.ReadingDirection
import app.thraize.nori.data.SettingsData
import app.thraize.nori.data.SpreadAxis
import app.thraize.nori.data.SpreadMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.graphics.graphicsLayer
import app.thraize.nori.domain.Chapter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import app.thraize.nori.core.ui.components.ProgressRing
import app.thraize.nori.data.downloads.DownloadState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.animation.core.LinearEasing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.gestures.ScrollableDefaults
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.abs

/** The reader's current arrangement. Changing any of these rebuilds the reading surface in place. */
data class ReaderLayout(
    val mode: ReaderMode,
    val double: Boolean,
    val axis: SpreadAxis,
    val rtl: Boolean,
    val coverAlone: Boolean,
    /** Scroll mode only: false = pages sit apart with a gap and a swipe settles one in the middle. */
    val seamless: Boolean = true,
)

fun SettingsData.toLayout() = ReaderLayout(
    mode = readerMode,
    // Panels reads one page at a time.
    double = spreadMode == SpreadMode.Double && readerMode != ReaderMode.Panels,
    axis = spreadAxis,
    // Panels mode has its own direction (right to left unless changed): panel order and page turns both follow it.
    rtl = (if (readerMode == ReaderMode.Panels) panelDirection else readingDirection) == ReadingDirection.RightToLeft,
    coverAlone = pairStart == PairStart.CoverAlone,
    seamless = seamless,
)

@Composable
fun ReaderScreen(
    mangaId: String,
    chapterId: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Open this chapter of another source's copy of the title (the "try it elsewhere" fallback). */
    onOpenElsewhere: (mangaId: String, chapterId: String) -> Unit = { _, _ -> },
    /** Open on this page (e.g. from a bookmark). */
    startPage: Int? = null,
    viewModel: ReaderViewModel = koinViewModel(key = chapterId, parameters = { parametersOf(mangaId, chapterId, startPage) }),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val haptics = rememberHaptics()
    // Leaving the reader (back, or on to another chapter): saved chapters finished here go, if "delete after reading" is on.
    DisposableEffect(viewModel) { onDispose { viewModel.onLeave() } }

    // Brief confirmations ("Page bookmarked", …).
    var message by remember { mutableStateOf<String?>(null) }
    var messageText by remember { mutableStateOf("") }
    LaunchedEffect(viewModel) { viewModel.messages.collect { messageText = it; message = it } }
    LaunchedEffect(message) {
        if (message != null) {
            delay(1800)
            message = null
        }
    }
    var hud by remember { mutableStateOf(true) }
    /** Bumped on any interaction with the controls, restarting the auto-hide countdown. */
    var hudTick by remember { mutableIntStateOf(0) }
    var showOptions by remember { mutableStateOf(false) }

    // Controls tuck away after a few seconds so the page gets the whole screen; tap to bring them back.
    LaunchedEffect(hud, hudTick, showOptions, ui.loading, ui.error) {
        if (hud && !showOptions && !ui.loading && !ui.error) {
            delay(HUD_AUTO_HIDE_MS)
            hud = false
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(c.paper).horizontalSafeArea()) {
        // Page turns only make sense when whole pages fit on the screen. Tall webtoon strips (tagged
        // "Long Strip", or measured taller than the screen) get Scroll and Swipe only. Landscape is
        // judged on its long side, so a normal portrait page still fits and can be flipped.
        val screenAspect = maxHeight / maxWidth
        val pageRoom = max(screenAspect, 1f / screenAspect)
        val room = if (LocalDesktop.current) max(pageRoom, STRIP_ASPECT) else pageRoom // a computer always fits the whole page
        val flipAllowed = !ui.longStripTag && ui.maxAspect <= room * FLIP_FIT_TOLERANCE
        // Webtoon reading is one continuous strip: no page turns, no pairing, whatever the saved mode.
        val webtoon = ui.settings.webtoonMode || ui.longStripTag
        val shown = when {
            // A strip is one continuous scroll: never paged, never gapped.
            webtoon && (ui.settings.readerMode != ReaderMode.Scroll || !ui.settings.seamless) ->
                ui.copy(settings = ui.settings.copy(readerMode = ReaderMode.Scroll, seamless = true))
            !flipAllowed && ui.settings.readerMode == ReaderMode.Flip ->
                ui.copy(settings = ui.settings.copy(readerMode = ReaderMode.Swipe)) // saved choice is kept for other chapters
            else -> ui
        }

        when {
            ui.loading -> Box(Modifier.align(Alignment.Center).size(96.dp).breathing().clip(CircleShape).background(c.pastels[1]))
            ui.error -> EmptyState(
                icon = NoriIcons.CloudOff,
                title = "Couldn't load this chapter",
                hint = "Check your connection, or save it first to read offline.",
                tint = c.pastels[5],
                modifier = Modifier.align(Alignment.Center),
                action = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(onClick = viewModel::open, text = "Retry", icon = NoriIcons.Refresh)
                        // The same chapter in another source, found in the background; shown as soon as one turns up.
                        ui.fallbacks.forEach { f ->
                            PillButton(
                                onClick = { onOpenElsewhere(f.mangaId, f.chapterId) },
                                text = "Try on ${f.source.title}",
                                icon = NoriIcons.Play,
                                filled = false,
                            )
                        }
                    }
                },
            )
            else -> ReaderBody(
                ui = shown,
                hudVisible = hud,
                onToggleHud = { hud = !hud },
                onHideHud = { hud = false },
                onHudInteract = { hudTick++ },
                onPage = viewModel::onPageVisible,
                onRetryPage = viewModel::retryPage,
                onOpenChapter = onOpenChapter,
                onBack = onBack,
                onOptions = { showOptions = true },
                onBookmark = { haptics.soft(); viewModel.toggleBookmark(it) },
                onSavePage = viewModel::savePage,
                onDownloadChapter = { haptics.tick(); viewModel.downloadChapter() },
                onAutoSpeed = { v -> viewModel.updateSettings { it.copy(autoReadSpeed = v) } },
            )
        }

        AnimatedVisibility(
            visible = message != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut(),
        ) {
            Text(
                messageText,
                style = NoriType.chip,
                color = c.canvas,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp)
                    .clip(CircleShape)
                    .background(c.ink.copy(alpha = 0.88f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        // Back is always reachable, even while loading or on error.
        if (ui.loading || ui.error) {
            Box(Modifier.statusBarsPadding().padding(16.dp)) { RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack) }
        }

        // Quick reading options, sliding up over a dimmed page.
        SheetLayer(showOptions, onDismiss = { showOptions = false }, besidePage = true) {
            ReaderOptionsSheet(
                data = shown.settings,
                onChange = viewModel::updateSettings,
                onDismiss = { showOptions = false },
                flipAllowed = flipAllowed,
            )
        }
    }
}

@Composable
private fun ReaderBody(
    ui: ReaderUi,
    hudVisible: Boolean,
    onToggleHud: () -> Unit,
    onHideHud: () -> Unit,
    onHudInteract: () -> Unit,
    onPage: (Int) -> Unit,
    onRetryPage: (Int) -> Unit,
    onOpenChapter: (String) -> Unit,
    onBack: () -> Unit,
    onOptions: () -> Unit,
    onBookmark: (Int) -> Unit,
    onSavePage: (Int) -> Unit,
    onDownloadChapter: () -> Unit,
    onAutoSpeed: (Float) -> Unit,
) {
    val c = Nori.colors
    val haptics = rememberHaptics()
    val total = ui.pages.size
    val chosenLayout = remember(ui.settings) { ui.settings.toLayout() }
    // Hands-free reading: Scroll glides at the chosen pace, Swipe and Flip turn the page every few seconds.
    var autoReading by remember { mutableStateOf(false) }
    val autoSpeed = ui.settings.autoReadSpeed
    // In landscape a stacked pair only gets half the already-short height. Put the two pages side by
    // side instead, so both can use the full height whenever they fit.
    val layout = if (LocalLandscape.current && chosenLayout.double) {
        chosenLayout.copy(axis = SpreadAxis.SideBySide)
    } else {
        chosenLayout
    }
    val spreads = remember(total, layout.double, layout.coverAlone, ui.pageAspects, ui.settings.autoWidePages, ui.segments) {
        // A scan wider than it is tall is a two-page spread already: it always gets its own view.
        val widePages = if (ui.settings.autoWidePages) {
            ui.pageAspects.filter { (i, a) -> i < total && a > 0.01f && a < 1f }.keys
        } else {
            emptySet()
        }
        buildSpreads(total, layout.double, layout.coverAlone, widePages, ui.segments.map { it.start })
    }
    /** "Previous / next page" from the bottom bar, delivered to whichever reading mode is active. */
    val pageCommands = remember { PageNav() }
    val scrollPxPerSecond = with(LocalDensity.current) { (AUTO_SCROLL_MIN_DP + autoSpeed * AUTO_SCROLL_RANGE_DP).dp.toPx() }
    val flipEveryMs = ((AUTO_FLIP_SLOWEST_S - autoSpeed * AUTO_FLIP_RANGE_S) * 1000f).toLong()
    KeepScreenOn(autoReading) // no dimming or locking while the page turns itself
    // Android volume keys turn pages while reading, when the setting is on (the platform reports them to ReaderKeys).
    val volumeKeys = ui.settings.volumeKeys
    DisposableEffect(volumeKeys) {
        ReaderKeys.capturing = volumeKeys
        onDispose { ReaderKeys.capturing = false }
    }
    // Panel by panel: one page per view, turned whole (not a strip). Arrows, keys and taps then step through panels.
    val guided = layout.mode == ReaderMode.Panels
    val guide = remember { GuidedReading() }
    val guideScope = rememberCoroutineScope()
    var showPages by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    val reduceMotion = ui.settings.reduceMotion

    // Pull past the last page to go on: a ring fills as you drag, and releasing it at full opens the next chapter.
    val pullDistance = with(LocalDensity.current) { PULL_DISTANCE.toPx() }
    var pull by remember { mutableFloatStateOf(0f) }
    var pulling by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) } // a mouse wheel has nothing to let go of, so it never pulls
    val nextChapter by rememberUpdatedState(ui.next)
    val openChapter by rememberUpdatedState(onOpenChapter)
    fun setPull(value: Float) {
        pull = value.coerceIn(0f, 1f)
        pulling = pull > 0f
    }
    fun endPull() {
        // Reaching the end only arms it; the chapter changes when the finger comes up.
        val full = pull >= 1f
        pull = 0f
        pulling = false
        nextChapter?.takeIf { full }?.let {
            haptics.soft()
            openChapter(it.id)
        }
    }
    // Scroll and Swipe: whatever drag the reader couldn't use at the end becomes pull.
    val pullConnection = remember(layout) {
        object : NestedScrollConnection {
            fun forward(o: Offset) = when (layout.mode) {
                ReaderMode.Scroll -> -o.y
                ReaderMode.Swipe, ReaderMode.Panels -> if (layout.rtl) o.x else -o.x
                ReaderMode.Flip -> 0f
            }
            fun toOffset(f: Float) = when (layout.mode) {
                ReaderMode.Scroll -> Offset(0f, -f)
                ReaderMode.Swipe, ReaderMode.Panels -> Offset(if (layout.rtl) f else -f, 0f)
                ReaderMode.Flip -> Offset.Zero
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || pull <= 0f) return Offset.Zero
                val f = forward(available)
                if (f >= 0f) return Offset.Zero
                // Pulling back empties the ring before the page itself moves.
                val take = maxOf(f, -pull * pullDistance)
                setPull(pull + take / pullDistance)
                return toOffset(take)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !pressed) return Offset.Zero
                val f = forward(available)
                if (f <= 0f) return Offset.Zero
                setPull(pull + f / pullDistance)
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull <= 0f) return Velocity.Zero
                endPull() // finger lifted before the ring filled: let go
                return available
            }
        }
    }

    // The page you're on is the source of truth, so changing layout or mode keeps your place.
    var page by remember { mutableIntStateOf(ui.startPage.coerceIn(0, (total - 1).coerceAtLeast(0))) }
    val pc = remember(ui) {
        PageContext(ui, onRetryPage, onNext = { ui.next?.let { onOpenChapter(it.id) } }, onBack = onBack)
    }
    val zoom = remember(ui.chapter?.id) { ZoomState() }
    // "Trim margins": zoom in a touch so the white edges of scans fall off the screen.
    val trimScale = 1f / (1f - 2f * ui.settings.pageTrim.coerceIn(0f, 0.08f))

    // Panel by panel: find the current page's panels, frame the one in view, and step through them.
    val panelsRtl = layout.rtl
    val pagePath = (ui.pages.getOrNull(page) as? PageState.Ready)?.path
    val pageAspect = ui.pageAspects[page]?.takeIf { it > 0.01f }
    LaunchedEffect(guided, page, pagePath, panelsRtl) {
        guide.panels = emptyList()
        guide.panel = -1
        if (!guided || pagePath == null) return@LaunchedEffect
        val found = PanelCache.panels(pagePath, panelsRtl)
        guide.panels = found
        // Straight to the first panel (the last, coming back from the next page); a page without panels stays whole.
        guide.panel = if (guide.fromEnd) found.lastIndex else if (found.isEmpty()) -1 else 0
        guide.fromEnd = false
        // Get the next page's panels ready, so turning to it lands on its first panel at once.
        (ui.pages.getOrNull(page + 1) as? PageState.Ready)?.let { PanelCache.panels(it.path, panelsRtl) }
    }
    val desktop = LocalDesktop.current
    val pageOnSurface = if (guided && pageAspect != null && zoom.size != IntSize.Zero) {
        // A strip much taller than the screen scrolls instead of being fitted: no guiding there.
        val slot = zoom.size.height.toFloat() / zoom.size.width
        if (scrollsInSlot(pageAspect, slot, desktop)) null else pageRectOnSurface(zoom.size, pageAspect, trimScale)
    } else null
    val framed = if (guided && pageOnSurface != null) guide.current else null
    LaunchedEffect(guided, framed, pageOnSurface) {
        if (!guided) return@LaunchedEffect
        if (framed == null || pageOnSurface == null) {
            zoom.animateTo(1f, Offset.Zero, reduceMotion)
        } else {
            // Every panel lands in the middle of the screen, even one at the very top or bottom of the page.
            val (scale, offset) = frameFor(zoom.size, panelRect(pageOnSurface, framed))
            zoom.animateTo(scale, offset, reduceMotion, keepOnPage = false)
        }
    }
    LaunchedEffect(guided) { if (!guided) zoom.reset() }
    fun guidedStep(d: Int) {
        val spread = spreadIndexOf(spreads, page)
        guideScope.launch {
            if (d > 0) {
                when {
                    guide.panel < guide.panels.lastIndex -> guide.panel++
                    spread >= spreads.lastIndex -> ui.next?.let { onOpenChapter(it.id) } // past the end: on to the next chapter
                    else -> {
                        zoom.animateTo(1f, Offset.Zero, reduceMotion)
                        pageCommands.steps.tryEmit(1)
                    }
                }
            } else {
                when {
                    guide.panel > 0 -> guide.panel--
                    spread > 0 -> {
                        guide.fromEnd = true
                        zoom.animateTo(1f, Offset.Zero, reduceMotion)
                        pageCommands.steps.tryEmit(-1)
                    }
                }
            }
        }
    }
    /** Previous / next: a panel when reading panel by panel, otherwise a page. */
    val turn by rememberUpdatedState<(Int) -> Unit>({ d -> if (guided) guidedStep(d) else pageCommands.steps.tryEmit(d) })
    LaunchedEffect(Unit) { ReaderKeys.steps.collect { turn(it) } }
    // Keys have no pull at the end of a chapter: one more press on its last page opens the next one.
    val keyTurn by rememberUpdatedState<(Int) -> Unit>({ d ->
        val atEnd = !guided && layout.mode != ReaderMode.Scroll && spreadIndexOf(spreads, page) >= spreads.lastIndex
        if (d > 0 && atEnd) pc.onNext() else turn(d)
    })
    LaunchedEffect(layout.rtl) { ReaderKeys.arrows.collect { keyTurn(if (layout.rtl) -it else it) } }
    LaunchedEffect(layout.mode) {
        ReaderKeys.scrolls.collect { if (layout.mode == ReaderMode.Scroll) pageCommands.scrolls.tryEmit(it) else keyTurn(if (it < 0f) -1 else 1) }
    }
    LaunchedEffect(Unit) {
        ReaderKeys.ends.collect { end ->
            // Pages are counted over everything that has flowed on; these stay in the chapter you are in.
            val first = page - ui.localPage(page)
            pageCommands.jumps.tryEmit(if (end < 0) first else first + ui.localTotal(page) - 1)
        }
    }
    LaunchedEffect(zoom) {
        ReaderKeys.zooms.collect { if (it > 0) zoom.zoomIn() else if (it < 0) zoom.zoomOut() else zoom.reset() }
    }
    // The wheel turns whole pages, one at a time however many clicks come in; a zoomed page moves under it instead.
    val wheel = remember { WheelTurns() }
    val onWheel by rememberUpdatedState<(Offset, Long) -> Boolean>({ delta, at ->
        when {
            layout.mode == ReaderMode.Scroll -> false
            zoom.isZoomed && !guided -> { zoom.panBy(-delta * WHEEL_PAN_PX); true }
            else -> { wheel.turn(delta.y, at)?.let { keyTurn(it) }; true }
        }
    })
    val hudShown by rememberUpdatedState(hudVisible)
    val showHud by rememberUpdatedState(onToggleHud)
    val keepHud by rememberUpdatedState(onHudInteract)
    val guidedInput = if (!guided) null else GuidedInput(
        onSwipe = { towardsLeft -> onHudInteract(); turn(if (layout.rtl != towardsLeft) 1 else -1) },
        onTap = { at, size ->
            val third = size.width / 3f
            when {
                at.x < third -> turn(if (layout.rtl) 1 else -1)
                at.x > size.width - third -> turn(if (layout.rtl) -1 else 1)
                else -> onToggleHud()
            }
        },
    )
    var opened by remember { mutableStateOf(false) }
    val onSpread: (Int) -> Unit = { index ->
        val next = pageOf(spreads[index.coerceIn(0, spreads.lastIndex)], total)
        // Moving to another page (not merely opening the chapter) tucks the controls away. No buzz: turning pages is silent.
        if (opened && next != page) onHideHud()
        opened = true
        page = next
        onPage(page)
    }

    LaunchedEffect(autoReading, page, layout.mode, flipEveryMs, spreads.size, guided, guide.panel) {
        if (!autoReading || layout.mode == ReaderMode.Scroll) return@LaunchedEffect
        delay(flipEveryMs)
        if (guided) {
            // Panel by panel: the next panel, then on to the next page, until the very last panel.
            if (spreadIndexOf(spreads, page) >= spreads.lastIndex && guide.panel >= guide.panels.lastIndex) autoReading = false
            else guidedStep(1)
            return@LaunchedEffect
        }
        // The last view of the chapter (or of everything that has flowed on): stop instead of opening another chapter.
        if (spreadIndexOf(spreads, page) >= spreads.lastIndex) {
            autoReading = false
        } else if (layout.mode == ReaderMode.Flip) {
            pageCommands.autoSteps.tryEmit(1) // the paper turn, taken slowly
        } else {
            pageCommands.steps.tryEmit(1)
        }
    }

    // "System" is Paper in the light appearance and Dim in the dark one (the app's own appearance already follows the device).
    val dark = Nori.colors.isDark
    val theme = when (ui.settings.readerTheme) {
        ReaderTheme.System -> if (dark) ReaderTheme.Dim else ReaderTheme.Paper
        else -> ui.settings.readerTheme
    }
    val pageFilter = remember(theme) {
        if (theme == ReaderTheme.Gray) {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        } else {
            null
        }
    }

    Box(
        Modifier.fillMaxSize().then(
            if (!desktop) Modifier else Modifier.pointerInput(Unit) {
                val edge = HUD_EDGE.toPx()
                var last = Offset.Unspecified
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        when (event.type) {
                            // Going to where the controls are brings them, and they stay while the mouse is there.
                            PointerEventType.Move -> {
                                val moved = last != Offset.Unspecified && last != change.position
                                last = change.position
                                val near = change.position.y < edge || change.position.y > size.height - edge || change.position.x > size.width - edge
                                if (moved && near && !change.pressed) if (hudShown) keepHud() else showHud()
                            }
                            PointerEventType.Scroll -> if (event.keyboardModifiers.isCtrlPressed) {
                                zoom.zoomAt(if (change.scrollDelta.y < 0f) WHEEL_ZOOM else 1f / WHEEL_ZOOM, change.position)
                                change.consume()
                            } else if (onWheel(change.scrollDelta, change.uptimeMillis)) {
                                change.consume()
                            }
                        }
                    }
                }
            },
        ),
    ) {
        CompositionLocalProvider(LocalPageColorFilter provides pageFilter) {
            ZoomSurface(zoom, layout.mode, guided = guidedInput) {
              Box(
                  Modifier.fillMaxSize().graphicsLayer { scaleX = trimScale; scaleY = trimScale }.trackPress { pressed = it }.nestedScroll(pullConnection),
              ) {
                // Scrolling keeps its list when pages get re-paired (a wide scan was discovered), or the view would jump.
                key(layout, if (layout.mode == ReaderMode.Scroll) null else spreads, reduceMotion) {
                    val start = spreadIndexOf(spreads, page)
                    when (layout.mode) {
                        ReaderMode.Scroll -> ScrollReader(
                            spreads, start, layout, pc, onSpread, onToggleHud, pageCommands,
                            onPull = ::setPull, onPullEnd = ::endPull,
                            reduceMotion = reduceMotion,
                            // Continuous reading has no end-of-chapter step: the next chapter is already below.
                            chainChapters = ui.settings.chainChapters && !ui.settings.continuous,
                            autoScrollPxPerSec = if (autoReading) scrollPxPerSecond else 0f,
                            onAutoStop = { autoReading = false },
                        )
                        // Panels turns pages like Swipe; the camera and the veil on top do the rest.
                        ReaderMode.Swipe, ReaderMode.Panels -> SwipeReader(spreads, start, layout, pc, onSpread, onToggleHud, pageCommands, reduceMotion)
                        ReaderMode.Flip -> FlipReader(
                            spreads, start, layout, pc, onSpread, onToggleHud, pageCommands,
                            onPull = ::setPull, onPullEnd = ::endPull, zoomed = zoom.isZoomed,
                            reduceMotion = reduceMotion,
                        )
                    }
                }
              }
            }
            // Panel by panel: the rest of the page sits behind a veil of paper while a panel is framed.
            if (guided) {
                PanelSpotlight(zoom, framed, pageOnSurface, veil = c.paper.copy(alpha = 0.55f), modifier = Modifier.fillMaxSize())
            }
        }

        // A quiet tint over the paper: sepia warms it, dim takes the glare off at night.
        val tint = when (theme) {
            ReaderTheme.Sepia -> Color(0xFFE9D3A6).copy(alpha = 0.26f)
            ReaderTheme.Dim -> Color.Black.copy(alpha = 0.34f)
            ReaderTheme.Paper, ReaderTheme.Gray, ReaderTheme.System -> null
        }
        tint?.let {
            Box(Modifier.fillMaxSize().background(it))
        }
        // Extra dimming from the brightness slider, on top of any theme tint.
        if (ui.settings.readerBrightness > 0.001f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ui.settings.readerBrightness)))
        }

        // The "keep going" ring: at the bottom when scrolling, at the far edge when paging.
        val shownPull by animateFloatAsState(pull, if (pulling || reduceMotion) snap() else spring(stiffness = 600f))
        if (shownPull > 0.001f) {
            val vertical = layout.mode == ReaderMode.Scroll
            val atStart = !vertical && layout.rtl
            val slide = with(LocalDensity.current) { 56.dp.toPx() } * (1f - shownPull)
            PullToNext(
                progress = shownPull,
                next = ui.next,
                icon = when {
                    vertical -> NoriIcons.ChevronsDown
                    atStart -> NoriIcons.ChevronsLeft
                    else -> NoriIcons.ChevronsRight
                },
                modifier = Modifier
                    .align(if (vertical) Alignment.BottomCenter else if (atStart) Alignment.CenterStart else Alignment.CenterEnd)
                    .then(if (vertical) Modifier.navigationBarsPadding().padding(bottom = 40.dp) else Modifier.padding(horizontal = 16.dp))
                    .graphicsLayer {
                        alpha = (shownPull * 3f).coerceAtMost(1f)
                        if (vertical) translationY = slide else translationX = if (atStart) -slide else slide
                    },
            )
        }

        // A soft veil behind the status bar keeps its icons readable over any page.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (theme == ReaderTheme.Dim) Color.Black.copy(alpha = 0.85f) else c.paper.copy(alpha = 0.9f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        // Page selector.
        SheetLayer(showPages, onDismiss = { showPages = false }) {
            NoriSheet(onDismiss = { showPages = false }) {
                PagePicker(ui, current = page, onPick = { picked ->
                    showPages = false
                    pageCommands.jumps.tryEmit(picked)
                })
            }
        }

        // Bookmarks panel: every page saved in this chapter, a tap away.
        SheetLayer(showBookmarks, onDismiss = { showBookmarks = false }) {
            NoriSheet(onDismiss = { showBookmarks = false }) {
                BookmarkPanel(ui, onPick = { picked ->
                    showBookmarks = false
                    pageCommands.jumps.tryEmit(picked)
                })
            }
        }

        // Quiet page counter while the HUD is hidden.
        if (!hudVisible) {
            Text(
                "${ui.localPage(page) + 1} / ${ui.localTotal(page)}",
                style = NoriType.small,
                color = c.inkSoft,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
                    .clip(CircleShape)
                    .background(c.surface.copy(alpha = 0.75f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }

        AnimatedVisibility(hudVisible, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopHud(
                ui = ui,
                onBack = onBack,
                onOpenChapter = { onHudInteract(); onOpenChapter(it) },
            )
        }
        AnimatedVisibility(hudVisible, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            BottomHud(
                ui = ui,
                page = ui.localPage(page),
                total = ui.localTotal(page),
                // The arrows point where the page goes: in right-to-left paging, "left" is the next page.
                onTurn = { visualRight ->
                    onHudInteract()
                    val forward = if (layout.rtl && layout.mode != ReaderMode.Scroll) !visualRight else visualRight
                    turn(if (forward) 1 else -1)
                },
                onPages = { onHudInteract(); haptics.tick(); showPages = true },
                onBookmarks = { onHudInteract(); haptics.tick(); showBookmarks = true },
                onOptions = { onHudInteract(); onOptions() },
                autoReading = autoReading,
                onAuto = { onHudInteract(); haptics.tick(); autoReading = !autoReading },
            )
        }
        // While it runs: how fast, right where the thumb is.
        AnimatedVisibility(hudVisible && autoReading, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            HudPill(Modifier.navigationBarsPadding().padding(bottom = 76.dp)) {
                Icon(NoriIcons.Hourglass, "Slower", tint = c.inkSoft, modifier = Modifier.padding(start = 14.dp).size(18.dp))
                NoriSlider(
                    value = autoSpeed,
                    onChange = { onHudInteract(); onAutoSpeed(it.coerceIn(0f, 1f)) },
                    modifier = Modifier.width(180.dp).padding(horizontal = 10.dp, vertical = 12.dp),
                )
                Icon(NoriIcons.ChevronsRight, "Faster", tint = c.inkSoft, modifier = Modifier.padding(end = 14.dp).size(18.dp))
            }
        }
        AnimatedVisibility(
            hudVisible,
            Modifier.align(Alignment.CenterEnd),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ToolRail(
                ui = ui,
                page = page,
                zoom = zoom,
                onBookmark = { onHudInteract(); onBookmark(page) },
                onSavePage = { onHudInteract(); onSavePage(page) },
                onDownloadChapter = { onHudInteract(); onDownloadChapter() },
                onInteract = onHudInteract,
            )
        }
    }
}

// region Layout of one view

/** One spread laid out as the user configured it: single, side by side, or stacked. */
@Composable
private fun SpreadView(spread: Spread, indexInList: Int, layout: ReaderLayout, pc: PageContext) {
    val total = pc.ui.pages.size
    val second = spread.second
    when {
        // One page per view: always full size. A wide scan (two facing pages in one image) is too.
        !layout.double || (second == null && pc.isWide(spread.first)) -> PageSlot(spread.first, pc)
        layout.axis == SpreadAxis.Stacked -> if (second == null) {
            PageSlot(spread.first, pc)
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { PageSlot(spread.first, pc) }
            Box(Modifier.weight(1f)) { PageSlot(second, pc) }
        }
        else -> {
            val own = ownSlots(spread, indexInList, total, pc.chapterStarts)
            // Own frame is left-to-right; right-to-left reading just swaps the sides.
            val left = if (layout.rtl) own.right else own.left
            val right = if (layout.rtl) own.left else own.right
            Row(Modifier.fillMaxSize()) {
                // Each page hugs the spine so a pair reads as one uninterrupted sheet.
                Box(Modifier.weight(1f)) { PageSlot(left, pc, align = Alignment.CenterEnd, allowScroll = false) }
                Box(Modifier.weight(1f)) { PageSlot(right, pc, align = Alignment.CenterStart, allowScroll = false) }
            }
        }
    }
}

// endregion

// region Scroll

@Composable
private fun ScrollReader(
    spreads: List<Spread>,
    startSpread: Int,
    layout: ReaderLayout,
    pc: PageContext,
    onSpread: (Int) -> Unit,
    onTap: () -> Unit,
    pageCommands: PageNav,
    onPull: (Float) -> Unit = {},
    onPullEnd: () -> Unit = {},
    reduceMotion: Boolean = false,
    chainChapters: Boolean = false,
    /** Gliding speed for hands-free reading (0 = off). */
    autoScrollPxPerSec: Float = 0f,
    onAutoStop: () -> Unit = {},
) {
    val seamless = layout.seamless
    val spreadsNow by rememberUpdatedState(spreads)
    val onSpreadNow by rememberUpdatedState(onSpread)
    val onTapNow by rememberUpdatedState(onTap)
    val nextChapter by rememberUpdatedState(pc.ui.next)
    val density = LocalDensity.current
    val gapPx = with(density) { PageGap.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportPx = constraints.maxHeight
        val sideBySide = layout.double && layout.axis == SpreadAxis.SideBySide
        val column = if (sideBySide) STRIP_COLUMN * 2 else STRIP_COLUMN
        val sidePadding = if (LocalDesktop.current) ((maxWidth - column) / 2).coerceAtLeast(0.dp) else 0.dp
        val widthPx = constraints.maxWidth - 2 * with(density) { sidePadding.toPx() }
        /** How tall a spread is, from its pages' proportions: exact once they've loaded, a typical page's until then. */
        fun heightOf(i: Int): Int {
            val sp = spreadsNow.getOrNull(i) ?: return 0
            val second = sp.second
            return when {
                layout.double && layout.axis == SpreadAxis.SideBySide && second != null ->
                    (widthPx / 2f * maxOf(pc.aspectFor(sp.first), pc.aspectFor(second))).toInt()
                layout.double && second != null -> (widthPx * (pc.aspectFor(sp.first) + pc.aspectFor(second))).toInt()
                else -> (widthPx * pc.aspectFor(sp.first)).toInt()
            }
        }
        // Not seamless: room above the first page and below the last, so each of them can reach the middle too.
        fun edgePadding(i: Int) = ((viewportPx - heightOf(i)) / 2).coerceAtLeast(gapPx)
        val padTop = if (seamless) 0 else edgePadding(0)
        val padBottom = if (seamless) 0 else edgePadding(spreads.lastIndex)
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = startSpread,
            // The opening page lands in the middle (a page taller than the screen, at the top).
            initialFirstVisibleItemScrollOffset = when {
                seamless || heightOf(startSpread) > viewportPx -> 0
                else -> padTop - (viewportPx - heightOf(startSpread)) / 2
            },
        )
        // Not seamless: wait until the opening page has been put in the middle before reporting where we are.
        var settled by remember { mutableStateOf(seamless) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(listState) {
            if (seamless) return@LaunchedEffect
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
            listState.centerFocus()
            settled = true
        }
        LaunchedEffect(listState) {
            pageCommands.steps.collectMoves { d ->
                if (seamless) {
                    val target = (listState.firstVisibleItemIndex + d).coerceIn(0, spreadsNow.lastIndex)
                    if (reduceMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
                } else {
                    val here = listState.focusItem()?.index ?: return@collectMoves
                    listState.settleOn((here + d).coerceIn(0, spreadsNow.lastIndex), animated = !reduceMotion, heightOf = ::heightOf)
                }
            }
        }
        LaunchedEffect(listState, viewportPx) {
            // The newest press wins, so holding the key down keeps the strip moving instead of queueing up.
            pageCommands.scrolls.collectLatest { share ->
                if (share > 0f && !listState.canScrollForward) return@collectLatest pc.onNext()
                if (reduceMotion) listState.scrollBy(share * viewportPx) else listState.animateScrollBy(share * viewportPx)
            }
        }
        // Continue reading: once you've reached the very end, the pull ring fills by itself and the next
        // chapter opens. Scrolling back up cancels it, so the ring doubles as the warning.
        LaunchedEffect(listState, chainChapters) {
            if (!chainChapters) return@LaunchedEffect
            snapshotFlow { listState.canScrollBackward && !listState.canScrollForward }
                .collectLatest { atEnd ->
                    if (!atEnd || nextChapter == null) return@collectLatest
                    var done = false
                    try {
                        animate(0f, 1f, animationSpec = tween(CHAIN_DWELL_MS.toInt(), easing = LinearEasing)) { v, _ -> onPull(v) }
                        done = true
                        onPullEnd()
                    } finally {
                        if (!done) onPull(0f)
                    }
                }
        }
        // Hands-free: glide a little every frame. It stops by itself at the very end, and as soon as a finger drags the page.
        val onAutoStopNow by rememberUpdatedState(onAutoStop)
        LaunchedEffect(listState, autoScrollPxPerSec) {
            if (autoScrollPxPerSec <= 0f) return@LaunchedEffect
            launch {
                listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) onAutoStopNow() }
            }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val seconds = (now - last) / 1_000_000_000f
                last = now
                val moved = listState.scrollBy(autoScrollPxPerSec * seconds)
                if (moved == 0f && !listState.canScrollForward) {
                    onAutoStopNow()
                    break
                }
            }
        }
        LaunchedEffect(listState) {
            pageCommands.jumps.collectMoves { page ->
                val target = spreadIndexOf(spreadsNow, page)
                if (seamless) listState.scrollToItem(target) else listState.settleOn(target, animated = false, heightOf = ::heightOf)
            }
        }
        LaunchedEffect(listState) {
            // Seamless: the page at the top of the screen. Not seamless: the page in the middle.
            snapshotFlow { if (seamless) listState.firstVisibleItemIndex else if (settled) listState.focusItem()?.index else null }
                .collect { if (it != null) onSpreadNow(it) }
        }
        LazyColumn(
            Modifier.fillMaxSize().pointerInput(seamless) {
                detectTapGestures(onTap = { at ->
                    // Tapping a page beside the one in the middle brings it to the middle; tapping the one there is the usual tap.
                    val tapped = if (seamless) null else listState.itemAt(at.y)
                    if (tapped != null && tapped.index != listState.focusItem()?.index) {
                        scope.launch { listState.settleOn(tapped.index, animated = !reduceMotion, heightOf = ::heightOf) }
                    } else {
                        onTapNow()
                    }
                })
            },
            state = listState,
            contentPadding = with(density) { PaddingValues(sidePadding, padTop.toDp(), sidePadding, padBottom.toDp()) },
            verticalArrangement = if (seamless) Arrangement.Top else Arrangement.spacedBy(PageGap),
            flingBehavior = if (seamless) ScrollableDefaults.flingBehavior() else rememberPageSnapFling(listState),
        ) {
            items(spreads.size, key = { "s${spreads[it].first}" }) { i ->
                val sp = spreads[i]
                val second = sp.second
                when {
                    layout.double && layout.axis == SpreadAxis.SideBySide && second != null -> {
                        val a = if (layout.rtl) second else sp.first
                        val b = if (layout.rtl) sp.first else second
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.weight(1f)) { PageImage(pc.ui.pages[a], a, fillWidth = true, slotAspect = pc.aspectFor(a), sizePx = pc.sizeFor(a), onRetry = { pc.onRetry(a) }) }
                            Box(Modifier.weight(1f)) { PageImage(pc.ui.pages[b], b, fillWidth = true, slotAspect = pc.aspectFor(b), sizePx = pc.sizeFor(b), onRetry = { pc.onRetry(b) }) }
                        }
                    }
                    else -> {
                        PageImage(pc.ui.pages[sp.first], sp.first, fillWidth = true, slotAspect = pc.aspectFor(sp.first), sizePx = pc.sizeFor(sp.first), onRetry = { pc.onRetry(sp.first) })
                        if (layout.double && second != null) {
                            PageImage(pc.ui.pages[second], second, fillWidth = true, slotAspect = pc.aspectFor(second), sizePx = pc.sizeFor(second), onRetry = { pc.onRetry(second) })
                        }
                    }
                }
            }
        }
    }
}

// endregion

// region Swipe

@Composable
private fun SwipeReader(
    spreads: List<Spread>,
    startSpread: Int,
    layout: ReaderLayout,
    pc: PageContext,
    onSpread: (Int) -> Unit,
    onTap: () -> Unit,
    pageCommands: PageNav,
    reduceMotion: Boolean = false,
) {
    val pager = rememberPagerState(initialPage = startSpread, pageCount = { spreads.size })
    LaunchedEffect(pager) {
        pageCommands.steps.collectMoves { d ->
            val target = (pager.currentPage + d).coerceIn(0, spreads.lastIndex)
            if (reduceMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pager) {
        pageCommands.jumps.collectMoves { page -> pager.scrollToPage(spreadIndexOf(spreads, page)) }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { onSpread(it) } }
    HorizontalPager(
        state = pager,
        reverseLayout = layout.rtl,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
        key = { it },
    ) { i ->
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }) {
            SpreadView(spreads[i], i, layout, pc)
        }
    }
}

// endregion

// region Flip

/**
 * Real page turns, with paper physics.
 *
 * Where you grab decides how the sheet moves, like a real page:
 * - near the **top** of the page, the top corner lifts first and curls over diagonally;
 * - near the **bottom**, the bottom corner does;
 * - in the **middle**, the whole edge turns with a straight crease.
 * The grabbed point follows your finger (it stays attached at the spine, so it can't stretch further than
 * the paper would). Hold still to keep it at that angle and peek at the back and the page beneath; let go
 * past the spine (or flick) and it turns over, otherwise it falls back. Tapping the left or right third
 * turns a page with a gentle corner curl. Dragging backwards lifts the previous page back over.
 */
@Composable
private fun FlipReader(
    spreads: List<Spread>,
    startSpread: Int,
    layout: ReaderLayout,
    pc: PageContext,
    onSpread: (Int) -> Unit,
    onTap: () -> Unit,
    pageCommands: PageNav,
    onPull: (Float) -> Unit,
    onPullEnd: () -> Unit,
    zoomed: Boolean = false,
    reduceMotion: Boolean = false,
) {
    val total = pc.ui.pages.size
    val last = spreads.lastIndex
    var current by remember { mutableIntStateOf(startSpread.coerceIn(0, last)) }
    /** Index of the spread whose forward turn is on screen (turning back plays it in reverse); -1 = none. */
    var turnLower by remember { mutableIntStateOf(-1) }
    /** Where the grabbed point of the page's free edge is now, in the page's own (spine-left) frame. */
    var corner by remember { mutableStateOf(Offset.Zero) }
    /** Which point of the free edge was grabbed: 0 = top corner, height = bottom corner, else the edge. */
    var grabY by remember { mutableFloatStateOf(0f) }
    /** A middle grab turns the whole edge: the grabbed point only moves sideways. */
    var edgeGrab by remember { mutableStateOf(true) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    /** Drag direction (sign of dx) that moves forward: left for left-to-right, right for right-to-left. */
    val dirSign = if (layout.rtl) 1f else -1f
    /** Share of the width at each side that turns the page when tapped (0 = tapping doesn't turn). */
    val edge = pc.ui.settings.tapZones.edge
    /** Screen x to the page's own frame (mirrored for right-to-left). */
    val ownSign = if (layout.rtl) -1f else 1f

    // Two half-pages around a central spine only when both ends are real two-page spreads.
    fun isBook(lower: Int): Boolean =
        layout.double && layout.axis == SpreadAxis.SideBySide &&
            !(spreads[lower].second == null && pc.isWide(spreads[lower].first)) &&
            !(spreads[lower + 1].second == null && pc.isWide(spreads[lower + 1].first))

    val pcNow by rememberUpdatedState(pc)

    /**
     * The sheet that turns: just the image of the page being turned, where it actually sits on screen
     * (fitted inside the screen, or inside the right half in a book). Margins around it stay put.
     */
    fun leafRect(lower: Int): Rect {
        val w = box.width.toFloat()
        val h = box.height.toFloat()
        val a = spreads[lower]
        val aspects = pcNow.ui.pageAspects
        return when {
            isBook(lower) -> {
                val rightPage = ownSlots(a, lower, total, pcNow.chapterStarts).right
                fittedAtSpine(if (rightPage != null) aspects[rightPage] else null, Rect(w / 2f, 0f, w, h))
            }
            !layout.double || a.second == null -> fitted(aspects[a.first].takeIf { a.first < total }, Rect(0f, 0f, w, h))
            else -> Rect(0f, 0f, w, h) // two pages stacked: they turn together
        }
    }

    /** Where the sheet is bound: the spine in a book, the image's own left edge for a single page. */
    fun hingeOf(lower: Int) = if (isBook(lower)) box.width / 2f else leafRect(lower).left
    fun flatAt(lower: Int, y: Float) = Offset(leafRect(lower).right, y)
    fun turnedAt(lower: Int, y: Float) = Offset(2f * hingeOf(lower) - leafRect(lower).right, y)

    /** Paper is held at its binding: the grabbed point can't move further than the sheet allows. */
    fun constrain(lower: Int, p: Offset): Offset {
        val rect = leafRect(lower)
        val hinge = hingeOf(lower)
        val reach = rect.right - hinge
        if (edgeGrab) return Offset(p.x.coerceIn(hinge - reach, hinge + reach), grabY)
        val sameEdge = Offset(hinge, grabY) // binding end on the grabbed corner's edge
        val otherEdge = Offset(hinge, if (grabY <= rect.top) rect.bottom else rect.top)
        val diagonal = sqrt(reach * reach + rect.height * rect.height)
        var q = p
        repeat(2) {
            q = limitTo(q, sameEdge, reach)
            q = limitTo(q, otherEdge, diagonal)
        }
        return q
    }

    fun commit(lower: Int, turnedOver: Boolean) {
        current = if (turnedOver) lower + 1 else lower
        onSpread(current)
        turnLower = -1
    }

    fun settle(lower: Int, turnedOver: Boolean) {
        settleJob?.cancel()
        if (reduceMotion) {
            commit(lower, turnedOver)
            return
        }
        val from = corner
        val target = if (turnedOver) turnedAt(lower, grabY) else flatAt(lower, grabY)
        settleJob = scope.launch {
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 170f)) { e, _ ->
                corner = lerp(from, target, e)
            }
            commit(lower, turnedOver)
        }
    }

    /**
     * Tap to turn: the bottom corner lifts, arcs over, and lands, like flicking a page by hand. [durationMs] is how long the
     * page takes to go over: a tap is brisk, hands-free reading turns it slowly enough to watch.
     */
    fun turn(forward: Boolean, durationMs: Int = 560) {
        val lower = if (forward) current else current - 1
        if (lower < 0 || lower >= last) return
        settleJob?.cancel()
        if (reduceMotion) {
            commit(lower, forward)
            return
        }
        val rect = leafRect(lower)
        val bottom = rect.bottom
        grabY = bottom
        edgeGrab = false
        turnLower = lower
        val a = if (forward) flatAt(lower, bottom) else turnedAt(lower, bottom)
        val b = if (forward) turnedAt(lower, bottom) else flatAt(lower, bottom)
        corner = a
        settleJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(durationMs, easing = FastOutSlowInEasing)) { e, _ ->
                val p = lerp(a, b, e)
                corner = Offset(p.x, bottom - sin(PI.toFloat() * e) * rect.height * 0.18f)
            }
            commit(lower, forward)
        }
    }

    LaunchedEffect(pageCommands) { pageCommands.steps.collect { d -> turn(forward = d > 0) } }
    // Hands-free reading turns the same paper page, just slower.
    LaunchedEffect(pageCommands) { pageCommands.autoSteps.collect { d -> turn(forward = d > 0, durationMs = AUTO_TURN_MS) } }
    LaunchedEffect(pageCommands) {
        pageCommands.jumps.collect { page ->
            settleJob?.cancel()
            turnLower = -1
            current = spreadIndexOf(spreads, page)
            onSpread(current)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(spreads, layout, zoomed) {
                val slop = viewConfiguration.touchSlop
                val pullPx = PULL_DISTANCE.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    settleJob?.cancel() // grabbing a page mid-turn freezes it under your finger
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)

                    var lower = turnLower
                    var start = corner
                    var dragging = lower >= 0
                    var moved = Offset.Zero
                    var pullingNext = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        // The zoom surface took this touch (pinching or panning a zoomed page): leave it alone.
                        if (change.isConsumed && !dragging) break
                        if (!change.pressed) {
                            if (dragging) {
                                val v = tracker.calculateVelocity().x * dirSign
                                val turnedOver = when {
                                    v > FLICK -> true
                                    v < -FLICK -> false
                                    else -> corner.x < hingeOf(lower) // past the binding: it goes over
                                }
                                settle(lower, turnedOver)
                            } else if (pullingNext) {
                                onPullEnd()
                            } else {
                                val x = down.position.x
                                when {
                                    zoomed -> onTap() // no accidental turns while zoomed in
                                    edge <= 0f -> onTap() // tap-to-turn is off: taps only show the controls
                                    x < width * edge -> turn(forward = layout.rtl)
                                    x > width * (1f - edge) -> turn(forward = !layout.rtl)
                                    else -> onTap()
                                }
                            }
                            break
                        }
                        tracker.addPointerInputChange(change)
                        moved += change.positionChange()

                        if (!dragging && abs(moved.x) > slop) {
                            val along = moved.x * dirSign
                            val forward = along > 0f
                            if (forward && current < last) {
                                lower = current
                            } else if (!forward && current > 0) {
                                lower = current - 1
                            } else if (forward && current >= last) {
                                pullingNext = true // past the last page: pull on to the next chapter
                            }
                            if (lower >= 0) {
                                dragging = true
                                // Where the finger came down on the image decides which part of the sheet lifts.
                                val rect = leafRect(lower)
                                val y = down.position.y
                                when {
                                    y < rect.top + rect.height * CORNER_ZONE -> { grabY = rect.top; edgeGrab = false }
                                    y > rect.bottom - rect.height * CORNER_ZONE -> { grabY = rect.bottom; edgeGrab = false }
                                    else -> { grabY = y; edgeGrab = true }
                                }
                                start = if (forward) flatAt(lower, grabY) else turnedAt(lower, grabY)
                                turnLower = lower
                                corner = start
                            }
                        }
                        if (pullingNext) {
                            onPull(moved.x * dirSign / pullPx)
                            change.consume()
                        }
                        if (dragging) {
                            // The full turn (the grabbed point travels twice the page width) fits in a comfortable swipe.
                            val gain = 2f * (leafRect(lower).right - hingeOf(lower)) / (0.85f * width)
                            val target = start + Offset(moved.x * ownSign * gain, if (edgeGrab) 0f else moved.y)
                            corner = constrain(lower, target)
                            change.consume()
                        }
                    }
                }
            },
    ) {
      CompositionLocalProvider(LocalPagePaper provides false) {
        val lo = turnLower
        if (lo in 0 until last) {
            val a = spreads[lo]
            val b = spreads[lo + 1]
            if (isBook(lo)) {
                val sa = ownSlots(a, lo, total, pc.chapterStarts)
                val sb = ownSlots(b, lo + 1, total, pc.chapterStarts)
                PaperFold(
                    corner = corner, grabY = grabY, leaf = leafRect(lo), hinge = hingeOf(lo), mirror = layout.rtl, book = true,
                    front = { PageSlot(sa.right, pc, align = Alignment.CenterStart, allowScroll = false) },
                    beneath = { PageSlot(sb.right, pc, align = Alignment.CenterStart, allowScroll = false) },
                    other = { PageSlot(sa.left, pc, align = Alignment.CenterEnd, allowScroll = false) },
                    // The reverse is drawn pre-mirrored on the turning half and flipped over the spine by the fold, so it
                    // must be laid out the way it will finally sit: as a left page, against the spine (CenterEnd). With
                    // CenterStart it lands on the wrong side of the sheet and is clipped away wherever the page is
                    // narrower than half the screen (landscape).
                    back = { PageSlot(sb.left, pc, align = Alignment.CenterEnd, allowScroll = false) },
                )
            } else {
                PaperFold(
                    corner = corner, grabY = grabY, leaf = leafRect(lo), hinge = hingeOf(lo), mirror = layout.rtl, book = false,
                    front = { SpreadView(a, lo, layout, pc) },
                    beneath = { SpreadView(b, lo + 1, layout, pc) },
                )
            }
        } else {
            SpreadView(spreads[current], current, layout, pc)
        }
      }
    }
}

/** The rectangle an image of the given height/width [aspect] occupies when fitted and centred in [area]. */
private fun fitted(aspect: Float?, area: Rect): Rect {
    if (aspect == null || aspect <= 0f || area.width <= 0f) return area
    return if (aspect > area.height / area.width) {
        val w = area.height / aspect
        Rect(area.center.x - w / 2f, area.top, area.center.x + w / 2f, area.bottom)
    } else {
        val h = area.width * aspect
        Rect(area.left, area.center.y - h / 2f, area.right, area.center.y + h / 2f)
    }
}

/** A book page sits flush against the spine: fitted, then pushed to the area's inner (left) edge. */
private fun fittedAtSpine(aspect: Float?, area: Rect): Rect {
    val r = fitted(aspect, area)
    if (r.width >= area.width) return r
    return Rect(area.left, r.top, area.left + r.width, r.bottom)
}

private fun limitTo(p: Offset, center: Offset, radius: Float): Offset {
    val d = p - center
    val len = d.getDistance()
    return if (len <= radius || len == 0f) p else center + d * (radius / len)
}

/** The top and bottom 30% of the page grab a corner; the middle grabs the whole edge. */
private const val CORNER_ZONE = 0.3f
/**
 * Carries out each command in turn. Grabbing the page while it is still moving cancels that move, and the cancellation surfaces here:
 * it must end that one move only. In a plain `collect` it ended the listening too, and keys and arrows did nothing from then on.
 */
internal suspend fun <T> Flow<T>.collectMoves(move: suspend (T) -> Unit) = collect { command ->
    try {
        move(command)
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive() // it was the reader itself that closed
    }
}

/** Page navigation commands from the controls to whichever reading mode is active. */
private class PageNav {
    /** +1 / -1: the next / previous page. */
    val steps = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    /** Hands-free page turns: only Flip listens, and turns the paper page slowly. */
    val autoSteps = MutableSharedFlow<Int>(extraBufferCapacity = 2)
    /** Move the strip by this share of the screen: only Scroll listens. */
    val scrolls = MutableSharedFlow<Float>(extraBufferCapacity = 4)
    /** Jump straight to this page index. */
    val jumps = MutableSharedFlow<Int>(extraBufferCapacity = 8)
}

/** Turns wheel movement into single page turns: a touchpad sends a stream of small steps, a wheel a few big ones. */
internal class WheelTurns {
    private var gathered = 0f
    private var lastEvent = 0L
    private var lastTurn = 0L

    /** +1 or -1 when this movement turns the page. [at] is the event's time in milliseconds. */
    fun turn(delta: Float, at: Long): Int? {
        // A pause, or going back the other way, starts over.
        if (at - lastEvent > 250 || gathered * delta < 0f) gathered = 0f
        lastEvent = at
        if (at - lastTurn < 280) return null
        gathered += delta
        if (abs(gathered) < 0.9f) return null
        val direction = if (gathered > 0f) 1 else -1
        gathered = 0f
        lastTurn = at
        return direction
    }
}

private const val WHEEL_ZOOM = 1.15f
private const val WHEEL_PAN_PX = 60f

/** How near an edge the mouse has to come for the controls to show. */
private val HUD_EDGE = 72.dp

private const val FLICK = 1100f

/** How far past the last page you drag to open the next chapter. */
private val PULL_DISTANCE = 150.dp
private const val HUD_AUTO_HIDE_MS = 3500L

/** Hands-free pace: the strip glides between 30 and 360 dp a second; pages stay on screen between 14 and 2 seconds. */
private const val AUTO_SCROLL_MIN_DP = 30f
private const val AUTO_SCROLL_RANGE_DP = 330f
private const val AUTO_FLIP_SLOWEST_S = 14f
private const val AUTO_FLIP_RANGE_S = 12f

/** How long a hands-free paper turn takes to go over. */
private const val AUTO_TURN_MS = 950
/** How long the pull ring takes to fill by itself at the end of a chapter when "Continue reading" is on. */
private const val CHAIN_DWELL_MS = 1600L

/** A page "fits" if it's no taller than the screen, give or take a little letterboxing. */
private const val FLIP_FIT_TOLERANCE = 1.08f

// endregion

// region HUD

/**
 * Top controls: back, and the chapter switcher (« Ch. 13 »).
 */
@Composable
private fun TopHud(
    ui: ReaderUi,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val c = Nori.colors
    Box(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack, modifier = Modifier.align(Alignment.CenterStart))
        LocalFullscreen.current?.let { toggle ->
            RoundIconButton(NoriIcons.Expand, "Full screen", toggle, modifier = Modifier.align(Alignment.CenterEnd))
        }
        // Chapter switcher sits in the middle of the screen, flanked by previous / next.
        HudPill {
            HudButton(NoriIcons.ChevronsLeft, "Previous chapter", enabled = ui.previous != null) {
                ui.previous?.let { onOpenChapter(it.id) }
            }
            Column(
                Modifier.widthIn(min = 72.dp, max = 168.dp).padding(horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(ui.chapter?.label ?: "Chapter", style = NoriType.button, color = c.ink, maxLines = 1)
                val sub = listOfNotNull(ui.chapter?.group, if (ui.fromDevice) "Saved" else null).joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(sub, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HudButton(NoriIcons.ChevronsRight, "Next chapter", enabled = ui.next != null) {
                ui.next?.let { onOpenChapter(it.id) }
            }
        }
    }
}

/** Bottom controls: previous / next page around the page counter, then reading options. */
@Composable
private fun BottomHud(
    ui: ReaderUi,
    page: Int,
    total: Int,
    /** true = the right-hand arrow. */
    onTurn: (visualRight: Boolean) -> Unit,
    onPages: () -> Unit,
    onBookmarks: () -> Unit,
    onOptions: () -> Unit,
    autoReading: Boolean,
    onAuto: () -> Unit,
) {
    val c = Nori.colors
    HudPill(Modifier.navigationBarsPadding().padding(bottom = 14.dp)) {
        HudButton(NoriIcons.ChevronLeft, "Previous page", enabled = true) { onTurn(false) }
        Text(
            "${(page + 1).coerceAtMost(total)} / $total",
            style = NoriType.button,
            color = c.ink,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Choose a page", onClick = onPages)
                .width(76.dp)
                .padding(vertical = 11.dp),
            textAlign = TextAlign.Center,
        )
        HudButton(NoriIcons.ChevronRight, "Next page", enabled = true) { onTurn(true) }
        if (ui.bookmarkedPages.isNotEmpty()) {
            HudButton(
                NoriIcons.BookmarkFilled,
                "Bookmarked pages",
                enabled = true,
                tint = c.accent,
                onClick = onBookmarks,
            )
        }
        Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(c.hairline))
        // Hands-free reading: the page turns itself.
        HudButton(
            if (autoReading) NoriIcons.Pause else NoriIcons.Play,
            if (autoReading) "Stop auto-read" else "Auto-read",
            enabled = true,
            tint = if (autoReading) c.accent else null,
            onClick = onAuto,
        )
        // Reading options: the icon shows the current mode.
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(c.accentSoft)
                .clickable(role = Role.Button, onClickLabel = "Reading options", onClick = onOptions),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (ui.settings.readerMode) {
                    ReaderMode.Scroll -> NoriIcons.ReaderVertical
                    ReaderMode.Swipe -> NoriIcons.ReaderSwipe
                    ReaderMode.Flip -> NoriIcons.ReaderFlip
                    ReaderMode.Panels -> NoriIcons.ReaderPanels
                },
                "Reading options", tint = c.accent, modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** The "keep going" ring: fills as you pull past the last page; releasing at full opens the next chapter. */
@Composable
private fun PullToNext(progress: Float, next: Chapter?, icon: ImageVector, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .shadow(14.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.2f))
            .clip(shape)
            .background(c.surface.copy(alpha = 0.97f))
            .border(1.dp, c.hairline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgressRing(
            progress = if (next == null) 1f else progress,
            modifier = Modifier.size(52.dp),
            color = if (next == null) c.statusOngoing else c.accent,
        ) {
            Icon(
                if (next == null) NoriIcons.Check else icon,
                next?.label ?: "All caught up",
                tint = if (next == null) c.statusOngoing else c.accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(next?.label ?: "All caught up", style = NoriType.small, color = c.ink, maxLines = 1)
    }
}

/** The shared floating-pill look for reader controls. */
@Composable
private fun HudPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = Nori.colors
    Row(
        modifier
            .shadow(14.dp, CircleShape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.2f))
            .clip(CircleShape)
            .background(c.surface.copy(alpha = 0.97f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(horizontal = 5.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
}

/**
 * One vertical rail on the right edge: bookmark this page, save this page to photos, save this chapter,
 * then zoom in / level / zoom out.
 */
@Composable
private fun ToolRail(
    ui: ReaderUi,
    page: Int,
    zoom: ZoomState,
    onBookmark: () -> Unit,
    onSavePage: () -> Unit,
    onDownloadChapter: () -> Unit,
    onInteract: () -> Unit,
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .padding(end = 12.dp)
            .shadow(14.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.2f))
            .clip(shape)
            .background(c.surface.copy(alpha = 0.97f))
            .border(1.dp, c.hairline, shape)
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val marked = page in ui.bookmarkedPages
        HudButton(
            if (marked) NoriIcons.BookmarkFilled else NoriIcons.Bookmark,
            if (marked) "Remove bookmark" else "Bookmark this page",
            enabled = true,
            tint = if (marked) c.accent else null,
            onClick = onBookmark,
        )
        HudButton(NoriIcons.SaveImage, if (LocalDesktop.current) "Save this page" else "Save this page to photos", enabled = true, onClick = onSavePage)
        when (ui.chapterDownload) {
            DownloadState.Done -> HudButton(NoriIcons.DownloadDone, "Chapter saved", enabled = true, tint = c.statusOngoing) {}
            DownloadState.Downloading, DownloadState.Queued -> ProgressRing(
                progress = ui.chapterProgress ?: 0f,
                modifier = Modifier.size(44.dp).padding(8.dp),
            )
            else -> HudButton(NoriIcons.Download, "Save this chapter", enabled = true, onClick = onDownloadChapter)
        }

        Box(Modifier.padding(vertical = 3.dp).width(22.dp).height(1.dp).background(c.hairline))

        HudButton(NoriIcons.ZoomIn, "Zoom in", enabled = zoom.scale < 3.99f) { zoom.zoomIn(); onInteract() }
        Text(
            "${(zoom.scale * 100).toInt()}%",
            style = NoriType.small,
            color = if (zoom.isZoomed) c.accent else c.inkSoft,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Reset zoom") { zoom.reset(); onInteract() }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        HudButton(NoriIcons.ZoomOut, "Zoom out", enabled = zoom.isZoomed) { zoom.zoomOut(); onInteract() }
    }
}

/** Page selector: a grid of page previews; tap one to go there. */
@Composable
private fun PagePicker(
    ui: ReaderUi,
    current: Int,
    onPick: (Int) -> Unit,
) {
    val c = Nori.colors
    // Pages of the chapter you are in (in continuous reading the list holds several); numbers are that chapter's own.
    val start = ui.segmentAt(current)?.start ?: 0
    val total = ui.localTotal(current)
    val here = current - start
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = ((here / 4) * 4 - 4).coerceAtLeast(0))
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Go to page", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
            Text("${here + 1} / $total", style = NoriType.chip, color = c.inkSoft)
        }
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            state = state,
            modifier = Modifier.heightIn(max = 380.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(total, key = { it }) { i ->
                PageThumb(
                    state = ui.pages[start + i],
                    index = i,
                    selected = start + i == current,
                    onClick = { onPick(start + i) },
                    modifier = Modifier.aspectRatio(0.72f),
                )
            }
        }
    }
}

/** Every bookmarked page in this chapter, with a shortcut to the newest one. */
@Composable
private fun BookmarkPanel(
    ui: ReaderUi,
    onPick: (Int) -> Unit,
) {
    val c = Nori.colors
    val marks = remember(ui.bookmarkedPages) { ui.bookmarkedPages.sorted() }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bookmarks", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
            if (marks.isNotEmpty()) {
                Text(
                    "${marks.size} ${if (marks.size == 1) "page" else "pages"}",
                    style = NoriType.chip,
                    color = c.inkSoft,
                )
            }
        }
        if (marks.isEmpty()) {
            Text(
                "No bookmarks in this chapter yet. The bookmark button lives on the right edge.",
                style = NoriType.small,
                color = c.inkSoft,
                modifier = Modifier.padding(top = 10.dp),
            )
        } else {
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.heightIn(max = 360.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(marks, key = { it }) { i ->
                    PageThumb(
                        state = ui.pages[i],
                        index = i,
                        selected = false,
                        onClick = { onPick(i) },
                        modifier = Modifier.aspectRatio(0.72f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            PillButton(
                onClick = { onPick(marks.last()) },
                text = "Jump to latest · page ${marks.last() + 1}",
                icon = NoriIcons.BookmarkFilled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HudButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val c = Nori.colors
    val source = remember { MutableInteractionSource() }
    Tooltip(description, source) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(source, LocalIndication.current, enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (!enabled) c.inkSoft.copy(alpha = 0.3f) else tint ?: c.ink, modifier = Modifier.size(22.dp))
    }
    }
}

// endregion
