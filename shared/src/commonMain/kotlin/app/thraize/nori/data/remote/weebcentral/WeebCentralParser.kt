package app.thraize.nori.data.remote.weebcentral

import app.thraize.nori.data.remote.cleanText
import app.thraize.nori.data.remote.decodeEntities

/*
 * WeebCentral is read as HTML: a search fragment, a series page, a chapter-list fragment and an
 * image-list fragment. Pure parsers, tested against markup shaped like the real pages.
 */

data class WcCard(
    /** 26-character series id (ULID). */
    val id: String,
    val name: String,
)

data class WcSeriesPage(
    val name: String,
    val authors: List<String>,
    val status: String?,
    val year: Int?,
    val tags: List<String>,
    val description: String,
)

data class WcChapterLink(
    val id: String,
    val label: String,
    /** ISO-8601 as the page prints it. */
    val publishedAt: String?,
)

private val DOT = RegexOption.DOT_MATCHES_ALL
private val CARD = Regex("""<article class="bg-base-300[^"]*">(.*?)(?=<article class="bg-base-300|\z)""", DOT)
private val SERIES_HREF = Regex("""/series/([0-9A-Z]{26})""")
private val COVER_ALT = Regex("""alt="([^"]*?) cover"""")

fun parseCards(html: String): List<WcCard> =
    CARD.findAll(html).mapNotNull { m ->
        val body = m.groupValues[1]
        val id = SERIES_HREF.find(body)?.groupValues?.get(1) ?: return@mapNotNull null
        val name = COVER_ALT.find(body)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        WcCard(id, name)
    }.distinctBy { it.id }.toList()

/** The cover is addressed by series id; the JPEG fallback decodes everywhere (the WebP variants are optional). */
fun coverUrl(seriesId: String) = "https://temp.compsci88.com/cover/fallback/$seriesId.jpg"

private val H1 = Regex("""<h1[^>]*>(.*?)</h1>""", DOT)
private val DESCRIPTION = Regex("""<strong>Description</strong>\s*<p[^>]*>(.*?)</p>""", DOT)
private val ANCHOR_TEXT = Regex("""<a [^>]*>(.*?)</a>""", DOT)

/** The `<li>` whose `<strong>` is [label] (e.g. "Author(s):"), as raw html. */
private fun item(html: String, label: String): String? =
    Regex("""<li[^>]*>\s*<strong>\s*${Regex.escape(label)}\s*</strong>(.*?)</li>""", DOT).find(html)?.groupValues?.get(1)

fun parseSeriesPage(html: String): WcSeriesPage? {
    val name = H1.find(html)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() } ?: return null
    fun links(label: String) = item(html, label)?.let { block ->
        ANCHOR_TEXT.findAll(block).map { cleanText(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
    }.orEmpty()
    return WcSeriesPage(
        name = name,
        authors = links("Author(s):"),
        status = links("Status:").firstOrNull()?.lowercase(),
        year = item(html, "Released:")?.let(::cleanText)?.toIntOrNull(),
        tags = links("Tags(s):"),
        description = DESCRIPTION.find(html)?.groupValues?.get(1)?.replace(Regex("""<br\s*/?>"""), "\n")?.let(::cleanText).orEmpty(),
    )
}

private val CHAPTER_ITEM = Regex("""<a href="/chapters/([0-9A-Z]{26})"[^>]*>(.*?)</a>""", DOT)
private val CHAPTER_NAME = Regex("""<span class="">(.*?)</span>""", DOT)
private val DATETIME = Regex("""datetime="([^"]+)"""")

/** The series' full chapter list, newest first as the site prints it. */
fun parseChapters(html: String): List<WcChapterLink> =
    CHAPTER_ITEM.findAll(html).mapNotNull { m ->
        val body = m.groupValues[2]
        val label = CHAPTER_NAME.find(body)?.groupValues?.get(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        WcChapterLink(m.groupValues[1], label, DATETIME.find(body)?.groupValues?.get(1))
    }.distinctBy { it.id }.toList()

private val IMG_SRC = Regex("""<img[^>]*?src="(https?://[^"]+)"""")

/** Chapter art in reading order (site chrome such as badges is served from relative paths and ignored). */
fun parsePages(html: String): List<String> =
    IMG_SRC.findAll(html).map { decodeEntities(it.groupValues[1]) }.toList()

private val CHAPTER_NO = Regex("""chapter\s*#?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

/** "Chapter 12.5" and "Volume 2 Chapter 12.5" -> "12.5"; a bare "12" -> "12"; "Volume 3" or "Special" -> null. */
fun chapterNumber(label: String): String? {
    val n = CHAPTER_NO.find(label)?.groupValues?.get(1)
        ?: label.trim().takeIf { it.matches(Regex("""\d+(\.\d+)?""")) }
        ?: return null
    return if ('.' in n) n.trimEnd('0').trimEnd('.') else n.trimStart('0').ifEmpty { "0" }
}
