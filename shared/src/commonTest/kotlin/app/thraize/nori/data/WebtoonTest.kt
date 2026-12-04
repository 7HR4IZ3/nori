package app.thraize.nori.data

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.core.network.refererFor
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.webtoon.WebtoonApi
import app.thraize.nori.data.remote.webtoon.parseCards
import app.thraize.nori.data.remote.webtoon.parseTitlePage
import app.thraize.nori.data.remote.webtoon.parseViewerImages
import app.thraize.nori.data.remote.webtoon.webtoonLanguage
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.domain.source
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val RANKING = """
<ul class="webtoon_list ">
  <li>
    <a href="https://www.webtoons.com/en/supernatural/nevermore/list?title_no=2740"
       data-title-index="1" class="link _ranking_title_a" data-webtoon-type="WEBTOON" data-title-no="2740" data-selected-tab-type="TRENDING" data-genre="SUPERNATURAL">
      <div class="image_wrap"><img loading="lazy" src="https://webtoon-phinf.pstatic.net/a/Thumb_Poster_2740.jpg?type=q90" width="192" alt="Nevermore"></div>
      <div class="info_text"><strong class="title">Nevermore</strong>
        <div class="info_text_inner"><div class="genre">Supernatural</div><div class="view_count type_like">9.7M</div></div></div>
    </a>
  </li>
  <li>
    <a href="https://www.webtoons.com/en/canvas/x/list?title_no=999999" data-title-index="2" class="link" data-webtoon-type="CHALLENGE" data-title-no="999999" data-genre="DRAMA">
      <img src="https://webtoon-phinf.pstatic.net/c.jpg" alt="Fan Comic"><strong class="title">Fan Comic</strong>
    </a>
  </li>
  <li>
    <a href="https://www.webtoons.com/en/fantasy/tower-of-god/list?title_no=95" class="link _card_item" data-title-no="95" data-webtoon-type="WEBTOON">
      <img src="https://webtoon-phinf.pstatic.net/t.png?type=q90" alt="">
      <div class="info_text"><strong class="title">Tower of God &amp; Friends</strong><div class="author">SIU</div></div>
    </a>
  </li>
</ul>
"""

private val TITLE_PAGE = """
<meta property="og:image" content="https://swebtoon-phinf.pstatic.net/x/Thumb_Poster_2740.jpg?type=crop540_540" />
<div class="info"><h2 class="genre g_supernatural">Supernatural</h2><h1 class="subj">Nevermore</h1>
<div class="author_area">
  <a href="https://x/u/1" class="author _gaLoggingLink">Kate Flynn</a> , <a href="https://x/u/2" class="author _gaLoggingLink">Kit Trace</a>
  <button type="button" class="ico_info2 _btnAuthorInfo">author info</button>
</div></div>
<p class="day_info"><span class="txt_ico_up">UP</span>EVERY FRIDAY</p>
<p class="summary">There is nothing definitive about life.<br>The Dean&#39;s macabre demeanor&hellip;</p>
"""

private val VIEWER = """
<ul><li><img data-url="https://webtoon-phinf.pstatic.net/thumb-of-another-episode.png"></li></ul>
<div class="viewer_lst"><div class="viewer_img _img_viewer_area" id="_imageList">
  <img src="x.gif" class="_images" data-url="https://webtoon-phinf.pstatic.net/a/1.jpg?type=q90" width="800">
  <img src="x.gif" class="_images" data-url="https://webtoon-phinf.pstatic.net/a/2.jpg?type=q90&amp;v=2" width="800">
</div></div>
"""

class WebtoonTest {
    @Test
    fun rankingCardsKeepOriginalsOnlyAndDecodeText() {
        val cards = parseCards(RANKING)

        assertEquals(listOf(2740, 95), cards.map { it.titleNo }) // the CANVAS fan comic is dropped
        val first = cards.first()
        assertEquals("Nevermore", first.name)
        assertEquals("Supernatural", first.genre)
        assertEquals("https://webtoon-phinf.pstatic.net/a/Thumb_Poster_2740.jpg?type=q90", first.cover)
        assertEquals("Tower of God & Friends", cards.last().name)
        assertEquals("SIU", cards.last().author)
    }

    @Test
    fun titlePageGivesAuthorsStatusAndSummary() {
        val page = parseTitlePage(TITLE_PAGE)!!

        assertEquals("Nevermore", page.name)
        assertEquals("Supernatural", page.genre)
        assertEquals(listOf("Kate Flynn", "Kit Trace"), page.authors)
        assertEquals("There is nothing definitive about life.\nThe Dean's macabre demeanor…", page.summary)
        assertTrue("EVERY FRIDAY" in page.schedule)
    }

    @Test
    fun aSingleUnlinkedAuthorIsStillFound() {
        val page = parseTitlePage("""<h1 class="subj">Tower of God</h1><div class="author_area"> SIU <button>author info</button></div>""")!!

        assertEquals(listOf("SIU"), page.authors)
    }

