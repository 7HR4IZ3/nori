package app.thraize.nori.data

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.nhentai.prettyTitle
import app.thraize.nori.data.remote.omegascans.chapterNumber
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Responses captured from nhentai's v2 API, trimmed to the fields Nori reads. */
private const val NH_POPULAR = """[
 {"id":703019,"media_id":"4377924","english_title":"(C99) [Fuguta-ke] Tonari no Seki | The Friend Next To Me [English] [Decensored]","japanese_title":null,"thumbnail":"galleries/4377924/thumb.webp","num_pages":80,"tag_ids":[2937,33172]},
 {"id":111,"media_id":"999","english_title":"Blocked One","thumbnail":"galleries/999/thumb.jpg","num_pages":10,"tag_ids":[2937,19440]},
 {"id":222,"media_id":"998","english_title":"Blocked Two","thumbnail":"galleries/998/thumb.jpg","num_pages":10,"tag_ids":[32341]}
]"""

private const val NH_GALLERY = """{
 "id":703019,"media_id":"4377924",
 "title":{"english":"(C99) [Fuguta-ke] Tonari no Seki [English]","japanese":null,"pretty":"Tonari no Seki"},
 "cover":{"path":"galleries/4377924/cover.webp","width":350,"height":494},
 "thumbnail":{"path":"galleries/4377924/thumb.webp","width":250,"height":353},
 "scanlator":"","upload_date":1796413124,
 "tags":[
  {"id":33172,"type":"category","name":"doujinshi"},
  {"id":17249,"type":"language","name":"translated"},
  {"id":17250,"type":"language","name":"english"},
  {"id":2937,"type":"tag","name":"big breasts"},
  {"id":35763,"type":"tag","name":"sole male"},
  {"id":5,"type":"artist","name":"fuguta-ke"},
  {"id":6,"type":"group","name":"fuguta circle"},
  {"id":7,"type":"parody","name":"original"},
  {"id":8,"type":"character","name":"hana"}
 ],
 "num_pages":3,"num_favorites":8527,
 "pages":[
  {"number":2,"path":"galleries/4377924/2.webp"},
  {"number":1,"path":"galleries/4377924/1.webp"},
  {"number":3,"path":"galleries/4377924/3.jpg.webp"}
 ]}"""

private const val NH_GALLERY_BLOCKED = """{"id":5,"media_id":"1","title":{"pretty":"Nope"},"tags":[{"id":19440,"type":"tag","name":"lolicon"}],"num_pages":1,"pages":[{"number":1,"path":"galleries/1/1.jpg"}]}"""

/** Responses captured from api.omegascans.org, trimmed. */
private const val OM_QUERY = """{"meta":{"total":2,"per_page":40,"current_page":1,"last_page":1},"data":[
 {"id":105,"title":"Milf Hunting in Another World","description":"<p>After being caught&nbsp;while having fun, Taeyang escaped.</p>","series_slug":"milf-hunting-in-another-world","thumbnail":"https://media.omegascans.org/file/zFSsXt/a.webp","status":"Ongoing"},
 {"id":9,"title":"Gone Series","series_slug":"gone-series","thumbnail":"/relative/thumb.webp","status":"Dropped"}
]}"""

private const val OM_SERIES = """{"id":105,"title":"Milf Hunting in Another World","series_slug":"milf-hunting-in-another-world",
 "thumbnail":"https://media.omegascans.org/file/zFSsXt/a.webp","description":"<p>After being caught, he <b>escaped</b>.</p>",
 "tags":[{"id":3,"name":"Fantasy"},{"id":4,"name":"Hardcore"}],"status":"Ongoing","author":"ERO404 & Yoan","studio":"Toptoon","release_year":"2023"}"""

private const val OM_CHAPTERS = """{"meta":{"total":4,"per_page":100,"current_page":1,"last_page":1},"data":[
 {"id":4,"chapter_name":"Chapter 111","chapter_title":null,"chapter_slug":"chapter-111","price":12,"created_at":"2026-11-30T18:49:52.802+00:00"},
 {"id":3,"chapter_name":"Chapter 110","chapter_title":"The Reunion","chapter_slug":"chapter-110","price":0,"created_at":"2026-11-30T22:00:00.053+00:00"},
 {"id":2,"chapter_name":"Chapter 009.5","chapter_slug":"chapter-9-5","price":0,"created_at":"2026-11-20T00:00:00+00:00"},
 {"id":1,"chapter_name":"Side Story","chapter_slug":"side-story","price":0,"created_at":"2026-11-10T00:00:00+00:00"}
]}"""

