package app.thraize.nori

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import app.thraize.nori.core.ui.DockController
import app.thraize.nori.core.ui.LocalTitleMenu
import app.thraize.nori.core.ui.TitleMenuController
import app.thraize.nori.data.AppLock
import app.thraize.nori.feature.files.ImportStatus
import app.thraize.nori.core.util.AppLifecycle
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.ui.LocalDockController
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.nav.Navigator
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.nav.Route
import app.thraize.nori.core.nav.StackHost
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.ui.LocalLandscape
import app.thraize.nori.core.ui.LocalWide
import app.thraize.nori.core.ui.SystemBarsEffect
import app.thraize.nori.core.ui.horizontalSafeArea
import app.thraize.nori.core.ui.components.NoriDock
import app.thraize.nori.core.ui.components.NoriRail
import app.thraize.nori.core.ui.components.Tab
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriTheme
import app.thraize.nori.core.util.QuickAction
import app.thraize.nori.core.util.QuickActions
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.ThemeMode
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.di.ImageClientQualifier
import app.thraize.nori.feature.detail.DetailScreen
import app.thraize.nori.feature.downloads.DownloadQueueScreen
import app.thraize.nori.feature.downloads.DownloadsScreen
import app.thraize.nori.feature.explore.ExploreScreen
import app.thraize.nori.feature.genre.GenreBrowserScreen
import app.thraize.nori.feature.browse.BrowseScreen
import app.thraize.nori.feature.home.HomeScreen
import app.thraize.nori.feature.library.LibraryScreen
import app.thraize.nori.feature.reader.ReaderScreen
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.feature.home.Rail
import app.thraize.nori.feature.stats.StatsScreen
import app.thraize.nori.feature.title.TitleMenuLayer
import app.thraize.nori.feature.updates.UpdatesScreen
import app.thraize.nori.feature.you.SettingsScreen
import app.thraize.nori.feature.you.YouScreen
import app.thraize.nori.core.image.regionDecoderFactory
import app.thraize.nori.core.image.LocalCoverMapper
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import io.ktor.client.HttpClient
import org.koin.compose.koinInject

/** Over everything while the Noir lock is closed: nothing behind it can be seen or touched until Face ID (or the passcode) passes. */
@Composable
private fun LockOverlay(lock: AppLock) {
    val locked by lock.locked.collectAsState()
    if (!locked) return
    val c = Nori.colors
    // Ask straight away; the button is for after a cancel.
    LaunchedEffect(Unit) { lock.unlock() }
    Box(
        Modifier.fillMaxSize().background(c.canvas).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Icon(NoriIcons.Moon, null, tint = c.accent, modifier = Modifier.size(40.dp))
            Text("noir.", style = NoriType.wordmark, color = c.ink)
            PillButton(onClick = { lock.unlock() }, text = "Unlock", icon = NoriIcons.Play)
        }
    }
}

/** Room for cover art and thumbnails on disk; the least recently used go first. */
private const val IMAGE_CACHE_BYTES = 256L * 1024 * 1024

