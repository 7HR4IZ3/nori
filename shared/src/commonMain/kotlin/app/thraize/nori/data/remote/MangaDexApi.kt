package app.thraize.nori.data.remote

import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.core.network.RateLimiter
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

sealed class ApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Http(val status: Int, val requestId: String?) :
        ApiException("HTTP $status (request id: $requestId)")

    /** A non-MangaDex source (MANGA Plus, AniList) refused or failed; [message] is safe to show. */
    class Source(message: String) : ApiException(message)

    class Network(cause: Throwable) : ApiException("Network error: ${cause.message}", cause)
}

/**
 * Thin typed wrapper over api.mangadex.org. Every call goes through [RateLimiter] and retries
 * 429 / 5xx with growing backoff. Unauthenticated, read-only.
 */
class MangaDexApi(
    private val http: HttpClient,
    private val limiter: RateLimiter,
    /** `/at-home/server` is capped at 40 requests/min: gets its own, slower limiter. */
    private val atHomeLimiter: RateLimiter = RateLimiter(NoriConfig.AT_HOME_INTERVAL_MS),
) {
    suspend fun listManga(query: MangaQuery): MangaListDto =
        request("/manga") { query.applyTo(this) }.body()

    suspend fun getManga(id: String): MangaDto =
        request("/manga/$id") {
            parameter("includes[]", "cover_art")
            parameter("includes[]", "author")
        }.body<MangaSingleDto>().data

    /** One page (max 500) of a manga's chapters. */
    suspend fun mangaFeed(
        mangaId: String,
        offset: Int,
        languages: List<String>,
        contentRatings: List<String>,
    ): ChapterListDto = request("/manga/$mangaId/feed") {
        parameter("limit", 500)
        parameter("offset", offset)
        parameter("order[volume]", "desc")
        parameter("order[chapter]", "desc")
        parameter("includes[]", "scanlation_group")
        languages.forEach { parameter("translatedLanguage[]", it) }
        contentRatings.forEach { parameter("contentRating[]", it) }
        // Skip chapters that only link out to another site: there are no pages to read or save.
        parameter("includeExternalUrl", 0)
        parameter("includeEmptyPages", 0)
        parameter("includeFuturePublishAt", 0)
    }.body()

    suspend fun atHome(chapterId: String): AtHomeDto {
        atHomeLimiter.acquire()
        return request("/at-home/server/$chapterId") {}.body()
    }

    /**
     * The newest readable chapters of one title (the building block of the Updates feed).
     *
     * `GET /chapter` can't do this for a whole shelf: its `manga` filter takes a single id and
     * answers 400 to `manga[]`. The per-title feed is the supported way and also honors language filters.
     */
    suspend fun recentFeed(
        mangaId: String,
        languages: List<String>,
        contentRatings: List<String>,
        limit: Int = 4,
    ): ChapterListDto = request("/manga/$mangaId/feed") {
        parameter("limit", limit)
        parameter("order[readableAt]", "desc")
        parameter("includes[]", "scanlation_group")
        languages.forEach { parameter("translatedLanguage[]", it) }
        contentRatings.forEach { parameter("contentRating[]", it) }
        parameter("includeExternalUrl", 0)
        parameter("includeEmptyPages", 0)
        parameter("includeFuturePublishAt", 0)
    }.body()

    /** The full tag dictionary; only needs fetching once per session. */
    suspend fun tags(): TagListDto = request("/manga/tag") {}.body()

    suspend fun statistics(ids: List<String>): StatisticsDto {
        if (ids.isEmpty()) return StatisticsDto()
        return request("/statistics/manga") { ids.forEach { parameter("manga[]", it) } }.body()
    }

    private suspend fun request(path: String, block: HttpRequestBuilder.() -> Unit): HttpResponse {
        var attempt = 0
        while (true) {
            limiter.acquire()
            val response = try {
                http.get(path, block)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Connection-level failures (offline, DNS, timeout): one quick retry, then fail fast
                // so offline screens can fall back to saved data instead of spinning.
                if (attempt >= NETWORK_RETRIES) throw ApiException.Network(e)
                attempt++
                limiter.penalize(500)
                continue
            }

            val status = response.status
            when {
                status.isSuccess() -> return response
                status == HttpStatusCode.TooManyRequests || status.value >= 500 -> {
                    if (attempt >= NoriConfig.MAX_RETRIES) {
                        throw ApiException.Http(status.value, response.headers["X-Request-ID"])
                    }
                    attempt++
                    // Persisting after a 429 risks an IP ban, so back off hard (shared across callers).
                    limiter.penalize(backoffMs(attempt))
                }
                else -> throw ApiException.Http(status.value, response.headers["X-Request-ID"])
            }
        }
    }

    private fun backoffMs(attempt: Int): Long = 1_000L shl (attempt - 1) // 1s, 2s, 4s

    private companion object {
        const val NETWORK_RETRIES = 1
    }
}
