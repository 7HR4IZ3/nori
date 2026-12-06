package app.thraize.nori.data

import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
enum class ImageQuality { Original, DataSaver }

@Serializable
enum class ThemeMode { System, Light, Dark }

/** How pages move: a continuous strip, swipe-to-switch, or a paper page turn you can hold midway. */
@Serializable
/** How pages move. Panels turns pages like Swipe but reads each one panel by panel, the camera moving from panel to panel. */
enum class ReaderMode { Scroll, Swipe, Flip, Panels }

@Serializable
enum class ReadingDirection { LeftToRight, RightToLeft }

@Serializable
enum class SpreadMode { Single, Double }

/** With two pages per view: next to each other, or one above the other. */
@Serializable
enum class SpreadAxis { SideBySide, Stacked }

/** Where pairing starts: the first page alone (like a cover), or paired from page one. */
@Serializable
enum class PairStart { CoverAlone, FromFirst }

/** A quiet tint over the pages, for long night sessions. */
@Serializable
enum class ReaderTheme {
    Paper, Sepia, Gray, Dim,

    /** Paper by day, Dim by night: follows the app's light or dark appearance (which itself follows the device on "System"). */
    System,
}

/** Which part of the screen turns the page when tapped (Flip mode); the middle always shows or hides the controls. */
@Serializable
enum class TapZones(val label: String, val edge: Float) {
    Thirds("Thirds", 1f / 3f),
    Edges("Edges", 0.22f),
    Off("Off", 0f),
}

/** How the Library orders its titles. */
@Serializable
enum class LibrarySort(val label: String) {
    LastRead("Last read"),
    Added("Recently added"),
    Title("Title A–Z"),
    Unread("Most unread"),
}

@Serializable
data class SettingsData(
    /** Erotica / pornographic titles stay hidden until the user explicitly opts in. */
    val matureEnabled: Boolean = false,
    /** Noir only: the app shows a blank cover in the app switcher (iOS) and blocks screenshots and recents thumbnails (Android). */
    val noirCover: Boolean = true,
    /** Noir only: the app asks for Face ID / the device passcode when it is opened or comes back after a moment away. */
    val noirLock: Boolean = false,
    /** Noir only: reading adult-source titles leaves no trace (no progress, history, recents, stats or search history). */
    val noirIncognito: Boolean = false,
    /** Noir mode: adds the adult-only sources and switches the app icon to its dark one. Implies [matureEnabled]. */
    val noir: Boolean = false,
    val languages: List<String> = listOf("en"),
    val theme: ThemeMode = ThemeMode.System,
    /** Saved chapters default to the compressed quality: far less storage. */
    val downloadQuality: ImageQuality = ImageQuality.DataSaver,
    val readerQuality: ImageQuality = ImageQuality.Original,
    val readerMode: ReaderMode = ReaderMode.Scroll,
    val readingDirection: ReadingDirection = ReadingDirection.LeftToRight,
    /** Panels mode: the order panels are read in, and the way its pages turn. Right to left, as manga is read. */
    val panelDirection: ReadingDirection = ReadingDirection.RightToLeft,
    val spreadMode: SpreadMode = SpreadMode.Single,
    val spreadAxis: SpreadAxis = SpreadAxis.SideBySide,
    val pairStart: PairStart = PairStart.CoverAlone,
    val readerTheme: ReaderTheme = ReaderTheme.System,
    /** Extra dimming over the page, 0 (none) to 0.6, independent of the theme tint. */
    val readerBrightness: Float = 0f,
    /** Fraction of each page edge cut off, 0 to 0.08: trims scan margins by zooming the page in a little. */
    val pageTrim: Float = 0f,
    val tapZones: TapZones = TapZones.Thirds,
    /** Android: turn pages with the volume keys while reading. */
    val volumeKeys: Boolean = false,
    /** Instant page changes and no ring spring, for motion sensitivity. */
    val reduceMotion: Boolean = false,
    /** Detect two-page scans (wider than tall) and show them as a single spread. */
    val autoWidePages: Boolean = true,
    /** Read every title as one continuous vertical strip, like a webtoon. */
    val webtoonMode: Boolean = false,
    /** Open the next chapter automatically when the end of this one is reached. */
    val chainChapters: Boolean = true,
    /**
     * Scroll mode: off (the default), each page sits apart with a gap between and a swipe settles the next page in the
     * middle of the screen; on, pages flow into one another and scroll freely. Webtoon strips are always seamless.
     */
    val seamless: Boolean = false,
    /** Scrolling only: the next chapter's pages simply follow the last page, with no end-of-chapter step in between. */
    val continuous: Boolean = false,
    /** Chapters like 21, 21.1 and 21.5 are shown as one "21" (with a small count), and read straight through as one. */
    val mergeChapters: Boolean = true,
    val librarySort: LibrarySort = LibrarySort.LastRead,
    /** Hands-free reading pace, 0 (slow) to 1 (fast): how fast the strip glides, or how long each page stays. */
    val autoReadSpeed: Float = 0.5f,
    /** While reading, keep this many of the next chapters saved on the device (0 = off). */
    val downloadAhead: Int = 0,
    /** Downloading ahead waits for Wi-Fi (or any connection that is not metered). */
    val downloadAheadWifiOnly: Boolean = true,
    /** Saved chapters are deleted once you have read them and left the reader. */
    val deleteAfterRead: Boolean = false,
    /** Newest chapter publish time the user has acknowledged on the Updates tab (ISO-8601). */
    val updatesSeenAt: String? = null,
    /** Sources whose new chapters never show up in Updates or notifications (names of [app.thraize.nori.domain.SourceKind]). */
    val mutedSources: Set<String> = emptySet(),
    /** Single titles whose new chapters never show up in Updates, Home or notifications (their ids). */
    val mutedTitles: Set<String> = emptySet(),
    /** Scanlation groups whose MangaDex uploads are hidden everywhere (MangaDex asks apps to let readers do this). */
    val blockedGroups: Set<String> = emptySet(),
    /** Explore's last applied filters, so the search works the same way next launch. */
    val exploreFilters: ExploreFilters = ExploreFilters(),
)

