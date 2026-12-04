package app.thraize.nori.data.remote.mangapill

import app.thraize.nori.data.remote.cleanText
import app.thraize.nori.data.remote.decodeEntities

/*
 * MangaPill is read as HTML. Pure parsers, tested against markup shaped like the real pages; each
 * returns what it can find and never throws on markup it doesn't know.
 */

data class MpCard(
    /** Numeric site id, e.g. 2 for One Piece. */
    val id: Int,
    val name: String,
    val cover: String?,
    val year: Int?,
    val status: String?,
)

data class MpTitlePage(
    val name: String,
    val description: String,
    val status: String?,
    val year: Int?,
    val genres: List<String>,
    val cover: String?,
)

data class MpChapterLink(
    /** `2-11201000`: the title id and the chapter number x 1000, as the site addresses chapters. */
    val key: String,
    val label: String,
)

private val DOT = RegexOption.DOT_MATCHES_ALL
private val CARD_START = Regex("""<a href="/manga/(\d+)/[^"]*"[^>]*class="relative block"[^>]*>""")
private val IMG_DATA_SRC = Regex("""<img[^>]*?data-src="([^"]+)"""")
private val CARD_TITLE = Regex("""font-black[^"]*">(.*?)</div>""", DOT)
private val CHIP = Regex("""<div class="text-xs leading-5[^"]*">(.*?)</div>""", DOT)

/** Manga cards on the home, search and genre pages: cover link, then title, then chips (type, year, status). */
fun parseCards(html: String): List<MpCard> {
    val starts = CARD_START.findAll(html).toList()
    return starts.mapIndexedNotNull { i, m ->
        val end = starts.getOrNull(i + 1)?.range?.first ?: html.length
        val segment = html.substring(m.range.last, end)
        val name = CARD_TITLE.find(segment)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: return@mapIndexedNotNull null
        val chips = CHIP.findAll(segment).map { cleanText(it.groupValues[1]) }.toList()
        MpCard(
            id = m.groupValues[1].toInt(),
            name = name,
            cover = IMG_DATA_SRC.find(segment)?.groupValues?.get(1)?.let(::decodeEntities),
            year = chips.firstNotNullOfOrNull { c -> c.takeIf { it.length == 4 }?.toIntOrNull() },
            status = chips.firstOrNull { it.lowercase() in STATUSES },
        )
    }.distinctBy { it.id }
}

private val STATUSES = setOf("publishing", "finished", "on hiatus", "discontinued", "not yet published")

private val H1 = Regex("""<h1[^>]*>(.*?)</h1>""", DOT)
private val DESCRIPTION = Regex("""<p class="text-sm text--secondary">(.*?)</p>""", DOT)
private val GENRE_LINK = Regex("""href="/search\?genre=([^"]*)"""")
private val TITLE_COVER = Regex("""<img[^>]*?data-src="([^"]+)"[^>]*class="lazy absolute""")

private fun labelled(html: String, label: String): String? =
    Regex("""<label class="text-secondary">$label</label>\s*<div>(.*?)</div>""", DOT).find(html)
        ?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }

fun parseTitlePage(html: String): MpTitlePage? {
    val name = H1.find(html)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() } ?: return null
    return MpTitlePage(
        name = name,
        description = DESCRIPTION.find(html)?.groupValues?.get(1)
            ?.replace(Regex("""<br\s*/?>"""), "\n")?.let(::cleanText)?.replace(Regex("\n{3,}"), "\n\n").orEmpty(),
        status = labelled(html, "Status")?.lowercase(),
        year = labelled(html, "Year")?.toIntOrNull(),
        genres = GENRE_LINK.findAll(html).map { decodeEntities(it.groupValues[1]) }.distinct().toList(),
        cover = TITLE_COVER.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?: IMG_DATA_SRC.find(html)?.groupValues?.get(1)?.let(::decodeEntities),
    )
}

private val CHAPTER_LINK = Regex("""<a [^>]*href="/chapters/([\d-]+)/[^"]*"[^>]*>(.*?)</a>""", DOT)

/** Every chapter link of a title page, newest first as the site lists them. */
fun parseChapters(html: String): List<MpChapterLink> =
    CHAPTER_LINK.findAll(html).map { MpChapterLink(it.groupValues[1], cleanText(it.groupValues[2])) }
        .distinctBy { it.key }
        .toList()

private val PAGE_IMG = Regex("""<img[^>]*class="js-page"[^>]*?data-src="([^"]+)"""")

/** Chapter art in reading order. */
fun parsePages(html: String): List<String> =
    PAGE_IMG.findAll(html).map { decodeEntities(it.groupValues[1]) }.toList()

/** "Chapter 12.5" -> "12.5"; null for specials without a number. */
fun chapterNumber(label: String): String? =
    Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.get(1)?.let { n ->
        if ('.' in n) n.trimEnd('0').trimEnd('.') else n.trimStart('0').ifEmpty { "0" }
    }
