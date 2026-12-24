package app.thraize.nori.feature.reader

import androidx.compose.foundation.background
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import coil3.compose.AsyncImage
import coil3.PlatformContext
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import app.thraize.nori.data.pages.ImageSize
import app.thraize.nori.core.image.tilesFor
import app.thraize.nori.core.image.Tile
import app.thraize.nori.core.image.TILE_PAGES_ABOVE_PX
import app.thraize.nori.core.image.RegionKey
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Size

/**
 * True inside a horizontally mirrored frame (right-to-left page turns are drawn by mirroring the
 * whole left-to-right scene). Page content undoes the mirror so images are never flipped.
 */
val LocalMirrored = compositionLocalOf { false }

@Composable
fun Mirrored(mirror: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.graphicsLayer { scaleX = if (mirror) -1f else 1f }) {
        CompositionLocalProvider(LocalMirrored provides mirror) { content() }
    }
}

/**
 * Whether page slots paint the reader's paper behind the image. Page turns switch it off so the margins
 * around an image stay put and only the image itself lifts and turns.
 */
val LocalPagePaper = compositionLocalOf { true }

/** A tint applied to every page image (grayscale, for the Gray reading theme). */
val LocalPageColorFilter = compositionLocalOf<ColorFilter?> { null }

/** Everything the page views need, bundled so layouts can pass it around as one value. */
class PageContext(
    val ui: ReaderUi,
    val onRetry: (Int) -> Unit,
    val onNext: () -> Unit,
    val onBack: () -> Unit,
) {
    /** Where each chapter starts in the page list (several in continuous reading), for pairing and covers. */
    val chapterStarts: Set<Int> = ui.segments.mapTo(HashSet()) { it.start }

    /** A typical page's height / width among those measured so far (a standard manga page until any are). */
    private val typicalAspect: Float = ui.pageAspects.values.sorted().let { if (it.isEmpty()) 1.45f else it[it.size / 2] }

    /**
     * height / width of page [index] for reserving its slot: the real one (read from the file header) once
     * known, otherwise a typical page's, so a slot is never far off and scrolling doesn't jump.
     */
    fun aspectFor(index: Int): Float = ui.pageAspects[index]?.takeIf { it > 0.01f } ?: typicalAspect

    /** The page's pixel size once measured (null before). */
    fun sizeFor(index: Int): ImageSize? = ui.pagePx[index]

    /** A scan that is wider than tall is two facing pages in one image: it gets the whole screen to itself. */
    fun isWide(index: Int): Boolean =
        ui.settings.autoWidePages && ui.pageAspects[index]?.let { it > 0.01f && it < 1f } == true
}

/** A page (or blank paper) filling its parent, on reader paper. */
@Composable
fun PageSlot(
    index: Int?,
    pc: PageContext,
    modifier: Modifier = Modifier,
    /** Where the fitted image sits in its slot. Book pages hug the spine. */
    align: Alignment = Alignment.Center,
    /** False for pages sharing a spread: shrink to the slot instead of scrolling inside half a screen. */
    allowScroll: Boolean = true,
) {
    val c = Nori.colors
    val mirrored = LocalMirrored.current
    Box(
        modifier
            .fillMaxSize()
            .then(if (LocalPagePaper.current) Modifier.background(c.paper) else Modifier)
            .graphicsLayer { scaleX = if (mirrored) -1f else 1f },
        contentAlignment = Alignment.Center,
    ) {
        when {
            index == null -> Unit
            index >= pc.ui.pages.size -> Unit
            else -> PageImage(
                pc.ui.pages[index], index, fillWidth = false,
                onRetry = { pc.onRetry(index) }, align = align, allowScroll = allowScroll,
                sizePx = pc.sizeFor(index),
            )
        }
    }
}