    @Test
    fun viewerImagesComeOnlyFromTheEpisodeAndKeepOrder() {
        val images = parseViewerImages(VIEWER)

        assertEquals(
            listOf("https://webtoon-phinf.pstatic.net/a/1.jpg?type=q90", "https://webtoon-phinf.pstatic.net/a/2.jpg?type=q90&v=2"),
            images, // the sidebar thumbnail outside #_imageList must not leak in
        )
    }

    @Test
    fun unknownMarkupYieldsNothingInsteadOfCrashing() {
        assertEquals(emptyList(), parseCards("<html>new layout</html>"))
        assertNull(parseTitlePage("<html>new layout</html>"))
        assertEquals(emptyList(), parseViewerImages("<html>locked</html>"))
    }

    @Test
    fun numericEntitiesDecodeIncludingCharactersOutsideTheBasicPlane() {
        val page = parseTitlePage("""<h1 class="subj">It&#39;s &#x1F600; &amp; &#8217;s &#xD800; &bogus;</h1>""")!!

        assertEquals("It's \uD83D\uDE00 & ’s &#xD800; &bogus;", page.name)
    }

    @Test
    fun imageHostsThatHotlinkProtectGetTheirReferer() {
        assertEquals("https://www.webtoons.com/", refererFor("webtoon-phinf.pstatic.net"))
        assertEquals("https://www.webtoons.com/", refererFor("swebtoon-phinf.pstatic.net"))
        assertNull(refererFor("uploads.mangadex.org"))
        assertNull(refererFor("evilpstatic.net"))
    }

    @Test
    fun sourceListsChaptersAndHidesUnreleasedOnes() = runTest {
        val episodes = """{"result":{"episodeList":[
            {"episodeNo":1,"episodeTitle":"Episode 1","exposureDateMillis":1646355640000},
            {"episodeNo":2,"episodeTitle":"Episode 2","exposureDateMillis":1647355640000},
            {"episodeNo":3,"episodeTitle":"Soon","exposureDateMillis":9999999999999}]}}"""
        val engine = MockEngine { respond(episodes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
        val source = WebtoonSource(WebtoonApi(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)), settingsForTest())

        val chapters = source.chapters("wt-2740")

        assertEquals(listOf("wt-2740-2", "wt-2740-1"), chapters.map { it.id }) // newest first, "Soon" hidden
        assertEquals("2", chapters.first().number)
        assertEquals("WEBTOON", chapters.first().group)
        assertEquals(SourceKind.Webtoon, chapters.first().source)
    }

    @Test
    fun sourceTurnsAViewerPageIntoRequestsAndDropsTheQualityMarkerForOriginals() = runTest {
        val engine = MockEngine { respond(VIEWER, HttpStatusCode.OK) }
        val source = WebtoonSource(WebtoonApi(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)), settingsForTest())

        val original = source.pages("wt-2740-1", ImageQuality.Original)
        val saver = source.pages("wt-2740-1", ImageQuality.DataSaver)

        assertEquals(listOf("1.jpg", "2.jpg"), original.names)
        assertEquals("https://webtoon-phinf.pstatic.net/a/1.jpg", original.request(0).url)
        assertEquals("https://webtoon-phinf.pstatic.net/a/2.jpg?v=2", original.request(1).url)
        assertEquals("https://webtoon-phinf.pstatic.net/a/1.jpg?type=q90", saver.request(0).url)
        assertEquals(false, original.request(0).reportToMangaDexNetwork)
    }

    @Test
    fun aLockedEpisodeIsAReadableErrorNotAnEmptyReader() = runTest {
        val engine = MockEngine { respond("<html>pay to read</html>", HttpStatusCode.OK) }
        val source = WebtoonSource(WebtoonApi(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)), settingsForTest())

        val e = assertFailsWith<ApiException.Source> { source.pages("wt-2740-9", ImageQuality.Original) }

        assertEquals("This episode isn't free to read", e.message)
    }

    @Test
    fun searchRanksExactNamesFirstAndCoverIsAbsolute() = runTest {
        val engine = MockEngine { respond(RANKING, HttpStatusCode.OK) }
        val source = WebtoonSource(WebtoonApi(HttpClient(engine) { expectSuccess = false }, RateLimiter(0)), settingsForTest())

        val found = source.search("tower of god & friends", 5)

        assertEquals("wt-95", found.first().id)
        assertEquals("https://webtoon-phinf.pstatic.net/t.png?type=q90", found.first().coverUrl(CoverSize.Thumb256))
        assertEquals(MangaStatus.Unknown, found.first().status)
    }

    @Test
    fun readingLanguageMapsToASiteEditionOrEnglish() {
        assertEquals("en", webtoonLanguage(emptyList()).code)
        assertEquals("fr", webtoonLanguage(listOf("ja", "fr")).code)
        assertEquals("es", webtoonLanguage(listOf("es-la")).code)
        assertEquals("en", webtoonLanguage(listOf("xx")).code)
    }
}
