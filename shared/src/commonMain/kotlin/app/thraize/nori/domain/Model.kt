package app.thraize.nori.domain

import app.thraize.nori.core.config.NoriConfig
import kotlinx.serialization.Serializable

@Serializable
enum class MangaStatus { Ongoing, Completed, Hiatus, Cancelled, Unknown }

@Serializable
enum class ContentRating(val api: String) {
    Safe("safe"),
    Suggestive("suggestive"),
    Erotica("erotica"),
    Pornographic("pornographic"),
}

@Serializable
data class MangaTag(val id: String, val name: String, val group: String)

@Serializable
data class Manga(
    val id: String,
    val title: String,
    val description: String,
    val coverFile: String?,
    val authors: List<String>,
    /** MangaDex ids of the authors, for "more by this author" (empty for every other source). */
    val authorIds: List<String> = emptyList(),
    val status: MangaStatus,
    val year: Int?,
    val contentRating: ContentRating,
    val tags: List<MangaTag>,
    val originalLanguage: String?,
    /** Other sources known to carry this same title, set when lists merge duplicates; never the title's own source. */
    val alsoOn: List<SourceKind> = emptyList(),
)

@Serializable
data class MangaStats(val rating: Double?, val follows: Int?)

/** One readable chapter (a single scanlation group's upload). */
@Serializable
data class Chapter(
    val id: String,
    val mangaId: String,
    val number: String?,
    val volume: String?,
    val title: String?,
    val language: String,
    val pages: Int,
    val group: String?,
    val publishedAt: String?,
) {
    /** "Ch. 12", or "Oneshot" when the chapter has no number. */
    val label: String get() = number?.let { "Ch. $it" } ?: "Oneshot"
}

/** Ids of MANGA Plus titles and chapters start with this; MangaDex uses bare UUIDs. */
const val MANGAPLUS_PREFIX = "mp-"

/**
 * Where a title or chapter comes from. Every id carries its source: MangaDex ids are bare UUIDs,
 * everything else starts with [prefix]. The app mixes all sources in one set of lists and shows the
 * source only as a small indicator.
 */
enum class SourceKind(val prefix: String, val title: String, val noirOnly: Boolean = false) {
    MangaDex("", "MangaDex"),
    MangaPlus(MANGAPLUS_PREFIX, "MANGA Plus"),
    Webtoon("wt-", "WEBTOON"),
    MangaPill("pl-", "MangaPill"),
    WeebCentral("wc-", "WeebCentral"),

    /** Files the user imported (CBZ, PDF). Never browsed, searched or sent to a website: they are read from the device. */
    Local("lc-", "On this device"),

    /** Adult-only sources that exist only while Noir mode is on (see `NoirMode`). */
    NHentai("nh-", "nhentai", noirOnly = true),
    OmegaScans("om-", "Omega Scans", noirOnly = true),
}

/** Covers of imported files are kept in the app's own folder; this marks one so the image loader can find it. */
const val LOCAL_COVER_PREFIX = "nori-local:"

fun sourceOf(id: String): SourceKind =
    SourceKind.entries.firstOrNull { it.prefix.isNotEmpty() && id.startsWith(it.prefix) } ?: SourceKind.MangaDex

val Manga.source: SourceKind get() = sourceOf(id)
val Chapter.source: SourceKind get() = sourceOf(id)
val MangaTag.source: SourceKind get() = sourceOf(id)

val Manga.isMangaPlus: Boolean get() = source == SourceKind.MangaPlus
val Chapter.isMangaPlus: Boolean get() = source == SourceKind.MangaPlus
/** Tags of other sources aren't MangaDex tags and must never be sent to MangaDex as filters. */
val MangaTag.isMangaDexTag: Boolean get() = source == SourceKind.MangaDex

enum class CoverSize { Thumb256, Medium512, Original }

/** See https://api.mangadex.org/docs/03-manga/covers/ */
fun Manga.coverUrl(size: CoverSize): String? = coverUrlOf(id, coverFile, size)

/** MangaDex stores a file name (and has resized copies); every other source stores a complete URL. */
fun coverUrlOf(mangaId: String, coverFile: String?, size: CoverSize): String? {
    val file = coverFile ?: return null
    if (file.startsWith("http") || file.startsWith(LOCAL_COVER_PREFIX)) return file
    val base = "${NoriConfig.COVERS_BASE}/$mangaId/$file"
    return when (size) {
        CoverSize.Thumb256 -> "$base.256.jpg"
        CoverSize.Medium512 -> "$base.512.jpg"
        CoverSize.Original -> base
    }
}