@Composable
fun PageImage(
    state: PageState,
    index: Int,
    fillWidth: Boolean,
    onRetry: () -> Unit,
    align: Alignment = Alignment.Center,
    allowScroll: Boolean = true,
    /** Scroll mode: the page's height / width, so its slot has its final size from the very first frame. */
    slotAspect: Float? = null,
    /** The page's size in pixels, when measured: a very tall strip is then shown in bands instead of shrunk. */
    sizePx: ImageSize? = null,
) {
    val c = Nori.colors
    // Scroll mode reserves a slot per page (exact once its aspect is known); paged modes fill their space.
    val exact = fillWidth && slotAspect != null && slotAspect > 0f
    val desktop = LocalDesktop.current
    val slot = when {
        exact -> Modifier.fillMaxWidth().aspectRatio(1f / slotAspect!!)
        fillWidth -> Modifier.fillMaxWidth().height(480.dp)
        else -> Modifier.fillMaxSize()
    }
    when (state) {
        PageState.Loading -> PageLoading(index, slot)
        PageState.Failed -> Box(slot, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Page failed to load", style = NoriType.caption, color = c.inkSoft)
                PillButton(onClick = onRetry, text = "Retry", icon = NoriIcons.Refresh, filled = false)
            }
        }
        is PageState.Ready -> {
            var showLoader by remember(state.path) { mutableStateOf(false) }
            val context = LocalPlatformContext.current
            var loaded by remember(state.path) { mutableStateOf(false) }
            // height / width of the decoded image, once known
            var aspect by remember(state.path) { mutableFloatStateOf(0f) }
            val request = pageRequest(context, state.path)
            val filter = LocalPageColorFilter.current
            val onSuccess: (AsyncImagePainter.State.Success) -> Unit = {
                loaded = true
                val w = it.result.image.width
                if (w > 0) aspect = it.result.image.height.toFloat() / w
            }

            // Decoding from memory is instant; only show the skeleton if it takes a moment (no flash).
            LaunchedEffect(state.path, loaded) {
                if (!loaded) {
                    delay(140)
                    showLoader = true
                }
            }

          Box(if (fillWidth) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
            if (fillWidth && exact && sizePx != null && sizePx.height > TILE_PAGES_ABOVE_PX && sizePx.width > 0) {
                TiledStrip(state.path, sizePx, filter, onLoaded = { loaded = true })
            } else if (fillWidth) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    colorFilter = filter,
                    onSuccess = onSuccess,
                    // Reserve space until the real aspect ratio is known, so scrolling doesn't jump around.
                    modifier = if (exact) slot else Modifier.fillMaxWidth().then(if (loaded) Modifier else Modifier.height(480.dp)),
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val slotAspect = maxHeight / maxWidth
                    // A long webtoon strip would shrink to a sliver if fitted: fill the width and scroll instead.
                    val longStrip = allowScroll && scrollsInSlot(maxOf(aspect, sizePx?.aspect ?: 0f), slotAspect, desktop)
                    // Taller than a GPU texture: decode it in bands so it keeps its full detail (shrinking it to fit looks blurry).
                    val tiled = longStrip && sizePx != null && sizePx.height > TILE_PAGES_ABOVE_PX && sizePx.width > 0
                    val column = if (desktop) Modifier.widthIn(max = STRIP_COLUMN) else Modifier
                    if (tiled && sizePx != null) {
                        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                            Box(column) { TiledStrip(state.path, sizePx, filter, onLoaded = { loaded = true }) }
                        }
                    } else if (longStrip) {
                        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                colorFilter = filter,
                                onSuccess = onSuccess,
                                modifier = column.fillMaxWidth(),
                            )
                        }
                    } else {
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            alignment = align,
                            colorFilter = filter,
                            onSuccess = onSuccess,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (!loaded && showLoader) PageLoading(index, Modifier.matchParentSize())
          }
        }
    }
}

/**
 * Page placeholder: a sheet of paper with a soft light sweeping across it, a small spinner and the page
 * number, so you can see which page is on its way.
 */
