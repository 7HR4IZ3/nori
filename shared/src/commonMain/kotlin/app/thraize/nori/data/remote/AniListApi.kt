package app.thraize.nori.data.remote

import app.thraize.nori.core.network.RateLimiter
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class AniListTitleDto(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
)

@Serializable
data class AniListMediaDto(
    val id: Int,
    val title: AniListTitleDto = AniListTitleDto(),
    val synonyms: List<String> = emptyList(),
    val format: String? = null,
    val averageScore: Int? = null,
    val favourites: Int? = null,
    val popularity: Int? = null,
    val isAdult: Boolean = false,
) {
    val names: List<String> get() = listOfNotNull(title.english, title.romaji, title.native) + synonyms
}

@Serializable
data class AniListPageDto(val media: List<AniListMediaDto> = emptyList())

@Serializable
data class AniListResponseDto(val data: Map<String, AniListPageDto?>? = null)

@Serializable
data class AniListCoverDto(val large: String? = null)

/** A title AniList says readers of another one also liked. */
@Serializable
data class AniListRecMediaDto(
    val id: Int,
    val title: AniListTitleDto = AniListTitleDto(),
    val coverImage: AniListCoverDto? = null,
    val averageScore: Int? = null,
    val format: String? = null,
    val isAdult: Boolean = false,
)

@Serializable
data class AniListRecNodeDto(val rating: Int? = null, val mediaRecommendation: AniListRecMediaDto? = null)

@Serializable
data class AniListRecNodesDto(val nodes: List<AniListRecNodeDto?> = emptyList())

@Serializable
data class AniListRecWrapDto(val recommendations: AniListRecNodesDto? = null)

@Serializable
data class AniListRecDataDto(@SerialName("Media") val media: AniListRecWrapDto? = null)

@Serializable
data class AniListRecResponseDto(val data: AniListRecDataDto? = null)

/**
 * AniList's public GraphQL API, used read-only and without an account for community scores and
 * popularity (MANGA Plus has neither). AniList allows 30 requests a minute, so lookups are
 * batched into one request with aliases and spaced out.
 */
class AniListApi(
    private val http: HttpClient,
    private val limiter: RateLimiter,
) {
    /** For each title, AniList's closest manga entries, in the same order as [titles]. */
    suspend fun search(titles: List<String>): List<List<AniListMediaDto>> {
        if (titles.isEmpty()) return emptyList()
        val vars = titles.indices.joinToString(",") { "\$s$it:String" }
        val pages = titles.indices.joinToString("\n") {
            "p$it: Page(perPage: $PER_PAGE) { media(search: \$s$it, type: MANGA, sort: SEARCH_MATCH) { $FIELDS } }"
        }
        val payload = buildJsonObject {
            put("query", "query($vars){\n$pages\n}")
            put("variables", buildJsonObject { titles.forEachIndexed { i, t -> put("s$i", t) } })
        }.toString()

        limiter.acquire()
        val response = try {
            http.post("") { setBody(TextContent(payload, ContentType.Application.Json)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException.Network(e)
        }
        if (response.status.value == 429) {
            limiter.penalize(30_000)
            throw ApiException.Http(429, null)
        }
        // A title AniList can't find is reported as an error entry, not a failed request.
        val body = runCatching { response.body<AniListResponseDto>() }.getOrNull()
            ?: throw ApiException.Http(response.status.value, null)
        return titles.indices.map { body.data?.get("p$it")?.media.orEmpty() }
    }

    /** What readers of the AniList entry [mediaId] also liked, best first. */
    suspend fun recommendations(mediaId: Int): List<AniListRecMediaDto> {
        val payload = buildJsonObject {
            put(
                "query",
                "query(\$id:Int){ Media(id:\$id, type:MANGA){ recommendations(sort:RATING_DESC, perPage:$REC_COUNT){ " +
                    "nodes{ rating mediaRecommendation{ id title{ romaji english native } coverImage{ large } averageScore format isAdult } } } } }",
            )
            put("variables", buildJsonObject { put("id", mediaId) })
        }.toString()
        limiter.acquire()
        val response = try {
            http.post("") { setBody(TextContent(payload, ContentType.Application.Json)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException.Network(e)
        }
        if (response.status.value == 429) {
            limiter.penalize(30_000)
            throw ApiException.Http(429, null)
        }
        val body = runCatching { response.body<AniListRecResponseDto>() }.getOrNull()
            ?: throw ApiException.Http(response.status.value, null)
        return body.data?.media?.recommendations?.nodes.orEmpty().mapNotNull { it?.mediaRecommendation }
    }

    private companion object {
        const val REC_COUNT = 14
        const val PER_PAGE = 6
        const val FIELDS = "id title { romaji english native } synonyms format averageScore favourites popularity isAdult"
    }
}

/** Lowercase letters and digits only, so "Kaiju No. 8" and "KAIJU NO 8" compare equal. */
internal fun normalizeTitle(title: String): String =
    title.lowercase().filter { it.isLetterOrDigit() }

/**
 * The AniList entry that is the same series as [title], or null. Only an exact title match counts:
 * a near miss (a spin-off, a sequel) would attach someone else's score to the title. When several
 * entries share the name, the most popular one is the real series.
 */
fun bestAniListMatch(title: String, candidates: List<AniListMediaDto>): AniListMediaDto? {
    val wanted = normalizeTitle(title).takeIf { it.isNotEmpty() } ?: return null
    return candidates
        .filter { !it.isAdult && it.format != "NOVEL" }
        .filter { media -> media.names.any { normalizeTitle(it) == wanted } }
        .maxByOrNull { it.popularity ?: 0 }
}
