package app.thraize.nori.data.remote

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.parameter

enum class MangaOrder(val apiKey: String) {
    FollowedCount("followedCount"),
    Rating("rating"),
    CreatedAt("createdAt"),
    LatestUploadedChapter("latestUploadedChapter"),
    UpdatedAt("updatedAt"),
    Relevance("relevance"),
    Title("title"),
    Year("year"),
}

/** Parameters for `GET /manga`. Data class so it doubles as a cache key. */
data class MangaQuery(
    val limit: Int = 20,
    val offset: Int = 0,
    val title: String? = null,
    val order: MangaOrder? = null,
    val descending: Boolean = true,
    val includedTags: List<String> = emptyList(),
    val excludedTags: List<String> = emptyList(),
    val statuses: List<String> = emptyList(),
    val publicationDemographic: List<String> = emptyList(),
    val year: Int? = null,
    val contentRatings: List<String> = emptyList(),
    val translatedLanguages: List<String> = emptyList(),
    val originalLanguages: List<String> = emptyList(),
    val hasAvailableChapters: Boolean = true,
    /** MangaDex author id: only titles this person wrote or drew. */
    val authorOrArtist: String? = null,
) {
    fun applyTo(builder: HttpRequestBuilder) = with(builder) {
        parameter("limit", limit)
        if (offset > 0) parameter("offset", offset)
        title?.takeIf { it.isNotBlank() }?.let { parameter("title", it) }
        authorOrArtist?.let { parameter("authorOrArtist", it) }
        order?.let { parameter("order[${it.apiKey}]", if (descending) "desc" else "asc") }
        // Reference expansion: one request instead of N follow-ups for covers / authors.
        parameter("includes[]", "cover_art")
        parameter("includes[]", "author")
        includedTags.forEach { parameter("includedTags[]", it) }
        excludedTags.forEach { parameter("excludedTags[]", it) }
        statuses.forEach { parameter("status[]", it) }
        publicationDemographic.forEach { parameter("publicationDemographic[]", it) }
        year?.let { parameter("year", it) }
        contentRatings.forEach { parameter("contentRating[]", it) }
        translatedLanguages.forEach { parameter("availableTranslatedLanguage[]", it) }
        originalLanguages.forEach { parameter("originalLanguage[]", it) }
        if (hasAvailableChapters) parameter("hasAvailableChapters", "true")
    }
}
