package app.thraize.nori.data.remote.webtoon

import app.thraize.nori.data.remote.cleanText
import app.thraize.nori.data.remote.decodeEntities

/*
 * WEBTOON has no public API for browsing, so list, title and viewer pages are read as HTML.
 * Everything here is a pure function over page text so a layout change shows up as a failing test,
 * not a crash. Each parser returns what it can find and never throws on markup it doesn't know.
 */

data class WtCard(
    val titleNo: Int,
    val name: String,
    val author: String?,
    val genre: String?,
    val cover: String?,
)

data class WtTitlePage(
    val name: String,
    val genre: String?,
    val authors: List<String>,
    val summary: String,
    /** "UPEVERY FRIDAY", "COMPLETED"... as the page words it. */
    val schedule: String,
    val cover: String?,
)

private val DOT = RegexOption.DOT_MATCHES_ALL
private val CARD = Regex("""(<a\s[^>]*data-title-no="(\d+)"[^>]*>)(.*?)</a>""", DOT)
private val IMG_SRC = Regex("""<img\s[^>]*?src="([^"]+)"""")
private val TITLE = Regex("""<strong class="title">(.*?)</strong>""", DOT)
private val AUTHOR = Regex("""<div class="author">(.*?)</div>""", DOT)
private val GENRE = Regex("""<div class="genre">(.*?)</div>""", DOT)

/** Title cards on a ranking or search page; only ORIGINALS (the editorial series), not CANVAS. */
fun parseCards(html: String): List<WtCard> =
    CARD.findAll(html).mapNotNull { m ->
        val tag = m.groupValues[1]
        if (attr(tag, "data-webtoon-type").let { it != null && it != "WEBTOON" }) return@mapNotNull null
        val body = m.groupValues[3]
        val name = TITLE.find(body)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: IMG_ALT.find(body)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        WtCard(
            titleNo = m.groupValues[2].toInt(),
            name = name,
            author = AUTHOR.find(body)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() },
            genre = (GENRE.find(body)?.groupValues?.get(1)?.let(::cleanText) ?: attr(tag, "data-genre")?.lowercase()?.replaceFirstChar { it.uppercase() })
                ?.takeIf { it.isNotBlank() },
            cover = IMG_SRC.find(body)?.groupValues?.get(1)?.let(::decodeEntities),
        )
    }.distinctBy { it.titleNo }.toList()

private val IMG_ALT = Regex("""<img\s[^>]*?alt="([^"]*)"""")
private val SUBJ = Regex("""<h1 class="subj">(.*?)</h1>""", DOT)
private val GENRE_H2 = Regex("""<h2 class="genre[^"]*">(.*?)</h2>""", DOT)
private val AUTHOR_AREA = Regex("""<div class="author_area">(.*?)</div>""", DOT)
private val BUTTON = Regex("""<button.*?</button>""", DOT)
private val SUMMARY = Regex("""<p class="summary">(.*?)</p>""", DOT)
private val DAY_INFO = Regex("""<p class="day_info">(.*?)</p>""", DOT)
private val OG_IMAGE = Regex("""<meta property="og:image" content="([^"]+)"""")

fun parseTitlePage(html: String): WtTitlePage? {
    val name = SUBJ.find(html)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() } ?: return null
    val authors = AUTHOR_AREA.find(html)?.groupValues?.get(1).orEmpty()
        .replace(BUTTON, "")
        .let(::cleanText)
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    return WtTitlePage(
        name = name,
        genre = GENRE_H2.find(html)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() },
        authors = authors,
        summary = SUMMARY.find(html)?.groupValues?.get(1)?.replace(Regex("""<br\s*/?>"""), "\n")?.let(::cleanText).orEmpty(),
        schedule = DAY_INFO.find(html)?.groupValues?.get(1)?.let(::cleanText).orEmpty(),
        cover = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities),
    )
}

private val IMAGE_LIST = Regex("""<div[^>]*id="_imageList"[^>]*>(.*?)</div>""", DOT)
private val DATA_URL = Regex("""data-url="([^"]+)"""")

/** Chapter art in reading order. Empty when the episode isn't free to read (the list isn't rendered). */
fun parseViewerImages(html: String): List<String> =
    IMAGE_LIST.find(html)?.groupValues?.get(1)?.let { block ->
        DATA_URL.findAll(block).map { decodeEntities(it.groupValues[1]) }.toList()
    }.orEmpty()

private fun attr(tag: String, name: String): String? =
    Regex("""\b${Regex.escape(name)}="([^"]*)"""").find(tag)?.groupValues?.get(1)
