package app.thraize.nori.data.remote

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.SingleFlight
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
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

/**
 * GETs a page as text through a rate limiter, retrying a flaky network or 429/5xx a couple of times.
 *
 * Pass a [ttl] to let an answer be reused: a fresh stored one is returned without touching the network at all, a stale
 * one is re-checked with the server's `ETag` / `Last-Modified` (a 304 costs the site almost nothing), and anything
 * else is fetched and stored. Without a ttl nothing is stored: chapter page lists and the like must always be fresh.
 * Callers asking for the same URL at the same moment share one request.
 */
class HtmlFetcher(
    private val http: HttpClient,
    private val limiter: RateLimiter,
    private val cache: ResponseCache? = null,
) {
    private val flight = SingleFlight<String, String>()

    suspend fun get(url: String, ttl: Duration? = null, block: HttpRequestBuilder.() -> Unit = {}): String {
        // Some callers add query parameters in [block]; they are part of what is being asked for.
        val query = HttpRequestBuilder().apply(block).url.parameters.build().formUrlEncode()
        val key = if (query.isEmpty()) url else "$url?$query"
        return flight.run(key) { load(url, key, ttl, block) }
    }

    /** Forget every stored answer, so the next requests go to the site (pull to refresh). */
    fun forget() = cache?.clear()

    private suspend fun load(url: String, key: String, ttl: Duration?, block: HttpRequestBuilder.() -> Unit): String {
        val stored = if (ttl != null && cache != null) withContext(Dispatchers.IO) { cache.read(key) } else null
        if (stored != null && ttl != null && stored.isFresh(ttl.inWholeMilliseconds, cache!!.now())) return stored.body

        var attempt = 0
        while (true) {
            limiter.acquire()
            val response = try {
                http.get(url) {
                    block()
                    // A stale answer is re-checked rather than re-downloaded, where the site supports it.
                    stored?.etag?.let { header(HttpHeaders.IfNoneMatch, it) }
                    stored?.lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt++ >= 1) throw ApiException.Network(e)
                limiter.penalize(500)
                continue
            }
            val status = response.status
            if (status == HttpStatusCode.NotModified && stored != null) {
                withContext(Dispatchers.IO) { cache?.touch(key, stored) }
                return stored.body
            }
            if (status.value == 429 || status.value >= 500) {
                if (attempt++ >= 2) throw ApiException.Http(status.value, null)
                limiter.penalize(1_000L shl (attempt - 1))
                continue
            }
            if (!status.isSuccess()) throw ApiException.Http(status.value, null)
            val body = response.bodyAsText()
            if (ttl != null && cache != null) {
                withContext(Dispatchers.IO) {
                    cache.write(key, body, response.headers[HttpHeaders.ETag], response.headers[HttpHeaders.LastModified])
                }
            }
            return body
        }
    }
}