@Composable
fun App() {
    // Cover art goes through our own bare Ktor client: proper User-Agent, never any auth headers.
    val imageClient: HttpClient = koinInject(ImageClientQualifier)
    val dirs: AppDirs = koinInject()
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            // Covers and thumbnails are kept on disk (in the OS-clearable cache folder), so scrolling back or relaunching
            // does not download them again from the sites' image servers.
            .diskCache { DiskCache.Builder().directory(dirs.cache / "images").maxSizeBytes(IMAGE_CACHE_BYTES).build() }
            .components {
                add(LocalCoverMapper(dirs.downloads))
                add(KtorNetworkFetcherFactory(imageClient))
                // Very tall pages decode in bands (see core/image/TileDecoding.kt); ordinary requests never reach it.
                regionDecoderFactory()?.let { add(it) }
            }
            .crossfade(true)
            .build()
    }

    val settings: Settings = koinInject()
    val data by settings.data.collectAsState()
    // The launcher icon lives outside the app's own data: make it match the Noir setting at launch.
    val noirMode: NoirMode = koinInject()
    LaunchedEffect(Unit) { noirMode.syncIcon() }
    // Coming back after a moment away locks the app again when the Noir lock is on.
    val appLock: AppLock = koinInject()
    LaunchedEffect(Unit) {
        AppLifecycle.inForeground.collect { foreground -> if (foreground) appLock.onForeground() else appLock.onBackground() }
    }
    val dark = when (data.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    NoriTheme(darkTheme = dark, noir = data.noir) {
        SystemBarsEffect(dark, followSystem = data.theme == ThemeMode.System)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalLandscape provides (maxWidth > maxHeight),
                LocalWide provides (minOf(maxWidth, maxHeight) >= 600.dp),
            ) {
                NoriRoot()
            }
            LockOverlay(appLock)
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun NoriRoot() {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var focusSearch by remember { mutableStateOf(false) }
    val tab = Tab.entries[tabIndex]
    val nav = remember { Navigator() }
    val homeListState = rememberLazyListState()
    val downloads: DownloadManager = koinInject()
    val saved by downloads.saved.collectAsState()
    val wide = LocalWide.current
    val progress: ProgressStore = koinInject()
    var surpriseTick by remember { mutableIntStateOf(0) }
    val dockController = remember { DockController() }
    val titleMenu = remember { TitleMenuController() }

    // Something is downloading right now: show a dot on the Offline tab.
    val downloading = saved.values.any { m -> m.chapters.any { it.state == DownloadState.Downloading || it.state == DownloadState.Queued } }

    // Quick actions and notification taps arrive from the platform; run them once, then clear.
    val quickAction by QuickActions.pending.collectAsState()
    LaunchedEffect(quickAction) {
        val action = quickAction ?: return@LaunchedEffect
        focusSearch = false
        when (action.kind) {
            QuickAction.Kind.Updates -> {
                nav.stack.clear()
                tabIndex = Tab.Updates.ordinal
            }
            QuickAction.Kind.Surprise -> {
                nav.stack.clear()
                tabIndex = Tab.Explore.ordinal
                surpriseTick++
            }
            QuickAction.Kind.Continue -> {
                val latest = progress.progress.value.entries.maxByOrNull { it.value.sequence }
                if (latest != null) nav.push(Route.Reader(latest.key, latest.value.lastChapterId))
            }
            QuickAction.Kind.Read -> {
                val mangaId = action.mangaId
                val chapterId = action.chapterId
                if (mangaId != null && chapterId != null) nav.push(Route.Reader(mangaId, chapterId))
            }
        }
        QuickActions.consume()
    }

    PlatformBackHandler(enabled = nav.stack.isNotEmpty()) { nav.pop() }

    // Tabs stay composed under any opened story or chapter, so you return exactly where you were.
    val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
        CompositionLocalProvider(LocalDockController provides dockController) {
        Crossfade(targetState = tab, modifier = contentModifier, animationSpec = tween(240), label = "tab") { current ->
            when (current) {
                Tab.Home -> HomeScreen(
                    listState = homeListState,
                    onSearchClick = { focusSearch = true; tabIndex = Tab.Explore.ordinal },
                    onOpenOffline = { tabIndex = Tab.Offline.ordinal },
                    onOpenManga = { nav.push(Route.Detail(it.id)) },
                    onContinue = { mangaId, chapterId -> nav.push(Route.Reader(mangaId, chapterId)) },
                    onOpenRail = { rail -> nav.push(railRoute(rail)) },
                    onOpenBrowse = { nav.push(Route.Browse(it)) },
                    onOpenUpdates = { focusSearch = false; tabIndex = Tab.Updates.ordinal },
                )
                Tab.Updates -> UpdatesScreen(
                    onOpenChapter = { mangaId, chapterId -> nav.push(Route.Reader(mangaId, chapterId)) },
                    onOpenManga = { nav.push(Route.Detail(it)) },
                )
                Tab.Explore -> ExploreScreen(
                    focusSearch = focusSearch,
                    onOpenManga = { nav.push(Route.Detail(it.id)) },
                    onOpenGenres = { nav.push(Route.GenreBrowser) },
                    surpriseSignal = surpriseTick,
                    onSurpriseHandled = { surpriseTick = 0 },
                )
                Tab.Library -> LibraryScreen(
                    onOpenManga = { nav.push(Route.Detail(it.id)) },
                    onOpenBookmark = { nav.push(Route.Reader(it.mangaId, it.chapterId, it.page)) },
                )
                Tab.Offline -> DownloadsScreen(
                    onOpenManga = { nav.push(Route.Detail(it.id)) },
                    onOpenQueue = { nav.push(Route.DownloadQueue) },
                )
                Tab.You -> YouScreen(
                    onOpenStats = { nav.push(Route.Stats) },
                    onOpenSettings = { nav.push(Route.Settings(it)) },
                )
            }
        }
        }
    }

    // Stories and chapters stack over the tabs, iOS style: they slide in from the right, and a swipe
    // from the left edge takes you back. (The reader keeps its edges for turning pages.)
    CompositionLocalProvider(LocalDockController provides dockController, LocalTitleMenu provides titleMenu) {
    Box(Modifier.fillMaxSize()) {
    StackHost(
        nav = nav,
        edgeSwipe = { it !is Route.Reader },
        base = {
            Box(Modifier.fillMaxSize().background(Nori.colors.canvas).horizontalSafeArea()) {
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        NoriRail(
                            selected = tab,
                            onSelect = { focusSearch = false; tabIndex = it.ordinal },
                            badges = if (downloading) setOf(Tab.Offline) else emptySet(),
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(start = 18.dp),
                        )
                        Box(
                            Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(Modifier.widthIn(max = 1080.dp).fillMaxHeight()) {
                                tabContent(Modifier.fillMaxSize())
                            }
                        }
                    }
                } else {
                    tabContent(Modifier.fillMaxSize())
                }

                // Soft fade so status-bar icons stay legible when content scrolls underneath.
                val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(statusBar + 14.dp)
                        .background(Brush.verticalGradient(listOf(Nori.colors.canvas, Nori.colors.canvas.copy(alpha = 0f)))),
                )

                if (!wide) {
                    BottomDock(
                        selected = tab,
                        onSelect = { focusSearch = false; tabIndex = it.ordinal },
                        badges = if (downloading) setOf(Tab.Offline) else emptySet(),
                        hidden = dockController.hidden,
                    )
                }
            }
        },
    ) { route ->
        when (route) {
            is Route.Detail -> DetailScreen(
                mangaId = route.mangaId,
                onBack = { nav.pop() },
                onRead = { chapterId -> nav.push(Route.Reader(route.mangaId, chapterId)) },
                onOpenManga = { nav.push(Route.Detail(it)) },
                onOpenTag = { nav.push(Route.Browse(BrowseSpec.Tag(it.name, it.id))) },
                onOpenSource = { nav.push(Route.Browse(BrowseSpec.Source(it))) },
                onOpenSimilar = { nav.push(Route.Browse(it)) },
                onReadElsewhere = { otherManga, otherChapter -> nav.push(Route.Reader(otherManga, otherChapter)) },
            )
            is Route.Reader -> ReaderScreen(
                mangaId = route.mangaId,
                chapterId = route.chapterId,
                startPage = route.startPage,
                onBack = { nav.pop() },
                // Next / previous chapter replaces the reader, so Back still returns to the story.
                onOpenChapter = { nav.replaceTop(Route.Reader(route.mangaId, it)) },
                // The chapter failed here: the same chapter of another source's copy replaces this reader.
                onOpenElsewhere = { otherManga, otherChapter -> nav.replaceTop(Route.Reader(otherManga, otherChapter)) },
            )
            is Route.GenreBrowser -> PushedScreen {
                GenreBrowserScreen(
                    onBack = { nav.pop() },
                    onOpenTag = { nav.push(Route.Browse(BrowseSpec.Tag(it.name, it.id))) },
                )
            }
            is Route.Browse -> PushedScreen {
                BrowseScreen(
                    spec = route.spec,
                    onBack = { nav.pop() },
                    onOpenManga = { nav.push(Route.Detail(it.id)) },
                )
            }
            is Route.Stats -> PushedScreen { StatsScreen(onBack = { nav.pop() }) }
            is Route.DownloadQueue -> PushedScreen { DownloadQueueScreen(onBack = { nav.pop() }) }
            is Route.Settings -> PushedScreen { SettingsScreen(page = route.page, onBack = { nav.pop() }) }
        }
    }

    // An import started from anywhere reports here, so it survives leaving the screen that began it.
    ImportStatus(onOpen = { nav.stack.clear(); nav.push(Route.Detail(it)) })

    // Holding any title opens its menu, over everything (the dock included).
    TitleMenuLayer(
        controller = titleMenu,
        onOpen = { nav.push(Route.Detail(it.id)) },
        onRead = { mangaId, chapterId -> nav.push(Route.Reader(mangaId, chapterId)) },
        onBrowse = { nav.push(Route.Browse(it)) },
    )

    // A story's page keeps the dock, so you can jump to any tab from it. Tapping a tab leaves the story.
    if (!wide && nav.top is Route.Detail) {
        Box(Modifier.fillMaxSize()) {
            BottomDock(
                selected = tab,
                onSelect = { focusSearch = false; nav.stack.clear(); tabIndex = it.ordinal },
                badges = if (downloading) setOf(Tab.Offline) else emptySet(),
                hidden = dockController.hidden,
            )
        }
    }
    }
    }
}

