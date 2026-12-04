package app.thraize.nori.core.network

import app.thraize.nori.core.config.NoriConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

val NoriJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** Client for api.mangadex.org. */
fun createApiClient(): HttpClient = HttpClient {
    install(ContentNegotiation) { json(NoriJson) }
    install(UserAgent) { agent = NoriConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    defaultRequest { url(NoriConfig.API_BASE) }
    expectSuccess = false
}

/** Some image hosts only serve requests that name the site they belong to; add that Referer for them (and only them). */
internal fun refererFor(host: String): String? = when {
    host == "pstatic.net" || host.endsWith(".pstatic.net") -> NoriConfig.WEBTOON_WEB
    host == "readdetectiveconan.com" || host.endsWith(".readdetectiveconan.com") -> NoriConfig.MANGAPILL_WEB
    else -> null
}

private val HotlinkReferer = createClientPlugin("HotlinkReferer") {
    onRequest { request, _ ->
        if (request.headers[HttpHeaders.Referrer] == null) {
            refererFor(request.url.host)?.let { request.header(HttpHeaders.Referrer, it) }
        }
    }
}

/**
 * Client for image hosts (uploads.mangadex.org and *.mangadex.network).
 * Deliberately has no auth / extra headers: MangaDex@Home nodes are third parties.
 */
fun createImageClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = NoriConfig.USER_AGENT }
    install(HotlinkReferer)
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 15_000
    }
    expectSuccess = false
}

/**
 * Client for MANGA Plus' web API. It speaks protobuf, so there's no JSON negotiation, and the web
 * API wants a per-session token plus the web reader's origin.
 */
@OptIn(ExperimentalUuidApi::class)
fun createMangaPlusClient(): HttpClient {
    val session = Uuid.random().toString()
    return HttpClient {
        install(UserAgent) { agent = NoriConfig.USER_AGENT }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
        }
        defaultRequest {
            url(NoriConfig.MANGAPLUS_API)
            header("SESSION-TOKEN", session)
            header(HttpHeaders.Origin, NoriConfig.MANGAPLUS_WEB)
            header(HttpHeaders.Referrer, "${NoriConfig.MANGAPLUS_WEB}/")
        }
        expectSuccess = false
    }
}

/** Client for AniList's GraphQL endpoint. */
fun createAniListClient(): HttpClient = HttpClient {
    install(ContentNegotiation) { json(NoriJson) }
    install(UserAgent) { agent = NoriConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    defaultRequest { url(NoriConfig.ANILIST_API) }
    expectSuccess = false
}

/** Client for webtoons.com: a plain browser-like reader, no negotiation (pages are HTML, the episode list is read as text). */
fun createWebtoonClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = NoriConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    defaultRequest { url(NoriConfig.WEBTOON_WEB) }
    expectSuccess = false
}

/** Plain client for sites read as HTML with absolute URLs (MangaPill, WeebCentral). */
fun createHtmlClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = NoriConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    expectSuccess = false
}