@Composable
fun PageLoading(index: Int, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val transition = rememberInfiniteTransition(label = "page-loading")
    val sweep by transition.animateFloat(
        initialValue = -0.4f, targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "sweep",
    )
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin",
    )
    val track = c.inkSoft.copy(alpha = 0.18f)
    Box(
        modifier
            .background(c.paper)
            .drawBehind {
                val w = size.width
                val band = w * 0.45f
                val x = sweep * w
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = if (c.isDark) 0.07f else 0.55f), Color.Transparent),
                        start = Offset(x - band, 0f),
                        end = Offset(x + band, size.height * 0.25f),
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(44.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    val inset = stroke.width / 2
                    val arc = GeoSize(size.width - stroke.width, size.height - stroke.width)
                    drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = arc, style = stroke)
                    drawArc(c.accent, spin, 100f, false, topLeft = Offset(inset, inset), size = arc, style = stroke)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("${index + 1}", style = NoriType.small, color = c.inkSoft)
        }
    }
}

/** How wide a single column of pages gets in a computer window (pages side by side get twice this). */
val STRIP_COLUMN = 820.dp

/** A small preview of a page for the page selector (just a number until the page has loaded). */
@Composable
fun PageThumb(state: PageState, index: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .clip(shape)
            .background(c.pastels[index % c.pastels.size].copy(alpha = if (c.isDark) 0.55f else 0.6f))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.hairline, shape)
            .clickable(role = Role.Button, onClickLabel = "Go to page ${index + 1}", onClick = onClick),
    ) {
        if (state is PageState.Ready) {
            val context = LocalPlatformContext.current
            AsyncImage(
                model = ImageRequest.Builder(context).data("file://${state.path}").size(Size(220, 320)).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            "${index + 1}",
            style = NoriType.small,
            color = if (selected) c.onAccent else c.ink,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(5.dp)
                .clip(CircleShape)
                .background(if (selected) c.accent else c.surface.copy(alpha = 0.85f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

/**
 * Long webtoon strips can be taller than the GPU's maximum texture (commonly 8192px), in which case
 * Android draws nothing at all. Cap the decoded height so such pages shrink to fit instead of vanishing;
 * anything shorter is decoded at full size.
 */
private const val MAX_DECODE_HEIGHT = 8000

/** A very tall page as a stack of bands, each decoded from its own slice of the file, so no texture holds the whole strip and nothing is shrunk. */
@Composable
private fun TiledStrip(path: String, size: ImageSize, filter: ColorFilter?, onLoaded: () -> Unit) {
    val context = LocalPlatformContext.current
    Column(Modifier.fillMaxWidth()) {
        tilesFor(size.height).forEach { tile ->
            AsyncImage(
                model = tileRequest(context, path, tile),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                colorFilter = filter,
                onSuccess = { onLoaded() },
                modifier = Modifier.fillMaxWidth().aspectRatio(size.width.toFloat() / tile.height),
            )
        }
    }
}

/** One band of a very tall page: the decoder reads only [tile]'s rows (see core/image/TileDecoding.kt). */
private fun tileRequest(context: PlatformContext, path: String, tile: Tile): ImageRequest =
    ImageRequest.Builder(context)
        .data("file://$path")
        .size(Size.ORIGINAL)
        .apply { extras[RegionKey] = tile }
        .memoryCacheKey("page:$path:${tile.top}")
        .crossfade(false)
        .build()

private fun pageRequest(context: PlatformContext, path: String): ImageRequest =
    ImageRequest.Builder(context)
        .data("file://$path")
        .size(Size(Dimension.Undefined, Dimension.Pixels(MAX_DECODE_HEIGHT)))
        // Switching reading mode rebuilds the page views. A stable cache key (the same size is always
        // requested) lets the new views show the already-decoded bitmap in the same frame, and no
        // fade-in, so nothing flashes blank.
        .memoryCacheKey("page:$path")
        .placeholderMemoryCacheKey("page:$path")
        .crossfade(false)
        .build()
