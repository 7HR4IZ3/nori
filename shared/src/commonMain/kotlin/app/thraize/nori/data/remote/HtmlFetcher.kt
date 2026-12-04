package app.thraize.nori.data.remote

import app.thraize.nori.core.network.RateLimiter
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/** GETs a page as text through a rate limiter, retrying a flaky network or 429/5xx a couple of times. */
class HtmlFetcher(
    private val http: HttpClient,
    private val limiter: RateLimiter,
) {
    suspend fun get(url: String, block: HttpRequestBuilder.() -> Unit = {}): String {
        var attempt = 0
        while (true) {
            limiter.acquire()
            val response = try {
                http.get(url, block)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt++ >= 1) throw ApiException.Network(e)
                limiter.penalize(500)
                continue
            }
            val status = response.status
            if (status.value == 429 || status.value >= 500) {
                if (attempt++ >= 2) throw ApiException.Http(status.value, null)
                limiter.penalize(1_000L shl (attempt - 1))
                continue
            }
            if (!status.isSuccess()) throw ApiException.Http(status.value, null)
            return response.bodyAsText()
        }
    }
}
