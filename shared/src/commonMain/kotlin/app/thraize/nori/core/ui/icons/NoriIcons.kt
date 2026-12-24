package app.thraize.nori.core.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Nori's own icon set: rounded, soft, 24x24 stroke glyphs. Drawn black and tinted at the call site.
 * Entries with `fills` get a solid fill as well (used for "active" glyphs like the star / heart).
 */
object NoriIcons {
    val Home by lazy {
        icon(
            "Home",
            "M4 11 L12 4 L20 11",
            "M6 9.5 V19 a1 1 0 0 0 1 1 H17 a1 1 0 0 0 1 -1 V9.5",
            "M10 20 V15 a2 2 0 0 1 4 0 V20",
        )
    }
    val Explore by lazy {
        icon(
            "Explore",
            "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
            "M15.5 8.5 L13.6 13.6 L8.5 15.5 L10.4 10.4 Z",
        )
    }
    val Library by lazy {
        icon(
            "Library",
            "M3 4 H7 V20 H3 Z",
            "M9 4 H13 V20 H9 Z",
            "M14.8 5.6 L18.6 4.6 L21.4 18.4 L17.6 19.4 Z",
        )
    }
    val Updates by lazy {
        icon(
            "Updates",
            "M6 16 V11 a6 6 0 0 1 12 0 V16 L19.5 18 H4.5 Z",
            "M10 21 H14",
        )
    }
    /** A person: head and shoulders. */
    val You by lazy {
        icon(
            "You",
            "M8.4 8 a3.6 3.6 0 1 0 7.2 0 a3.6 3.6 0 1 0 -7.2 0",
            "M4.6 20 C4.6 16.3 7.9 14 12 14 C16.1 14 19.4 16.3 19.4 20",
        )
    }
    val Flame by lazy {
        icon("Flame", "M12 3 C12.5 8 7 9.5 7 14.5 a5 5 0 0 0 10 0 C17 11.5 15.2 10 14.6 7.8 C13.6 9.4 12.6 8.2 12 3 Z")
    }
    val Sparkle by lazy {
        icon(
            "Sparkle",
            "M11 3 C11.8 8.5 14.5 11.2 20 12 C14.5 12.8 11.8 15.5 11 21 C10.2 15.5 7.5 12.8 2 12 C7.5 11.2 10.2 8.5 11 3 Z",
            "M19 3 v4",
            "M17 5 h4",
        )
    }
    val Clock by lazy {
        icon(
            "Clock",
            "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
            "M12 7 V12 L15.5 14",
        )
    }
    val Star by lazy {
        icon(
            "Star",
            "M12 3.5 L14.6 9 L20.5 9.7 L16.1 13.7 L17.3 19.6 L12 16.7 L6.7 19.6 L7.9 13.7 L3.5 9.7 L9.4 9 Z",
            fills = listOf("M12 3.5 L14.6 9 L20.5 9.7 L16.1 13.7 L17.3 19.6 L12 16.7 L6.7 19.6 L7.9 13.7 L3.5 9.7 L9.4 9 Z"),
        )
    }
    val Heart by lazy {
        val p = "M12 20 C4.5 14.8 3 11.4 3 8.9 A4.4 4.4 0 0 1 12 7.2 A4.4 4.4 0 0 1 21 8.9 C21 11.4 19.5 14.8 12 20 Z"
        icon("Heart", p, fills = listOf(p))
    }
    val Dice by lazy {
        icon(
            "Dice",
            "M5 3 H19 a2 2 0 0 1 2 2 V19 a2 2 0 0 1 -2 2 H5 a2 2 0 0 1 -2 -2 V5 a2 2 0 0 1 2 -2 Z",
            "M8.5 8.5 v0.01",
            "M15.5 8.5 v0.01",
            "M12 12 v0.01",
            "M8.5 15.5 v0.01",
            "M15.5 15.5 v0.01",
        )
    }
    val Search by lazy {
        icon(
            "Search",
            "M4 11 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0",
            "M16 16 L21 21",
        )
    }
    val ChevronLeft by lazy { icon("ChevronLeft", "M15 5 L8 12 L15 19") }
    val ChevronDown by lazy { icon("ChevronDown", "M5 9 L12 16 L19 9") }
    val Play by lazy {
        val p = "M8.5 5.5 L18.5 12 L8.5 18.5 Z"
        icon("Play", p, fills = listOf(p))
    }
    val Refresh by lazy {
        icon(
            "Refresh",
            "M20 11 a8 8 0 1 0 -2.3 5.7",
            "M20 5 V11 H14",
        )
    }
    val CloudOff by lazy {
        icon(
            "CloudOff",
            "M7 18 a4 4 0 0 1 -0.5 -8 a5.5 5.5 0 0 1 10.7 -1 a4.5 4.5 0 0 1 0.8 9 Z",
            "M4 4 L20 20",
        )
    }
    val Download by lazy {
        icon(
            "Download",
            "M12 4 V14.5",
            "M7.5 10.5 L12 15 L16.5 10.5",
            "M5 19.5 H19",
        )
    }
    val DownloadDone by lazy {
        icon(
            "DownloadDone",
            "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
            "M8.2 12.4 L10.9 15 L15.9 9.6",
        )
    }
    val Trash by lazy {
        icon(
            "Trash",
            "M4.5 7 H19.5",
            "M9 7 V5 a1 1 0 0 1 1 -1 H14 a1 1 0 0 1 1 1 V7",
            "M6.5 7 L7.5 19 a1 1 0 0 0 1 1 H15.5 a1 1 0 0 0 1 -1 L17.5 7",
            "M10 11 V16",
            "M14 11 V16",
        )
    }
    val Close by lazy { icon("Close", "M6 6 L18 18", "M18 6 L6 18") }
    val Expand by lazy { icon("Expand", "M4 9 V4 H9", "M15 4 H20 V9", "M20 15 V20 H15", "M9 20 H4 V15") }
    val Keyboard by lazy { icon("Keyboard", "M4 6 H20 V18 H4 Z", "M7.5 10 H7.51", "M11 10 H11.01", "M14.5 10 H14.51", "M8 14.5 H16") }
    val More by lazy { icon("More", "M5 12 H5.01", "M12 12 H12.01", "M19 12 H19.01") }
    val ChevronRight by lazy { icon("ChevronRight", "M9 5 L16 12 L9 19") }
    val Sort by lazy {
        icon(
            "Sort",
            "M7 5 V19",
            "M3.5 15.5 L7 19 L10.5 15.5",
            "M17 19 V5",
            "M13.5 8.5 L17 5 L20.5 8.5",
        )
    }
    val ReaderVertical by lazy {
        icon(
            "ReaderVertical",
            "M6 4 H18 V10.5 H6 Z",
            "M6 13.5 H18 V20 H6 Z",
        )
    }
    val ReaderPaged by lazy {
        icon(
            "ReaderPaged",
            "M12 6 C9 4 5 4 3 5 V19 C5 18 9 18 12 20 C15 18 19 18 21 19 V5 C19 4 15 4 12 6 Z",
            "M12 6 V20",
        )
    }
    val Tune by lazy {
        icon(
            "Tune",
            "M4 7 H12",
            "M18 7 H20",
            "M12 7 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0",
            "M4 17 H6",
            "M12 17 H20",
            "M6 17 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0",
        )
    }
    val Pause by lazy { icon("Pause", "M8.5 5 V19", "M15.5 5 V19") }
    val Bookmark by lazy { icon("Bookmark", "M6.5 4 H17.5 V20 L12 16 L6.5 20 Z") }
    val BookmarkFilled by lazy {
        val p = "M6.5 4 H17.5 V20 L12 16 L6.5 20 Z"
        icon("BookmarkFilled", p, fills = listOf(p))
    }
    val ZoomIn by lazy {
        icon(
            "ZoomIn",
            "M4 11 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0",
            "M16 16 L21 21",
            "M11 8 V14",
            "M8 11 H14",
        )
    }
    val ZoomOut by lazy {
        icon(
            "ZoomOut",
            "M4 11 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0",
            "M16 16 L21 21",
            "M8 11 H14",
        )
    }
    val Check by lazy { icon("Check", "M5 12.5 L10 17.5 L19 7") }
    val Info by lazy { icon("Info", "M12 3 A9 9 0 1 1 12 21 A9 9 0 1 1 12 3 Z", "M12 11 V16.5", "M12 7.8 V8.2") }
    val ReaderSwipe by lazy {
        icon(
            "ReaderSwipe",
            "M3 12 H21",
            "M7 8 L3 12 L7 16",
            "M17 8 L21 12 L17 16",
        )
    }
    val ReaderFlip by lazy {
        icon(
            "ReaderFlip",
            "M6 4 H14.5 L19 8.5 V19 a1 1 0 0 1 -1 1 H6 a1 1 0 0 1 -1 -1 V5 a1 1 0 0 1 1 -1 Z",
            "M14.5 4 V8.5 H19",
        )
    }
    /** A page split into panels: the Panels reading mode. */
    val ReaderPanels by lazy {
        icon(
            "ReaderPanels",
            "M5 4 H19 a1 1 0 0 1 1 1 V19 a1 1 0 0 1 -1 1 H5 a1 1 0 0 1 -1 -1 V5 a1 1 0 0 1 1 -1 Z",
            "M4 10.5 H20",
            "M12.5 10.5 V20",
        )
    }
    val SelectAll by lazy {
        icon(
            "SelectAll",
            "M4 6 H8",
            "M4 12 H8",
            "M4 18 H8",
            "M12 6 H20",
            "M12 12 H20",
            "M12 18 H20",
        )
    }
    val Sun by lazy {
        icon(
            "Sun",
            "M8 12 a4 4 0 1 0 8 0 a4 4 0 1 0 -8 0",
            "M12 2.5 V4.5", "M12 19.5 V21.5", "M2.5 12 H4.5", "M19.5 12 H21.5",
            "M5.3 5.3 L6.7 6.7", "M17.3 17.3 L18.7 18.7", "M5.3 18.7 L6.7 17.3", "M17.3 6.7 L18.7 5.3",
        )
    }
    val Globe by lazy {
        icon(
            "Globe",
            "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
            "M3 12 H21",
            "M12 3 C15.5 6.5 15.5 17.5 12 21 C8.5 17.5 8.5 6.5 12 3 Z",
        )
    }
    val Moon by lazy { icon("Moon", "M19.5 14.5 A8 8 0 1 1 9.5 4.5 A6.5 6.5 0 0 0 19.5 14.5 Z") }
    val Auto by lazy {
        icon(
            "Auto",
            "M3 12 a9 9 0 1 0 18 0 a9 9 0 1 0 -18 0",
            fills = listOf("M12 3 a9 9 0 0 1 0 18 Z"),
        )
    }
    val PageOne by lazy { icon("PageOne", "M7.5 4 H16.5 a1 1 0 0 1 1 1 V19 a1 1 0 0 1 -1 1 H7.5 a1 1 0 0 1 -1 -1 V5 a1 1 0 0 1 1 -1 Z") }
    val PageTwo by lazy { icon("PageTwo", "M3 5 H11 V19 H3 Z", "M13 5 H21 V19 H13 Z") }
    val PageStacked by lazy { icon("PageStacked", "M6 3 H18 V11 H6 Z", "M6 13 H18 V21 H6 Z") }
    val CoverAlone by lazy {
        icon("CoverAlone", "M13 5 H21 V19 H13 Z", "M11 5 V19", fills = listOf("M13 5 H21 V19 H13 Z"))
    }
    val ArrowRight by lazy { icon("ArrowRight", "M4 12 H20", "M14 6 L20 12 L14 18") }
    val ArrowLeft by lazy { icon("ArrowLeft", "M20 12 H4", "M10 6 L4 12 L10 18") }
    val Picture by lazy {
        icon("Picture", "M4 5 H20 V19 H4 Z", "M4 16 L9 11 L13 15 L16 12 L20 16", "M15.5 8.5 v0.01")
    }
    val Leaf by lazy { icon("Leaf", "M5 19 C5 10 11 5 19 5 C19 13 14 19 5 19 Z", "M5 19 L13 11") }
    val ChevronsLeft by lazy { icon("ChevronsLeft", "M12 6 L6 12 L12 18", "M18 6 L12 12 L18 18") }
    val ChevronsRight by lazy { icon("ChevronsRight", "M6 6 L12 12 L6 18", "M12 6 L18 12 L12 18") }
    val ChevronsDown by lazy { icon("ChevronsDown", "M6 6 L12 12 L18 6", "M6 12 L12 18 L18 12") }
    val SaveImage by lazy {
        icon(
            "SaveImage",
            "M20 13 V18 a2 2 0 0 1 -2 2 H6 a2 2 0 0 1 -2 -2 V6 a2 2 0 0 1 2 -2 H11",
            "M4 16 L9 11 L13 15 L15.5 12.5 L20 17",
            "M17.5 3 V10",
            "M14.5 7 L17.5 10 L20.5 7",
        )
    }
    val Hourglass by lazy {
        icon(
            "Hourglass",
            "M6 3 H18",
            "M6 21 H18",
            "M7 3 C7 9 12 10 12 12 C12 14 7 15 7 21",
            "M17 3 C17 9 12 10 12 12 C12 14 17 15 17 21",
        )
    }
}

private fun icon(name: String, vararg strokes: String, fills: List<String> = emptyList()): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    fills.forEach { d ->
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
        )
    }
    strokes.forEach { d ->
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}
