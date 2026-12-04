package app.thraize.nori.data.remote.webtoon

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.ApiException
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** A WEBTOON site language; each has its own catalog under `/{code}/`. */
data class WtLanguage(val code: String)

val WtLanguages = listOf("en", "es", "fr", "de", "id", "th").map(::WtLanguage)

/** The WEBTOON edition for the user's reading languages: the first one it publishes in, otherwise English. */
fun webtoonLanguage(preferred: List<String>): WtLanguage {
    for (code in preferred) {
        val key = if (code.equals("es-la", ignoreCase = true)) "es" else code.lowercase()
        WtLanguages.firstOrNull { it.code == key }?.let { return it }
    }
    return WtLanguages.first()
}

@Serializable
class WtEpisodeResponse(val result: WtEpisodeResult = WtEpisodeResult())

@Serializable
class WtEpisodeResult(val episodeList: List<WtEpisode> = emptyList())

@Serializable
class WtEpisode(
    val episodeNo: Int,
    val episodeTitle: String = "",
    val exposureDateMillis: Long = 0,
)

/**
 * WEBTOON's public site, read the way a browser reads it: list/title/viewer pages as HTML, plus the
 * mobile site's JSON episode list. Read-only, one request at a time, no account.
 */
class WebtoonApi(
    private val http: HttpClient,
    private val limiter: RateLimiter,
) {
    suspend fun ranking(lang: WtLanguage, tab: String): String = html(lang, "${lang.code}/ranking/$tab")

    suspend fun search(lang: WtLanguage, query: String): String =
        html(lang, "${lang.code}/search") { parameter("keyword", query) }

    /** The site redirects any slug to the real title, so the number is all that's needed. */
    suspend fun titlePage(lang: WtLanguage, titleNo: Int): String =
        html(lang, "${lang.code}/a/a/list") { parameter("title_no", titleNo) }

    suspend fun viewer(lang: WtLanguage, titleNo: Int, episodeNo: Int): String =
        html(lang, "${lang.code}/a/a/e/viewer") {
            parameter("title_no", titleNo)
            parameter("episode_no", episodeNo)
        }

    suspend fun episodes(titleNo: Int): List<WtEpisode> {
        val body = fetch("https://m.webtoons.com/api/v1/webtoon/$titleNo/episodes") {
            parameter("pageSize", 99999)
            header(HttpHeaders.Referrer, "https://m.webtoons.com/")
            header(HttpHeaders.Cookie, cookie(WtLanguages.first()))
        }
        return try {
            NoriJson.decodeFromString(WtEpisodeResponse.serializer(), body).result.episodeList
        } catch (e: Exception) {
            throw ApiException.Source("WEBTOON sent something unexpected")
        }
    }

    private suspend fun html(lang: WtLanguage, path: String, block: HttpRequestBuilder.() -> Unit = {}): String =
        fetch(path) {
            header(HttpHeaders.Cookie, cookie(lang))
            block()
        }

    private fun cookie(lang: WtLanguage) = "locale=${lang.code}; ageGatePass=true; needGDPR=false"

    private suspend fun fetch(url: String, block: HttpRequestBuilder.() -> Unit): String {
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
