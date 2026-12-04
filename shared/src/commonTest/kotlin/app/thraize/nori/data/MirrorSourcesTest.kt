package app.thraize.nori.data

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.core.network.refererFor
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.mangapill.chapterNumber as pillNumber
import app.thraize.nori.data.remote.mangapill.parseCards as pillCards
import app.thraize.nori.data.remote.mangapill.parseChapters as pillChapters
import app.thraize.nori.data.remote.mangapill.parsePages as pillPages
import app.thraize.nori.data.remote.mangapill.parseTitlePage as pillTitle
import app.thraize.nori.data.remote.weebcentral.chapterNumber as wcNumber
import app.thraize.nori.data.remote.weebcentral.parseCards as wcCards
import app.thraize.nori.data.remote.weebcentral.parseChapters as wcChapters
import app.thraize.nori.data.remote.weebcentral.parsePages as wcPages
import app.thraize.nori.data.remote.weebcentral.parseSeriesPage as wcSeries
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.sourceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val PILL_SEARCH = """
<div class="my-3 grid">
 <div>
  <a href="/manga/2/one-piece" class="relative block"><figure class="w-full"><img data-src="https://cdn.readdetectiveconan.com/file/mangapill/i/2.webp?h=abc" alt="One Piece One Piece" class="lazy"/></figure></a>
  <div class="flex flex-col justify-end"><a href="/manga/2/one-piece" class="mb-2"><div class="mt-3 font-black leading-tight line-clamp-2">One Piece</div></a>
   <div class="flex flex-wrap gap-1 mt-1"><div class="text-xs leading-5 bg-purple-500 text-black rounded px-1">manga</div><div class="text-xs leading-5 bg-orange-500 text-black rounded px-1">1997</div><div class="text-xs leading-5 bg-green-500 text-black rounded px-1">publishing</div></div></div>
 </div>
 <div>
  <a href="/manga/6/naruto" class="relative block"><figure><img data-src="https://cdn.readdetectiveconan.com/file/mangapill/i/6.jpeg" alt="Naruto Naruto" class="lazy"/></figure></a>
  <div><a href="/manga/6/naruto" class="mb-2"><div class="mt-3 font-black leading-tight line-clamp-2">Naruto &amp; Co</div></a></div>
 </div>
</div>
"""

private val PILL_TITLE = """
<h1 class="font-bold text-lg md:text-2xl">One Piece</h1>
<div class="mb-3"><p class="text-sm text--secondary">Gol D. Roger said &#34;find it&#34;.<br/> <br/> Twenty-two years later&hellip;</p></div>
<div class="grid"><div><label class="text-secondary">Type</label><div>manga</div></div><div><label class="text-secondary">Status</label><div>publishing</div></div><div><label class="text-secondary">Year</label><div>1997</div></div></div>
<div class="mb-3"><label class="text-secondary">Genres</label><a class="text-sm mr-1 text-brand" href="/search?genre=Action">Action</a><a class="text-sm mr-1 text-brand" href="/search?genre=Super Power">Super Power</a></div>
<img data-src="https://cdn.readdetectiveconan.com/file/mangapill/i/2.webp?h=abc" alt="One Piece" loading="lazy" class="lazy absolute inset-0 w-full h-full" />
<div id="chapters" class="p-3"><div data-filter-list>
 <a class="border p-1" href="/chapters/2-11201000/one-piece-chapter-1201" title=" Chapter 1201">Chapter 1201</a>
 <a class="border p-1" href="/chapters/2-11200500/one-piece-chapter-1200-5" title=" Chapter 1200.5">Chapter 1200.5</a>
 <a class="border p-1" href="/chapters/2-10001000/one-piece-chapter-1" title=" Chapter 1">Chapter 1</a>
</div></div>
"""

private val PILL_CHAPTER = """
<img class="js-page" data-src="https://cdn.readdetectiveconan.com/file/mangap/2/10001000/1.jpeg?t=1668064755" alt="p1" loading="lazy" width="1066"/>
<img class="js-page" data-src="https://cdn.readdetectiveconan.com/file/mangap/2/10001000/2.jpeg?t=1668064755" alt="p2" loading="lazy"/>
<img src="/static/logo.png" alt="logo">
"""

