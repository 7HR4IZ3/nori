package app.thraize.nori.data

import app.thraize.nori.data.remote.ChapterDto
import app.thraize.nori.data.remote.MangaDto
import app.thraize.nori.domain.Chapter
import app.thraize.nori.data.remote.MangaStatsDto
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject?.string(key: String): String? = this?.get(key)?.jsonPrimitive?.contentOrNull

private fun Map<String, String>.localized(preferred: String = "en"): String? =
    this[preferred] ?: values.firstOrNull()

fun MangaDto.toDomain(): Manga {
    val a = attributes
    // Prefer an English title: the main title is often romaji, English lives in altTitles.
    val title = a.title[("en")]
        ?: a.altTitles.firstNotNullOfOrNull { it["en"] }
        ?: a.title.values.firstOrNull()
        ?: a.altTitles.firstNotNullOfOrNull { it.values.firstOrNull() }
        ?: "Untitled"

    return Manga(
        id = id,
        title = title,
        description = a.description.localized().orEmpty(),
        coverFile = relationships.firstOrNull { it.type == "cover_art" }.let { it?.attributes.string("fileName") },
        authors = relationships.filter { it.type == "author" }.mapNotNull { it.attributes.string("name") }.distinct(),
        authorIds = relationships.filter { it.type == "author" }.map { it.id }.distinct(),
        status = when (a.status) {
            "ongoing" -> MangaStatus.Ongoing
            "completed" -> MangaStatus.Completed
            "hiatus" -> MangaStatus.Hiatus
            "cancelled" -> MangaStatus.Cancelled
            else -> MangaStatus.Unknown
        },
        year = a.year,
        contentRating = ContentRating.entries.firstOrNull { it.api == a.contentRating } ?: ContentRating.Safe,
        tags = a.tags.map { MangaTag(it.id, it.attributes.name.localized().orEmpty(), it.attributes.group.orEmpty()) },
        originalLanguage = a.originalLanguage,
    )
}

fun ChapterDto.toDomain(mangaId: String) = Chapter(
    id = id,
    mangaId = mangaId,
    number = attributes.chapter?.takeIf { it.isNotBlank() },
    volume = attributes.volume?.takeIf { it.isNotBlank() },
    title = attributes.title?.takeIf { it.isNotBlank() },
    language = attributes.translatedLanguage ?: "en",
    pages = attributes.pages,
    group = relationships.firstOrNull { it.type == "scanlation_group" }.let { it?.attributes.string("name") },
    publishedAt = attributes.publishAt,
)

fun MangaStatsDto.toDomain() = MangaStats(
    rating = rating?.average ?: rating?.bayesian,
    follows = follows,
)
