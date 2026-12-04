package app.thraize.nori.data.remote.mangaplus

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.ApiException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf

/** A language MANGA Plus publishes in. Title ids differ per language, so a title belongs to exactly one. */
data class MpLanguage(val code: String, val api: String, val proto: Int)

val MpLanguages = listOf(
    MpLanguage("en", "eng", MP_ENGLISH),
    MpLanguage("es", "esp", MP_SPANISH),
    MpLanguage("fr", "fra", MP_FRENCH),
    MpLanguage("id", "ind", MP_INDONESIAN),
    MpLanguage("pt-br", "ptb", MP_PORTUGUESE_BR),
    MpLanguage("ru", "rus", MP_RUSSIAN),
    MpLanguage("th", "tha", MP_THAI),
    MpLanguage("de", "deu", MP_GERMAN),
    MpLanguage("vi", "vie", MP_VIETNAMESE),
)

/**
 * The MANGA Plus edition to browse for the user's reading languages: the first one MANGA Plus
 * publishes in (Latin-American Spanish maps to its Spanish edition), otherwise English.
 */
fun mangaPlusLanguage(preferred: List<String>): MpLanguage {
    for (code in preferred) {
        val key = if (code.equals("es-la", ignoreCase = true)) "es" else code.lowercase()
        MpLanguages.firstOrNull { it.code == key }?.let { return it }
    }
    return MpLanguages.first()
}

fun mpLanguageOf(proto: Int): MpLanguage = MpLanguages.firstOrNull { it.proto == proto } ?: MpLanguages.first()

enum class MpQuality(val api: String) { Low("low"), High("high"), SuperHigh("super_high") }

/**
 * Thin typed wrapper over MANGA Plus' web API (jumpg-webapi.tokyo-cdn.com). Unofficial and
 * undocumented: it only reads what the public web reader itself reads, one request at a time,
 * and turns every failure into an [ApiException] the UI can show.
 */
@OptIn(ExperimentalSerializationApi::class)
class MangaPlusApi(
    private val http: HttpClient,
    private val limiter: RateLimiter,
) {
    suspend fun ranking(lang: MpLanguage): List<MpTitle> =
        call("title_list/rankingV2", lang, "lang" to lang.api, "type" to "hottest")
            .ranking?.ranked.orEmpty().flatMap { it.titles }.forLanguage(lang)

    suspend fun allTitles(lang: MpLanguage): List<MpTitle> =
        call("title_list/allV2", lang)
            .allTitles?.groups.orEmpty().flatMap { it.titles }.forLanguage(lang)

    /** Currently serialized titles with their genre tags (only the v3 list carries genres; "all" isn't a valid type). */
    suspend fun serializingWithGenres(lang: MpLanguage): List<MpAllTitlesV3Entry> =
        call("title_list/all_v3", lang, "type" to "serializing", "lang" to lang.api)
            .allTitlesV3?.titles.orEmpty()
            .filter { it.title.titleId != 0 && it.title.language == lang.proto }
            .distinctBy { it.title.titleId }

    /** Titles with a recent chapter, newest update first. */
    suspend fun latest(lang: MpLanguage): List<MpTitle> {
        val home = call("web/web_homeV4", lang, "lang" to lang.api).webHome ?: return emptyList()
        val updated = home.groups.flatMap { it.titles } + listOfNotNull(home.featured?.title)
        return updated
            .sortedByDescending { it.updatedAt }
            .flatMap { it.latestChapters }
            .map { it.title }
            .forLanguage(lang)
    }

    suspend fun titleDetail(titleId: Int, lang: MpLanguage): MpTitleDetail =
        call("title_detailV3", lang, "title_id" to titleId.toString())
            .titleDetail ?: throw ApiException.Source("MANGA Plus has no such title")

    suspend fun viewer(chapterId: Int, lang: MpLanguage, quality: MpQuality): MpViewer =
        call(
            "manga_viewer_v3", lang,
            "chapter_id" to chapterId.toString(),
            // Double-page scans arrive as two single pages, which suits every reader mode.
            "split" to "yes",
            "img_quality" to quality.api,
        ).viewer ?: throw ApiException.Source("MANGA Plus returned no pages")

    private fun List<MpTitle>.forLanguage(lang: MpLanguage) =
        filter { it.titleId != 0 && it.language == lang.proto }.distinctBy { it.titleId }

    private suspend fun call(path: String, lang: MpLanguage, vararg params: Pair<String, String>): MpSuccess {
        var attempt = 0
        while (true) {
            limiter.acquire()
            val response = try {
                // Relative on purpose: a leading slash would replace the client's /api/ base path.
                http.get(path.trimStart('/')) {
                    params.forEach { (k, v) -> parameter(k, v) }
                    parameter("clang", lang.api)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt++ >= 1) throw ApiException.Network(e)
                limiter.penalize(500)
                continue
            }
            val status = response.status
            if (status == HttpStatusCode.TooManyRequests || status.value >= 500) {
                if (attempt++ >= MAX_RETRIES) throw ApiException.Http(status.value, null)
                limiter.penalize(1_000L shl (attempt - 1))
                continue
            }
            if (!status.isSuccess()) throw ApiException.Http(status.value, null)

            val decoded = try {
                ProtoBuf.decodeFromByteArray(MpResponse.serializer(), response.body<ByteArray>())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw ApiException.Source("MANGA Plus sent something unexpected")
            }
            decoded.success?.let { return it }
            val popup = decoded.error?.englishPopup
            throw ApiException.Source(popup?.body?.takeIf { it.isNotBlank() } ?: "MANGA Plus said no")
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}
