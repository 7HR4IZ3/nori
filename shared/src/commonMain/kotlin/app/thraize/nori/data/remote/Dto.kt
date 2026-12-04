package app.thraize.nori.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class MangaListDto(
    val data: List<MangaDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class MangaDto(
    val id: String,
    val attributes: MangaAttributesDto = MangaAttributesDto(),
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
data class MangaAttributesDto(
    val title: Map<String, String> = emptyMap(),
    val altTitles: List<Map<String, String>> = emptyList(),
    val description: Map<String, String> = emptyMap(),
    val originalLanguage: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val contentRating: String? = null,
    val tags: List<TagDto> = emptyList(),
    val lastChapter: String? = null,
)

@Serializable
data class TagDto(
    val id: String,
    val attributes: TagAttributesDto = TagAttributesDto(),
)

@Serializable
data class TagAttributesDto(
    val name: Map<String, String> = emptyMap(),
    val group: String? = null,
)

/** `attributes` is only present when the relationship type was requested via `includes[]`. */
@Serializable
data class RelationshipDto(
    val id: String,
    val type: String,
    val attributes: JsonObject? = null,
)

@Serializable
data class MangaSingleDto(val data: MangaDto)

/** `GET /manga/tag`: every tag MangaDex knows about, with its group (genre, theme, ...). */
@Serializable
data class TagListDto(val data: List<TagDto> = emptyList())

@Serializable
data class ChapterListDto(
    val data: List<ChapterDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class ChapterDto(
    val id: String,
    val attributes: ChapterAttributesDto = ChapterAttributesDto(),
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
data class ChapterAttributesDto(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val translatedLanguage: String? = null,
    val pages: Int = 0,
    val publishAt: String? = null,
    val externalUrl: String? = null,
)

/** `GET /at-home/server/{chapterId}`: everything needed to build page URLs. */
@Serializable
data class AtHomeDto(
    val baseUrl: String,
    val chapter: AtHomeChapterDto,
)

@Serializable
data class AtHomeChapterDto(
    val hash: String,
    val data: List<String> = emptyList(),
    val dataSaver: List<String> = emptyList(),
)

@Serializable
data class StatisticsDto(
    val statistics: Map<String, MangaStatsDto> = emptyMap(),
)

@Serializable
data class MangaStatsDto(
    val follows: Int? = null,
    val rating: RatingDto? = null,
)

@Serializable
data class RatingDto(
    val average: Double? = null,
    val bayesian: Double? = null,
)