private val WC_SEARCH = """
<article class="bg-base-300 flex gap-4 p-4"><section><a href="https://weebcentral.com/series/01J76XY7E9FNDZ1DBBM6PBJPFK/One-Piece">
 <picture><img src="https://temp.compsci88.com/cover/fallback/01J76XY7E9FNDZ1DBBM6PBJPFK.jpg" alt="One Piece cover"></picture></a></section></article>
<article class="bg-base-300 flex gap-4 p-4"><section><a href="https://weebcentral.com/series/01J76XYAAAAAAAAAAAAAAAAAAA/Other-Series">
 <picture><img src="x.jpg" alt="Other &amp; Series cover"></picture></a></section></article>
"""

private val WC_SERIES = """
<h1 class="text-2xl font-bold">One Piece</h1>
<ul><li><strong>Author(s): </strong> <span><a href="https://weebcentral.com/search?author=ODA+Eiichiro">ODA Eiichiro</a></span></li>
<li><strong>Tags(s): </strong> <span><a href="x">Action</a>,</span> <span><a href="x">Adventure</a></span></li>
<li><strong>Type: </strong> <a href="x">Manga</a></li>
<li><strong>Status: </strong> <a href="x">Ongoing</a></li>
<li><strong>Released: </strong> <span>1997</span></li>
<li><strong>Description</strong> <p class="whitespace-pre-wrap break-words">As a child, Luffy&#39;s dream.<br>Next line.</p></li></ul>
"""

private val WC_CHAPTERS = """
<div class="flex"><a href="/chapters/01M8DD2S0DH4GNQ9WC2SBN0DXD" class="hover"><span class="grow"><span class="">Chapter 1200</span></span><time datetime="2026-11-27T02:24:19.982Z">x</time></a><input type="checkbox" value="01M8DD2S0DH4GNQ9WC2SBN0DXD"></div>
<div class="flex"><a href="/chapters/01J76XYYR7VK2XCSHBZT8BZ4C2" class="hover"><span class="grow"><span class="">Volume 1 Chapter 1</span></span><time datetime="2022-01-01T00:00:00Z">x</time></a></div>
<div class="flex"><a href="/chapters/01J76XYYR7VK2XCSHBZT8BZ4C9" class="hover"><span class="grow"><span class="">Special</span></span></a></div>
"""

private val WC_IMAGES = """
<img src="/static/images/chapter-badge.svg">
<img src="https://hot.planeptune.us/manga/One-Piece/0001-001.png" width="800">
<img src="https://hot.planeptune.us/manga/One-Piece/0001-002.png" width="800">
"""

class MirrorSourcesTest {
    @Test
    fun mangaPillCardsHaveIdsCoversAndChipsAndSkipCardsWithoutTitles() {
        val cards = pillCards(PILL_SEARCH)

        assertEquals(listOf(2, 6), cards.map { it.id })
        assertEquals("https://cdn.readdetectiveconan.com/file/mangapill/i/2.webp?h=abc", cards[0].cover)
        assertEquals(1997, cards[0].year)
        assertEquals("publishing", cards[0].status)
        assertEquals("Naruto & Co", cards[1].name)
    }

    @Test
    fun mangaPillTitlePageGivesDescriptionStatusGenresAndAllChapters() {
        val page = pillTitle(PILL_TITLE)!!

        assertEquals("One Piece", page.name)
        assertEquals("Gol D. Roger said \"find it\".\n\nTwenty-two years later…", page.description)
        assertEquals("publishing", page.status)
        assertEquals(1997, page.year)
        assertEquals(listOf("Action", "Super Power"), page.genres)
        assertEquals("https://cdn.readdetectiveconan.com/file/mangapill/i/2.webp?h=abc", page.cover)
        assertEquals(listOf("2-11201000", "2-11200500", "2-10001000"), pillChapters(PILL_TITLE).map { it.key })
        assertEquals("1200.5", pillNumber("Chapter 1200.5"))
        assertEquals("1", pillNumber("Chapter 001"))
    }

    @Test
    fun mangaPillPagesAreOnlyTheChapterArt() {
        assertEquals(2, pillPages(PILL_CHAPTER).size)
        assertEquals(emptyList(), pillPages("<html>new layout</html>"))
        assertNull(pillTitle("<html>new layout</html>"))
    }

    @Test
    fun weebCentralCardsUseTheSeriesIdAndADeterministicCover() {
        val cards = wcCards(WC_SEARCH)

        assertEquals(listOf("01J76XY7E9FNDZ1DBBM6PBJPFK", "01J76XYAAAAAAAAAAAAAAAAAAA"), cards.map { it.id })
        assertEquals("Other & Series", cards[1].name)
        assertEquals(
            "https://temp.compsci88.com/cover/fallback/01J76XY7E9FNDZ1DBBM6PBJPFK.jpg",
            app.thraize.nori.data.remote.weebcentral.coverUrl(cards[0].id),
        )
    }

