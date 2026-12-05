package app.thraize.nori.data.remote.nhentai

import app.thraize.nori.core.network.NoriJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/*
 * Wire types and pure helpers for nhentai's v2 API (https://nhentai.net/api/v2/docs). Everything here is a
 * function over text or data so it can be tested with captured responses.
 */

/** A gallery in a list: no tags by name (only ids), no page list. */
@Serializable
data class NhListItem(
    val id: Int,
    @SerialName("media_id") val mediaId: String = "",
    @SerialName("english_title") val englishTitle: String = "",
    @SerialName("japanese_title") val japaneseTitle: String? = null,
    val thumbnail: String = "",
    @SerialName("num_pages") val numPages: Int = 0,
    @SerialName("tag_ids") val tagIds: List<Int> = emptyList(),
)

/** Search and browse answers wrap their rows; the popular feed is a bare array. */
@Serializable
data class NhList(val result: List<NhListItem> = emptyList())

@Serializable
data class NhTag(val id: Int, val type: String = "", val name: String = "")

@Serializable
data class NhTitle(val english: String? = null, val japanese: String? = null, val pretty: String? = null)

@Serializable
data class NhImage(val path: String = "")

@Serializable
data class NhPage(val number: Int = 0, val path: String = "")

@Serializable
data class NhGallery(
    val id: Int,
    @SerialName("media_id") val mediaId: String = "",
    val title: NhTitle = NhTitle(),
    val cover: NhImage? = null,
    val thumbnail: NhImage? = null,
    val scanlator: String? = null,
    @SerialName("upload_date") val uploadDate: Long = 0,
    val tags: List<NhTag> = emptyList(),
    @SerialName("num_pages") val numPages: Int = 0,
    @SerialName("num_favorites") val numFavorites: Int = 0,
    val pages: List<NhPage> = emptyList(),
)

@Serializable
data class NhCdn(
    @SerialName("image_servers") val imageServers: List<String> = emptyList(),
    @SerialName("thumb_servers") val thumbServers: List<String> = emptyList(),
)

fun parseList(json: String): List<NhListItem> = NoriJson.decodeFromString(NhList.serializer(), json).result

fun parsePopular(json: String): List<NhListItem> = NoriJson.decodeFromString(ListSerializer(NhListItem.serializer()), json)

fun parseGallery(json: String): NhGallery = NoriJson.decodeFromString(NhGallery.serializer(), json)

fun parseCdn(json: String): NhCdn = NoriJson.decodeFromString(NhCdn.serializer(), json)

/**
 * Tag ids that are never offered, in any list, search or detail page: "lolicon" and "shotacon" (sexualised
 * depictions of children). nhentai has its own blacklist feature, but Nori doesn't sign in, so it enforces this itself.
 */
val BlockedTagIds: Set<Int> = setOf(19440, 32341)

/** The same two tags as search terms, appended to every query so blocked galleries never fill a result page. */
const val BlockedSearchTerms = "-tag:lolicon -tag:shotacon"

val BlockedTagNames: Set<String> = setOf("lolicon", "shotacon")

fun NhListItem.isBlocked() = tagIds.any { it in BlockedTagIds }

fun NhGallery.isBlocked() = tags.any { it.id in BlockedTagIds || it.name.lowercase() in BlockedTagNames }

/** "(C99) [Circle (Artist)] Title [English] {Group}" -> "Title": the event, circle and language/group brackets are noise on a card. */
fun prettyTitle(raw: String): String {
    var s = raw.trim()
    val lead = Regex("""^(\([^)]*\)|\[[^\]]*\]|\{[^}]*\})\s*""")
    val trail = Regex("""\s*(\[[^\]]*\]|\{[^}]*\}|\([^)]*\))$""")
    while (true) {
        val m = lead.find(s)
        if (m == null || m.range.last + 1 >= s.length) break
        s = s.substring(m.range.last + 1)
    }
    while (true) {
        val m = trail.find(s)
        if (m == null || m.range.first == 0) break
        s = s.substring(0, m.range.first)
    }
    return s.trim().ifEmpty { raw.trim() }
}

/** The title a card shows: the English one, else the Japanese one, with the brackets removed. */
fun NhListItem.displayTitle(): String = prettyTitle(englishTitle.ifBlank { japaneseTitle.orEmpty() })

fun NhGallery.displayTitle(): String =
    title.pretty?.takeIf { it.isNotBlank() }
        ?: prettyTitle(title.english?.takeIf { it.isNotBlank() } ?: title.japanese.orEmpty())

/** Upload time (Unix seconds) as the ISO-8601 text the rest of the app sorts on. */
@OptIn(ExperimentalTime::class)
fun isoFromEpochSeconds(seconds: Long): String? =
    if (seconds <= 0) null else Instant.fromEpochSeconds(seconds).toString()

/** Names of one kind of tag ("artist", "parody", "character", "group", "language", "tag", "category"). */
fun NhGallery.names(type: String): List<String> = tags.filter { it.type == type }.map { it.name }

/** The reading language, as the two-letter code the rest of the app uses; nhentai marks it with a "language" tag. */
fun NhGallery.languageCode(): String? {
    val names = names("language")
    return when {
        "english" in names -> "en"
        "japanese" in names -> "ja"
        "chinese" in names -> "zh"
        "korean" in names -> "ko"
        "spanish" in names -> "es"
        "french" in names -> "fr"
        "german" in names -> "de"
        "russian" in names -> "ru"
        "portuguese" in names -> "pt"
        else -> null
    }
}

fun mediaUrl(server: String, path: String) = "${server.trimEnd('/')}/${path.trimStart('/')}"

/** "galleries/123/7.webp" -> "7.webp" */
fun pageFileName(path: String) = path.substringAfterLast('/')
