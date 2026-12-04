package app.thraize.nori.data

import app.thraize.nori.data.remote.mangaplus.MpChapter
import app.thraize.nori.data.remote.mangaplus.MpLanguage
import app.thraize.nori.data.remote.mangaplus.MpTitle
import app.thraize.nori.data.remote.mangaplus.MpTitleDetail
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.MANGAPLUS_PREFIX
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

const val MANGAPLUS_GROUP = "MANGA Plus"

fun mangaPlusMangaId(titleId: Int) = "$MANGAPLUS_PREFIX$titleId"
fun mangaPlusChapterId(chapterId: Int) = "$MANGAPLUS_PREFIX$chapterId"

/** The numeric MANGA Plus id inside one of our `mp-` ids. */
fun mangaPlusNumber(id: String): Int? = id.removePrefix(MANGAPLUS_PREFIX).toIntOrNull()

private val SCHEDULE_COMPLETED = setOf(8, 9) // completed, one-shot
private const val SCHEDULE_HIATUS = 10
private val HIATUS_TEXT = Regex("on (a )?hiatus", RegexOption.IGNORE_CASE)

/** A title as it appears in lists: no description or genres until its detail page is opened. */
fun MpTitle.toDomain() = Manga(
    id = mangaPlusMangaId(titleId),
    title = name,
    description = "",
    coverFile = portraitImageUrl.takeIf { it.isNotBlank() },
    authors = splitAuthors(author),
    status = MangaStatus.Unknown,
    year = null,
    contentRating = ContentRating.Safe,
    tags = emptyList(),
    originalLanguage = "ja",
)

fun MpTitleDetail.toDomain(): Manga {
    val ongoingStatus = when {
        labels?.releaseSchedule in SCHEDULE_COMPLETED -> MangaStatus.Completed
        labels?.releaseSchedule == SCHEDULE_HIATUS || HIATUS_TEXT.containsMatchIn(nonAppearanceInfo) -> MangaStatus.Hiatus
        else -> MangaStatus.Ongoing
    }
    return title.toDomain().copy(
        description = listOf(overview, viewingPeriod).filter { it.isNotBlank() }.joinToString("\n\n"),
        status = ongoingStatus,
        tags = genres.filter { it.name.isNotBlank() }
            .map { MangaTag(id = "${MANGAPLUS_PREFIX}tag-${it.slug.ifBlank { it.name }}", name = it.name, group = "genre") },
    )
}

/** "#123" -> "123", "#001" -> "1"; specials such as "ex" have no number and keep their name as title. */
@OptIn(ExperimentalTime::class)
fun MpChapter.toDomain(mangaId: String, lang: MpLanguage): Chapter {
    val number = name.removePrefix("#").takeIf { name.startsWith("#") }
        ?.let { raw -> raw.toIntOrNull()?.toString() ?: raw.takeIf { it.isNotBlank() } }
    val special = name.takeIf { number == null && it.isNotBlank() }
    return Chapter(
        id = mangaPlusChapterId(chapterId),
        mangaId = mangaId,
        number = number,
        volume = null,
        title = listOfNotNull(special, subTitle?.let(::withoutChapterPrefix)?.takeIf { it.isNotBlank() })
            .joinToString(" · ").ifEmpty { null },
        language = lang.code,
        // The page count is only known once the chapter is opened.
        pages = 0,
        group = MANGAPLUS_GROUP,
        publishedAt = startTimeStamp.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it.toLong()).toString() },
    )
}

private fun splitAuthors(raw: String?): List<String> =
    raw.orEmpty().split(" / ", "/").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private val CHAPTER_PREFIX = Regex("""^\S+\s+#?\d+[a-zA-Z]?\s*[:：.\-–]\s*""")

/** "Chapter 3: FOR MYSELF" -> "FOR MYSELF": the row already says "Ch. 3". Keeps the text if nothing would be left. */
internal fun withoutChapterPrefix(subTitle: String): String =
    subTitle.replace(CHAPTER_PREFIX, "").ifBlank { subTitle }