/** User preferences, persisted to disk. */
class Settings(
    private val store: JsonStore<SettingsData>,
    private val app: AppScope,
) {
    private val _data = MutableStateFlow(store.readOrDefault())
    val data: StateFlow<SettingsData> = _data.asStateFlow()

    /** Read everything from disk again (after a restore). */
    fun reload() { _data.value = store.readOrDefault() }

    val matureEnabled: Flow<Boolean> = data.map { it.matureEnabled }.distinctUntilChanged()
    val noir: Flow<Boolean> = data.map { it.noir }.distinctUntilChanged()

    val current: SettingsData get() = _data.value

    fun update(transform: (SettingsData) -> SettingsData) {
        _data.update(transform)
        val snapshot = _data.value
        app.scope.launch { store.write(snapshot) }
    }

    /**
     * Whether a title or chapter id may be shown anywhere: ones from adult-only sources stay out of the library,
     * history, downloads and updates unless Noir mode is on. Nothing is deleted, so turning Noir back on restores them.
     */
    fun isVisible(id: String): Boolean = !sourceOf(id).noirOnly || current.noir

    /** Reading this title should leave no trace: Noir mode with "incognito" on, and a title from an adult-only source. */
    fun isIncognito(id: String): Boolean = current.noir && current.noirIncognito && sourceOf(id).noirOnly

    /** Whether [group] is one the reader chose to hide. Group names are compared without regard to case. */
    fun isBlockedGroup(group: String?): Boolean =
        group != null && current.blockedGroups.any { it.equals(group, ignoreCase = true) }

    fun allowedRatings(): List<ContentRating> =
        if (current.matureEnabled) ContentRating.entries
        else listOf(ContentRating.Safe, ContentRating.Suggestive)
}
