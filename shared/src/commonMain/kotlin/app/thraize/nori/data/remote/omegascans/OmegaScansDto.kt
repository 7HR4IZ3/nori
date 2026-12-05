package app.thraize.nori.data.remote.omegascans

import app.thraize.nori.core.network.NoriJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/*
 * Wire types and pure helpers for Omega Scans' public JSON API (api.omegascans.org), the same one its website
 * reads. Functions over text so they can be tested with captured responses.
 */

@Serializable
data class OmMeta(
    @SerialName("current_page") val currentPage: Int = 1,
    @SerialName("last_page") val lastPage: Int = 1,
    val total: Int = 0,
)

/** A series as the search/browse feed lists it. */
@Serializable
data class OmCard(
    val id: Int,
    val title: String = "",
    @SerialName("series_slug") val slug: String = "",
    val thumbnail: String? = null,
    val status: String? = null,
    val description: String? = null,
)

@Serializable
data class OmCardPage(val meta: OmMeta = OmMeta(), val data: List<OmCard> = emptyList())

@Serializable
data class OmTag(val id: Int, val name: String = "")

/** The full series record: tags, author and a numeric id that the chapter list is keyed by. */
@Serializable
data class OmSeries(
    val id: Int,
    val title: String = "",
    @SerialName("series_slug") val slug: String = "",
    val thumbnail: String? = null,
    val description: String? = null,
    val tags: List<OmTag> = emptyList(),
    val status: String? = null,
    val author: String? = null,
    val studio: String? = null,
    @SerialName("release_year") val releaseYear: String? = null,
    @SerialName("alternative_names") val alternativeNames: String? = null,
)

@Serializable
data class OmChapterRow(
    val id: Int,
    @SerialName("chapter_name") val name: String = "",
    @SerialName("chapter_title") val title: String? = null,
    @SerialName("chapter_slug") val slug: String = "",
    /** Greater than zero while the chapter is still behind the site's paywall. */
    val price: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class OmChapterPage(val meta: OmMeta = OmMeta(), val data: List<OmChapterRow> = emptyList())

@Serializable
data class OmChapterData(val images: List<String> = emptyList())

@Serializable
data class OmChapterBody(
    @SerialName("chapter_data") val chapterData: OmChapterData? = null,
    val price: Int = 0,
)

@Serializable
data class OmChapterResponse(val chapter: OmChapterBody? = null)

fun parseCards(json: String): List<OmCard> = NoriJson.decodeFromString(OmCardPage.serializer(), json).data

fun parseSeries(json: String): OmSeries = NoriJson.decodeFromString(OmSeries.serializer(), json)

fun parseTags(json: String): List<OmTag> = NoriJson.decodeFromString(ListSerializer(OmTag.serializer()), json)

fun parseChapterPage(json: String): OmChapterPage = NoriJson.decodeFromString(OmChapterPage.serializer(), json)

/** The page image URLs of a chapter, in reading order; empty when the site answers with its paywall instead. */
fun parseChapterImages(json: String): List<String> =
    NoriJson.decodeFromString(OmChapterResponse.serializer(), json).chapter?.chapterData?.images.orEmpty()

private val NUMBER = Regex("""(\d+(?:\.\d+)?)""")

/** "Chapter 145" -> "145", "Chapter 012.5" -> "12.5", "Side story" -> null. */
fun chapterNumber(name: String): String? {
    val raw = NUMBER.find(name)?.value ?: return null
    val whole = raw.substringBefore('.').trimStart('0').ifEmpty { "0" }
    val frac = raw.substringAfter('.', "").trimEnd('0')
    return if (frac.isEmpty()) whole else "$whole.$frac"
}