private const val OM_CHAPTER_PAGES = """{"chapter":{"id":3,"price":0,"chapter_data":{"images":[
 "https://media.omegascans.org/file/zFSsXt/uploads/series/x/01-abc.jpg","https://media.omegascans.org/file/zFSsXt/uploads/series/x/02-def.jpg"]}}}"""

private const val OM_PAYWALL = """{"paywall":{"price":12},"series":{"id":1},"chapter":{"id":4,"price":12,"chapter_data":null}}"""

private fun fetcher(engine: MockEngine) = HtmlFetcher(HttpClient(engine) { expectSuccess = false }, RateLimiter(0))

private class RecordingIcon : AppIconSwitcher {
    val calls = mutableListOf<Boolean>()
    override fun setNoir(on: Boolean) { calls += on }
}

class NoirTest {
    // region nhentai

    @Test
    fun galleryIdsParseFromMangaAndChapterIdsOnly() {
        assertEquals(703019, nHentaiGalleryId("nh-703019"))
        assertEquals(703019, nHentaiGalleryId(nHentaiChapterId(703019)))
        assertNull(nHentaiGalleryId("nh-abc"))
        assertNull(nHentaiGalleryId("wt-703019"))
        assertNull(nHentaiGalleryId("nh-703019-2"))
    }

    @Test
    fun prettyTitleDropsEventCircleAndLanguageBracketsButNeverEmptiesATitle() {
        assertEquals(
            "Tonari no Seki | The Friend Next To Me",
            prettyTitle("(C99) [Fuguta-ke] Tonari no Seki | The Friend Next To Me [English] [Decensored]"),
        )
        assertEquals("Plain Title", prettyTitle("Plain Title"))
        assertEquals("[Only Brackets]", prettyTitle("[Only Brackets]"))
        // A trailing parody in parentheses is noise too, like on nhentai's own "pretty" titles.
        assertEquals("Title", prettyTitle("[Artist] Title (Parody) {Group}"))
    }

    @Test
    fun popularCardsHideBlockedTagsAndUseThumbnailsFromTheirServer() = runTest {
        val source = NHentaiSource(fetcher(MockEngine { respond(NH_POPULAR, HttpStatusCode.OK) }))

        val cards = source.popular(10)

        assertEquals(listOf("nh-703019"), cards.map { it.id })
        assertEquals("Tonari no Seki | The Friend Next To Me", cards[0].title)
        assertEquals(ContentRating.Pornographic, cards[0].contentRating)
        // 703019 % 4 == 3 -> t4
        assertEquals("https://t4.nhentai.net/galleries/4377924/thumb.webp", cards[0].coverFile)
    }

    @Test
    fun searchAlwaysExcludesTheBlockedTagsAndANumberOpensThatGalleryDirectly() = runTest {
        val urls = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            respond(
                if (request.url.encodedPath.endsWith("/galleries/703019")) NH_GALLERY else """{"result":[],"num_pages":1,"per_page":25,"total":0}""",
                HttpStatusCode.OK,
            )
        }
        val source = NHentaiSource(fetcher(engine))

        source.search("big breasts", 5)
        val byCode = source.search("703019", 5)

