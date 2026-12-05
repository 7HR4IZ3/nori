package app.thraize.nori.data.remote

import app.thraize.nori.core.config.CacheTtl
import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.SingleFlight
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.formUrlEncode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.time.Duration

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
    /** Where answers are kept between uses and across restarts; null (tests) keeps nothing. */
    private val cache: ResponseCache? = null,
) {
    private val flight = SingleFlight<String, String>()

    /** Forget every stored answer, so the next requests go to MangaDex (pull to refresh). */
    fun forget() = cache?.clear()

    suspend fun listManga(query: MangaQuery): MangaListDto =
        decode(text("/manga", CacheTtl.LIST) { query.applyTo(this) })

    suspend fun getManga(id: String): MangaDto =
        decode<MangaSingleDto>(
            text("/manga/$id", CacheTtl.DETAIL) {
                parameter("includes[]", "cover_art")
                parameter("includes[]", "author")
            },
        ).data

    /** One page (max 500) of a manga's chapters. */
    suspend fun mangaFeed(
        mangaId: String,
        offset: Int,
        languages: List<String>,
        contentRatings: List<String>,
    ): ChapterListDto = decode(text("/manga/$mangaId/feed", CacheTtl.CHAPTERS) {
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
    })

    /** Never stored here: the base URL it hands out is short-lived (the repository keeps it for a few minutes itself). */
    suspend fun atHome(chapterId: String): AtHomeDto {
        atHomeLimiter.acquire()
        return decode(text("/at-home/server/$chapterId", ttl = null) {})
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
    ): ChapterListDto = decode(text("/manga/$mangaId/feed", CacheTtl.CHAPTERS) {
        parameter("limit", limit)
        parameter("order[readableAt]", "desc")
        parameter("includes[]", "scanlation_group")
        languages.forEach { parameter("translatedLanguage[]", it) }
        contentRatings.forEach { parameter("contentRating[]", it) }
        parameter("includeExternalUrl", 0)
        parameter("includeEmptyPages", 0)
        parameter("includeFuturePublishAt", 0)
    })

    /** The full tag dictionary; it hardly ever changes. */
    suspend fun tags(): TagListDto = decode(text("/manga/tag", CacheTtl.DICTIONARY) {})

    suspend fun statistics(ids: List<String>): StatisticsDto {
        if (ids.isEmpty()) return StatisticsDto()
        return decode(text("/statistics/manga", CacheTtl.LIST) { ids.forEach { parameter("manga[]", it) } })
    }

    private inline fun <reified T> decode(body: String): T = NoriJson.decodeFromString(body)

    /**
     * A GET answered as text. With a [ttl] the answer is kept: a fresh one is reused without a request, a stale one is
     * re-checked with its ETag, and callers asking for the same thing at the same moment share one request.
     */
    private suspend fun text(path: String, ttl: Duration?, block: HttpRequestBuilder.() -> Unit): String {
        val query = HttpRequestBuilder().apply(block).url.parameters.build().formUrlEncode()
        val key = if (query.isEmpty()) path else "$path?$query"
        return flight.run(key) {
            val stored = if (ttl != null && cache != null) withContext(Dispatchers.IO) { cache.read(key) } else null
            if (stored != null && ttl != null && stored.isFresh(ttl.inWholeMilliseconds, cache!!.now())) return@run stored.body

            val response = request(path) {
                block()
                stored?.etag?.let { header(HttpHeaders.IfNoneMatch, it) }
                stored?.lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
            }
            if (response.status == HttpStatusCode.NotModified && stored != null) {
                withContext(Dispatchers.IO) { cache?.touch(key, stored) }
                return@run stored.body
            }
            val body = response.bodyAsText()
            if (ttl != null && cache != null) {
                withContext(Dispatchers.IO) {
                    cache.write(key, body, response.headers[HttpHeaders.ETag], response.headers[HttpHeaders.LastModified])
                }
            }
            body
        }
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
                status.isSuccess() || status == HttpStatusCode.NotModified -> return response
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