/**
 * The floating tab dock with the soft fade behind it, pinned to the bottom of its [BoxScope]. Content fades out behind
 * the dock instead of showing through it. Both slip away while a sheet or dialog needs the whole screen (see HideDockWhile).
 */
@Composable
private fun BoxScope.BottomDock(selected: Tab, onSelect: (Tab) -> Unit, badges: Set<Tab>, hidden: Boolean) {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AnimatedVisibility(
        visible = !hidden,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(navBar + 120.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Nori.colors.canvas.copy(alpha = 0.97f)))),
        )
    }
    AnimatedVisibility(
        visible = !hidden,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        NoriDock(
            selected = selected,
            onSelect = onSelect,
            badges = badges,
            modifier = Modifier
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
        )
    }
}

/**
 * A screen pushed over the tabs. The stack only slides it in; without its own canvas the tab underneath
 * would show through. Story and reader screens paint their own, so this is for the plain ones.
 */
@Composable
private fun PushedScreen(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Nori.colors.canvas).horizontalSafeArea()) { content() }
}

/**
 * Where a Home row's arrow goes: a source's row to that whole source, a genre's row to that genre across every source,
 * and every other row (Trending, New, For you ...) to a page that starts with the row's titles. All of them load more.
 */
private fun railRoute(rail: Rail): Route {
    val key = rail.id.substringBefore(':')
    val rest = rail.id.substringAfter(':', "")
    val spec: BrowseSpec = when (key) {
        "source" -> SourceKind.entries.firstOrNull { it.name == rest }?.let { BrowseSpec.Source(it) }
        "genre", "tag" -> rest.takeIf { it.isNotEmpty() }?.let { BrowseSpec.Tag(rail.label, it) }
        else -> null
    } ?: BrowseSpec.Section(rail.id, rail.label, rail.items)
    return Route.Browse(spec)
}