        val searched = urls.first { "/search" in it }
        assertTrue("query=big+breasts+-tag%3Alolicon+-tag%3Ashotacon" in searched || "-tag:lolicon" in searched, searched)
        assertTrue("sort=popular" in searched)
        assertEquals(listOf("nh-703019"), byCode.map { it.id })
    }

    @Test
    fun galleryBecomesAOneChapterTitleWithPagesInReadingOrder() = runTest {
        val source = NHentaiSource(fetcher(MockEngine { respond(NH_GALLERY, HttpStatusCode.OK) }))

        val manga = source.manga("nh-703019")
        val chapters = source.chapters("nh-703019")
        val pages = source.pages("nh-703019-1", ImageQuality.Original)

        assertEquals("Tonari no Seki", manga.title)
        assertEquals(listOf("fuguta-ke", "fuguta circle"), manga.authors)
        assertEquals(listOf("big breasts", "sole male"), manga.tags.map { it.name })
        assertEquals(MangaStatus.Completed, manga.status)
        assertEquals(2026, manga.year)
        assertTrue("Parody: original" in manga.description)

        assertEquals(1, chapters.size)
        assertEquals("nh-703019-1", chapters[0].id)
        assertEquals("nh-703019", chapters[0].mangaId)
        assertEquals("en", chapters[0].language)
        assertEquals(3, chapters[0].pages)
        assertNull(chapters[0].number)

        assertEquals(listOf("1.webp", "2.webp", "3.jpg.webp"), pages.names)
        // 703019 % 4 == 3 -> i4
        assertEquals("https://i4.nhentai.net/galleries/4377924/1.webp", pages.request(0).url)
        assertFalse(pages.request(0).reportToMangaDexNetwork)
    }

    @Test
    fun aBlockedGalleryIsNeverServedEvenWhenOpenedByIdOrCode() = runTest {
        val source = NHentaiSource(fetcher(MockEngine { respond(NH_GALLERY_BLOCKED, HttpStatusCode.OK) }))

        assertFailsWith<ApiException.Source> { source.manga("nh-5") }
        assertFailsWith<ApiException.Source> { source.chapters("nh-5") }
        assertFailsWith<ApiException.Source> { source.pages("nh-5-1", ImageQuality.Original) }
        assertEquals(emptyList(), source.search("5", 5))
    }

    // endregion

    // region Omega Scans

    @Test
    fun omegaIdsRoundTripAndRejectMalformedOnes() {
        val id = omegaChapterId("milf-hunting-in-another-world", "chapter-145")
        assertEquals("om-milf-hunting-in-another-world~chapter-145", id)
        assertEquals("milf-hunting-in-another-world" to "chapter-145", omegaChapterSlugs(id))
        assertEquals("milf-hunting-in-another-world", omegaSeriesSlug(id))
        assertEquals("milf-hunting-in-another-world", omegaSeriesSlug("om-milf-hunting-in-another-world"))
        assertNull(omegaChapterSlugs("om-milf-hunting-in-another-world"))
        assertNull(omegaSeriesSlug("wt-123"))
        assertNull(omegaSeriesSlug("om-../etc"))
    }

    @Test
    fun chapterNumbersDropLeadingZerosAndKeepDecimals() {
        assertEquals("145", chapterNumber("Chapter 145"))
        assertEquals("9.5", chapterNumber("Chapter 009.5"))
        assertEquals("10", chapterNumber("Chapter 10.0"))
        assertNull(chapterNumber("Side Story"))
    }

    @Test
    fun browseCardsCarryStatusCoverAndPlainTextDescriptions() = runTest {
        val source = OmegaScansSource(fetcher(MockEngine { respond(OM_QUERY, HttpStatusCode.OK) }))

        val cards = source.popular(10)

        assertEquals(listOf("om-milf-hunting-in-another-world", "om-gone-series"), cards.map { it.id })
        assertEquals(MangaStatus.Ongoing, cards[0].status)
        assertEquals(MangaStatus.Cancelled, cards[1].status)
        assertEquals("After being caught while having fun, Taeyang escaped.", cards[0].description)
        assertEquals("https://media.omegascans.org/file/zFSsXt/a.webp", cards[0].coverFile)
        assertNull(cards[1].coverFile)
        assertEquals(ContentRating.Pornographic, cards[0].contentRating)
    }

    @Test
    fun seriesDetailMapsAuthorsTagsAndYear() = runTest {
        val source = OmegaScansSource(fetcher(MockEngine { respond(OM_SERIES, HttpStatusCode.OK) }))

        val manga = source.manga("om-milf-hunting-in-another-world")

        assertEquals(listOf("ERO404", "Yoan", "Toptoon"), manga.authors)
        assertEquals(listOf("Fantasy", "Hardcore"), manga.tags.map { it.name })
        assertEquals(2023, manga.year)
        assertEquals("After being caught, he escaped.", manga.description)
    }

    @Test
    fun chapterListLeavesOutPaidChaptersAndNumbersTheRest() = runTest {
        val engine = MockEngine { request ->
            respond(if ("/chapter/query" in request.url.encodedPath) OM_CHAPTERS else OM_SERIES, HttpStatusCode.OK)
        }
        val source = OmegaScansSource(fetcher(engine))

        val chapters = source.chapters("om-milf-hunting-in-another-world")

        // Chapter 111 costs coins (price 12): not listed. Newest number first, then unnumbered ones.
        assertEquals(
            listOf("om-milf-hunting-in-another-world~chapter-110", "om-milf-hunting-in-another-world~chapter-9-5", "om-milf-hunting-in-another-world~side-story"),
            chapters.map { it.id },
        )
        assertEquals(listOf("110", "9.5", null), chapters.map { it.number })
        assertEquals("The Reunion", chapters[0].title)
        assertEquals("Side Story", chapters[2].title)
        assertEquals("2026-11-30T22:00:00.053+00:00", chapters[0].publishedAt)
    }

    @Test
    fun pagesComeFromTheChapterAndAPaywalledChapterSaysSoInsteadOfFailingQuietly() = runTest {
        val open = OmegaScansSource(fetcher(MockEngine { respond(OM_CHAPTER_PAGES, HttpStatusCode.OK) }))
        val pages = open.pages("om-x~chapter-110", ImageQuality.Original)
        assertEquals(listOf("01-abc.jpg", "02-def.jpg"), pages.names)
        assertEquals("https://media.omegascans.org/file/zFSsXt/uploads/series/x/02-def.jpg", pages.request(1).url)

        val locked = OmegaScansSource(fetcher(MockEngine { respond(OM_PAYWALL, HttpStatusCode.OK) }))
        val error = assertFailsWith<ApiException.Source> { locked.pages("om-x~chapter-111", ImageQuality.Original) }
        assertTrue("paid" in error.message.orEmpty())
    }

    // endregion

    // region Noir mode

    private class Stub(override val kind: SourceKind, private val title: String) : ExtraSource {
        override suspend fun popular(limit: Int) = listOf(item("${kind.prefix}1", title))
        override suspend fun latest(limit: Int) = popular(limit)
        override suspend fun search(query: String, limit: Int) = popular(limit)
        override suspend fun manga(id: String) = item(id, title)
        override suspend fun chapters(mangaId: String): List<Chapter> = emptyList()
        override suspend fun pages(chapterId: String, quality: ImageQuality) = SourcePages(emptyList()) { error("none") }
        private fun item(id: String, title: String) = Manga(
            id = id, title = title, description = "", coverFile = null, authors = emptyList(), status = MangaStatus.Unknown,
            year = null, contentRating = ContentRating.Pornographic, tags = emptyList(), originalLanguage = null,
        )
    }

    private fun repository(settings: Settings): MangaRepository {
        val json = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json")
        val dexClient = HttpClient(MockEngine { respond("""{"data":[],"total":0}""", HttpStatusCode.OK, json) }) { expectSuccess = false }
        val scores = CommunityScores(AniListApi(HttpClient(MockEngine { respond("{}", HttpStatusCode.OK, json) }), RateLimiter(0)))
        return MangaRepository(
            MangaDexApi(dexClient, RateLimiter(0)),
            settings,
            listOf(Stub(SourceKind.Webtoon, "Tower"), Stub(SourceKind.NHentai, "Adult A"), Stub(SourceKind.OmegaScans, "Adult B")),
            scores,
            workContext = EmptyCoroutineContext,
        )
    }

    @Test
    fun adultSourcesExistOnlyWhileNoirModeIsOn() = runTest {
        val settings = settingsForTest()
        val repository = repository(settings)

        assertEquals(listOf(SourceKind.Webtoon), repository.extraKinds)
        assertEquals(listOf("wt-1"), repository.searchExtras("x").map { it.id })
        assertFailsWith<ApiException.Source> { repository.manga("nh-1") }

        NoirMode(settings, RecordingIcon()).activate()

        assertEquals(listOf(SourceKind.Webtoon, SourceKind.NHentai, SourceKind.OmegaScans), repository.extraKinds)
        assertEquals(listOf("wt-1", "nh-1", "om-1"), repository.searchExtras("x").map { it.id })
        assertEquals("Adult A", repository.manga("nh-1").title)
    }

    @Test
    fun activatingNoirTurnsMatureOnAndSwapsTheIconAndDeactivatingKeepsMature() {
        val settings = settingsForTest()
        val icon = RecordingIcon()
        val noir = NoirMode(settings, icon)

        noir.activate()
        assertTrue(settings.current.noir)
        assertTrue(settings.current.matureEnabled)
        assertEquals(listOf(true), icon.calls)

        noir.deactivate()
        assertFalse(settings.current.noir)
        assertTrue(settings.current.matureEnabled)
        assertEquals(listOf(true, false), icon.calls)

        noir.syncIcon()
        assertEquals(listOf(true, false, false), icon.calls)
    }

    @Test
    fun titlesOfAdultSourcesAreHiddenFromEverywhereUnlessNoirIsOn() {
        val settings = settingsForTest()

        assertTrue(settings.isVisible("32d76d19-8a05-4db0-9fc2-e0b0648fe9d0"))
        assertTrue(settings.isVisible("wt-2740"))
        assertFalse(settings.isVisible("nh-703019"))
        assertFalse(settings.isVisible("om-get-out~chapter-1"))

        NoirMode(settings, RecordingIcon()).activate()

        assertTrue(settings.isVisible("nh-703019"))
        assertTrue(settings.isVisible("om-get-out"))
    }

    // endregion
}