    @Test
    fun weebCentralSeriesPageAndChapters() {
        val page = wcSeries(WC_SERIES)!!

        assertEquals("One Piece", page.name)
        assertEquals(listOf("ODA Eiichiro"), page.authors)
        assertEquals(listOf("Action", "Adventure"), page.tags)
        assertEquals("ongoing", page.status)
        assertEquals(1997, page.year)
        assertEquals("As a child, Luffy's dream.\nNext line.", page.description)

        val chapters = wcChapters(WC_CHAPTERS)
        assertEquals(3, chapters.size)
        assertEquals("2026-11-27T02:24:19.982Z", chapters[0].publishedAt)
        assertNull(chapters[2].publishedAt)
        assertEquals("1200", wcNumber("Chapter 1200"))
        assertEquals("1", wcNumber("Volume 1 Chapter 1"))
        assertEquals("12.5", wcNumber("Chapter 12.50"))
        assertNull(wcNumber("Special"))
        assertNull(wcNumber("Volume 3"))
    }

    @Test
    fun weebCentralPagesIgnoreSiteChrome() {
        assertEquals(
            listOf("https://hot.planeptune.us/manga/One-Piece/0001-001.png", "https://hot.planeptune.us/manga/One-Piece/0001-002.png"),
            wcPages(WC_IMAGES),
        )
    }

    @Test
    fun mangaPillSourceBuildsChaptersAndRequestsWithTheRefererItsCdnDemands() = runTest {
        val engine = MockEngine { request ->
            respond(if ("/chapters/" in request.url.encodedPath) PILL_CHAPTER else PILL_TITLE, HttpStatusCode.OK)
        }
        val source = MangaPillSource(HtmlFetcher(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)))

        val manga = source.manga("pl-2")
        val chapters = source.chapters("pl-2")
        val pages = source.pages("pl-2-10001000", ImageQuality.Original)

        assertEquals(MangaStatus.Ongoing, manga.status)
        assertEquals(ContentRating.Safe, manga.contentRating)
        assertEquals(listOf("pl-2-11201000", "pl-2-11200500", "pl-2-10001000"), chapters.map { it.id })
        assertEquals(listOf("1201", "1200.5", "1"), chapters.map { it.number })
        assertNull(chapters.first().publishedAt)
        assertEquals(listOf("1.jpeg", "2.jpeg"), pages.names)
        assertEquals("https://mangapill.com/", pages.request(0).headers["Referer"])
        assertEquals("https://mangapill.com/", refererFor("cdn.readdetectiveconan.com"))
        assertEquals(false, pages.request(0).reportToMangaDexNetwork)
    }

    @Test
    fun weebCentralSourceBuildsChaptersWithDatesAndRejectsMalformedIds() = runTest {
        val engine = MockEngine { request ->
            respond(
                when {
                    "full-chapter-list" in request.url.encodedPath -> WC_CHAPTERS
                    "/images" in request.url.encodedPath -> WC_IMAGES
                    else -> WC_SERIES
                },
                HttpStatusCode.OK,
            )
        }
        val source = WeebCentralSource(HtmlFetcher(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)))

        val chapters = source.chapters("wc-01J76XY7E9FNDZ1DBBM6PBJPFK")
        val pages = source.pages("wc-01J76XYYR7VK2XCSHBZT8BZ4C2", ImageQuality.Original)

        assertEquals("1200", chapters.first().number)
        assertEquals("2026-11-27T02:24:19.982Z", chapters.first().publishedAt)
        assertEquals(2, pages.names.size)
        assertTrue(runCatching { source.manga("wc-not-an-id") }.isFailure)
        assertEquals(SourceKind.WeebCentral, sourceOf("wc-01J76XY7E9FNDZ1DBBM6PBJPFK"))
        assertEquals(SourceKind.MangaPill, sourceOf("pl-2-10001000"))
    }

    @Test
    fun adultTagsRaiseTheRatingSoTheEighteenPlusSettingApplies() {
        assertEquals(ContentRating.Pornographic, ratingFor(listOf("Action", "Hentai")))
        assertEquals(ContentRating.Suggestive, ratingFor(listOf("Ecchi")))
        assertEquals(ContentRating.Safe, ratingFor(listOf("Action")))
    }
}
