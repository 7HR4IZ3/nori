package app.thraize.nori.data

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourceHealth
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.data.source.SourceState
import app.thraize.nori.data.source.lastWorkedText
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import app.thraize.nori.domain.sourceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun manga(id: String, title: String) = Manga(
    id = id, title = title, description = "", coverFile = null, authors = emptyList(),
    status = MangaStatus.Unknown, year = null, contentRating = ContentRating.Safe, tags = emptyList(), originalLanguage = null,
)

private class FakeSource(
    override val kind: SourceKind,
    private val titles: List<String>,
    private val fails: Boolean = false,
    /** Simulates a slow or hung source. */
    private val delayMs: Long = 0,
) : ExtraSource {
    var searches = 0
    override suspend fun popular(limit: Int): List<Manga> {
        if (fails) throw ApiException.Source("down")
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        return titles.take(limit).map { manga("${kind.prefix}$it", it) }
    }
    override suspend fun latest(limit: Int) = popular(limit)
    override suspend fun byGenre(genre: String, limit: Int): List<Manga> {
        if (fails) throw ApiException.Source("down")
        return titles.filter { it.startsWith(genre) }.take(limit).map { manga("${kind.prefix}$it", it) }
    }
    override suspend fun search(query: String, limit: Int): List<Manga> {
        searches++
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        if (fails) throw ApiException.Source("down")
        return titles.filter { it.contains(query, ignoreCase = true) }.take(limit).map { manga("${kind.prefix}$it", it) }
    }
    override suspend fun manga(id: String) = manga(id, id.removePrefix(kind.prefix))
    override suspend fun chapters(mangaId: String): List<Chapter> = emptyList()
    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages = SourcePages(emptyList()) { error("none") }
}

class AggregatorTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private val health = SourceHealth()

    private fun repo(
        vararg sources: ExtraSource,
        dexTitles: List<String> = emptyList(),
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): MangaRepository {
        val engine = MockEngine {
            val items = dexTitles.joinToString(",") { """{"id":"dex-$it","attributes":{"title":{"en":"$it"}}}""" }
            respond("""{"data":[$items],"total":${dexTitles.size}}""", HttpStatusCode.OK, json)
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(NoriJson) }; expectSuccess = false }
        val scores = CommunityScores(AniListApi(HttpClient(MockEngine { respond("{}", HttpStatusCode.OK, json) }), RateLimiter(0)))
        return MangaRepository(MangaDexApi(client, RateLimiter(0)), settingsForTest(), sources.toList(), scores, health, random, workContext = EmptyCoroutineContext)
    }

    @Test
    fun everyIdBelongsToExactlyOneSource() {
        assertEquals(SourceKind.MangaDex, sourceOf("32d76d19-8a05-4db0-9fc2-e0b0648fe9d0"))
        assertEquals(SourceKind.MangaPlus, sourceOf("mp-100020"))
        assertEquals(SourceKind.Webtoon, sourceOf("wt-2740"))
        assertEquals(SourceKind.Webtoon, sourceOf("wt-2740-3"))
    }

    @Test
    fun interleavingTakesOneFromEachSourceInTurnAndKeepsTheirOrder() {
        assertEquals(listOf("a1", "b1", "c1", "a2", "b2", "a3"), interleave(listOf(listOf("a1", "a2", "a3"), listOf("b1", "b2"), listOf("c1"))))
        assertEquals(emptyList(), interleave(emptyList<List<String>>()))
    }

    @Test
    fun searchFansOutToEverySourceAndASourceThatFailsOnlyContributesNothing() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("One Piece", "One Punch Man")),
            FakeSource(SourceKind.Webtoon, listOf("Boom"), fails = true),
        )

        val found = repository.searchExtras("one")

        assertEquals(listOf("mp-One Piece", "mp-One Punch Man"), found.map { it.id })
    }

    @Test
    fun searchMixesSourcesBestFirstWithoutOneFloodingTheList() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("Tower A", "Tower B", "Tower C")),
            FakeSource(SourceKind.Webtoon, listOf("Tower of God")),
        )

        val found = repository.searchExtras("tower")

        assertEquals(listOf("mp-Tower A", "wt-Tower of God", "mp-Tower B", "mp-Tower C"), found.map { it.id })
    }

    @Test
    fun aTitleMissingFromOneSourceIsOfferedFromTheOthersByExactName() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("Dandadan", "Dandadan Fanbook")),
            FakeSource(SourceKind.Webtoon, listOf("Dandadan")),
            dexTitles = listOf("Dandadan"),
        )

        val found = repository.alternatives(manga("dex-Dandadan", "Dandadan"))

        assertEquals(setOf("mp-Dandadan", "wt-Dandadan"), found.map { it.id }.toSet())
        assertTrue(found.none { it.id == "dex-Dandadan" }, "never offer the title it already is")
    }

    @Test
    fun aMangaPlusTitleCanPointBackToMangaDex() = kotlinx.coroutines.runBlocking { // real time: the mock web engine runs on real threads, which a virtual clock would race past
        val repository = repo(FakeSource(SourceKind.MangaPlus, listOf("Dandadan")), dexTitles = listOf("Dandadan"))

        val found = repository.alternatives(manga("mp-Dandadan", "Dandadan"))

        assertEquals(listOf("dex-Dandadan"), found.map { it.id })
    }

    @Test
    fun detailRoutesToTheSourceThatOwnsTheId() = runTest {
        val repository = repo(FakeSource(SourceKind.MangaPlus, listOf("X")), FakeSource(SourceKind.Webtoon, listOf("Y")))

        assertEquals("Y", repository.manga("wt-Y").title)
        assertEquals("X", repository.manga("mp-X").title)
    }

    @Test
    fun aSourceIsMarkedOnlineAfterAnAnswerAndOfflineWithAReasonAfterAFailure() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("X")),
            FakeSource(SourceKind.Webtoon, listOf("Y"), fails = true),
        )

        repository.searchExtras("x")
        val status = repository.sourceStatus.value

        assertEquals(SourceState.Online, status[SourceKind.MangaPlus]?.state)
        assertEquals(SourceState.Offline, status[SourceKind.Webtoon]?.state)
        assertEquals("down", status[SourceKind.Webtoon]?.detail)
    }

    @Test
    fun checkNowAsksEverySourceIncludingMangaDex() = kotlinx.coroutines.runBlocking { // real time: the mock web engine runs on real threads, which a virtual clock would race past
        val repository = repo(FakeSource(SourceKind.MangaPlus, listOf("X")), FakeSource(SourceKind.Webtoon, listOf("Y"), fails = true), dexTitles = listOf("A"))

        // Webtoon's popular() works in the fake; only its search fails, so make the check hit a failing call.
        repository.checkSources()
        val status = repository.sourceStatus.value

        assertEquals(setOf(SourceKind.MangaDex, SourceKind.MangaPlus, SourceKind.Webtoon), status.keys)
        assertTrue(status.values.all { it.state != SourceState.Unknown })
    }

    @Test
    fun aTitleTaggedAdultStaysHiddenUntilTheUserOptsIn() = runTest {
        val adult = object : ExtraSource by FakeSource(SourceKind.WeebCentral, listOf("Z")) {
            override val kind = SourceKind.WeebCentral
            override suspend fun manga(id: String) = manga(id, "Z").copy(contentRating = ContentRating.Pornographic)
        }
        val repository = repo(adult)

        val e = kotlin.test.assertFailsWith<ApiException.Source> { repository.manga("wc-Z") }

        assertEquals("Hidden by your 18+ setting", e.message)
    }

    @Test
    fun aHungSourceIsGivenUpOnQuicklyAndNeverHoldsUpTheOthers() = runTest {
        val slow = FakeSource(SourceKind.Webtoon, listOf("One Slow"), delayMs = 10 * 60_000)
        val repository = repo(FakeSource(SourceKind.MangaPlus, listOf("One Fast")), slow)

        val found = repository.searchExtras("one")

        assertEquals(listOf("mp-One Fast"), found.map { it.id })
        // 8 s of waiting at most, not the 10 minutes the hung source asked for.
        assertTrue(testScheduler.currentTime < 9_000, "waited ${testScheduler.currentTime} ms")
        assertEquals(SourceState.Offline, repository.sourceStatus.value[SourceKind.Webtoon]?.state)
        assertEquals("Took too long to answer", repository.sourceStatus.value[SourceKind.Webtoon]?.detail)
    }

    @Test
    fun otherSourcesAreAskedOnceMoreOnlyWhenTheAnswerIsStale() = runTest {
        val plus = FakeSource(SourceKind.MangaPlus, listOf("Dandadan"))
        val repository = repo(plus)

        repository.alternatives(manga("dex-1", "Dandadan"))
        repository.alternatives(manga("dex-1", "Dandadan"))

        assertEquals(1, plus.searches, "going back to a title must not search every source again")
    }

    @Test
    fun surpriseDrawsFromEverySourceNotJustMangaDex() = kotlinx.coroutines.runBlocking { // real time: the mock web engine runs on real threads, which a virtual clock would race past
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("A")),
            FakeSource(SourceKind.Webtoon, listOf("B")),
            dexTitles = listOf("C"),
            random = kotlin.random.Random(7),
        )

        val seen = (1..40).mapNotNull { repository.surprise()?.source }.toSet()

        assertEquals(setOf(SourceKind.MangaDex, SourceKind.MangaPlus, SourceKind.Webtoon), seen)
    }

    @Test
    fun surpriseSkipsASourceThatIsDownAndStillFindsSomething() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("A"), fails = true),
            FakeSource(SourceKind.Webtoon, listOf("B")),
        )

        val picks = (1..15).map { repository.surprise() }

        assertTrue(picks.all { it != null }, "a dead source must not end the search")
    }

    @Test
    fun genreRowsGetOneListPerSourceAndADownSourceJustGivesAnEmptyList() = runTest {
        val repository = repo(
            FakeSource(SourceKind.MangaPlus, listOf("Fantasy One", "Fantasy Two", "Action One")),
            FakeSource(SourceKind.Webtoon, listOf("Fantasy Three"), fails = true),
            FakeSource(SourceKind.MangaPill, listOf("Fantasy Four")),
        )

        val lists = repository.extraGenreLists("Fantasy")

        assertEquals(listOf(listOf("mp-Fantasy One", "mp-Fantasy Two"), emptyList(), listOf("pl-Fantasy Four")), lists.map { l -> l.map { it.id } })
        assertEquals(
            listOf("md-1", "mp-Fantasy One", "pl-Fantasy Four", "md-2", "mp-Fantasy Two"),
            interleave(listOf(listOf("md-1", "md-2")) + lists.map { l -> l.map { it.id } }),
        )
    }

    @Test
    fun aTitleFromASourceThatIsTurnedOffFailsClearlyInsteadOfGoingToMangaDex() = runTest {
        val repository = repo(FakeSource(SourceKind.Webtoon, listOf("Y")))

        val e = kotlin.test.assertFailsWith<ApiException.Source> { repository.manga("mp-100020") }

        assertEquals("MANGA Plus is turned off", e.message)
        assertEquals(listOf(SourceKind.MangaDex, SourceKind.Webtoon), repository.sourceKinds)
    }

    @Test
    fun sameTitleFromSeveralSourcesBecomesOneCardThatRemembersTheOthers() {
        val merged = listOf(
            manga("dex-1", "Dandadan"),
            manga("wt-5", "Tower of God"),
            manga("wc-DANDADAN", "DANDADAN"),
            manga("pl-3", "Dandadan!"),
            manga("mp-9", "Other"),
        ).mergeDuplicates()

        assertEquals(listOf("dex-1", "wt-5", "mp-9"), merged.map { it.id })
        assertEquals(listOf(SourceKind.WeebCentral, SourceKind.MangaPill), merged[0].alsoOn)
        assertEquals(emptyList(), merged[1].alsoOn)
        // Merging again (a paged list growing) keeps what was learned and adds nothing twice.
        assertEquals(merged, (merged + manga("wc-DANDADAN", "Dandadan")).mergeDuplicates())
    }

    @Test
    fun chapterNumbersMatchAcrossFormatting() {
        assertTrue(sameChapterNumber("12", "012"))
        assertTrue(sameChapterNumber("12", "12.0"))
        assertTrue(!sameChapterNumber("12", "12.5"))
        assertTrue(!sameChapterNumber(null, "12"))
        assertTrue(!sameChapterNumber("Special", "Special"))
    }

    @Test
    fun aChapterThatWontLoadIsFoundElsewhereByNumber() = kotlinx.coroutines.runBlocking {
        val plus = object : ExtraSource by FakeSource(SourceKind.Webtoon, listOf("Dandadan")) {
            override val kind = SourceKind.Webtoon
            override suspend fun chapters(mangaId: String) = listOf(
                Chapter("wt-1-3", mangaId, "3", null, null, "en", 0, null, null),
                Chapter("wt-1-4", mangaId, "04", null, null, "en", 0, null, null),
            )
        }
        val repository = repo(plus)

        val found = repository.chapterElsewhere(manga("dex-1", "Dandadan"), "4")

        assertEquals(listOf("wt-1-4"), found.map { it.chapter.id })
        assertEquals(listOf("wt-Dandadan"), found.map { it.manga.id })
        assertEquals(emptyList(), repository.chapterElsewhere(manga("dex-1", "Dandadan"), "99"))
    }

    @Test
    fun aSourceThatJustFailedIsSkippedWhileBrowsingButTriedAgainOnRetry() = runTest {
        var clock = 1_000_000L
        val failing = FakeSource(SourceKind.Webtoon, listOf("Y"), fails = true)
        val localHealth = SourceHealth { clock }
        val scores = CommunityScores(AniListApi(HttpClient(MockEngine { respond("{}", HttpStatusCode.OK, json) }), RateLimiter(0)))
        val engine = MockEngine { respond("""{"data":[],"total":0}""", HttpStatusCode.OK, json) }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(NoriJson) }; expectSuccess = false }
        val repository = MangaRepository(MangaDexApi(client, RateLimiter(0)), settingsForTest(), listOf(failing), scores, localHealth, workContext = EmptyCoroutineContext)

        repository.searchExtras("y")           // fails: now resting
        repository.searchExtras("y")           // skipped, not asked
        assertEquals(1, failing.searches)

        clock += 60_000                        // the rest is over
        repository.searchExtras("y")
        assertEquals(2, failing.searches)

        repository.retrySources()              // user taps Retry: asked straight away
        repository.searchExtras("y")
        assertEquals(3, failing.searches)
    }

    @Test
    fun lastWorkedTextSaysHowLongAgo() {
        val s = app.thraize.nori.data.source.SourceStatus(SourceState.Offline, "down", lastOkAt = 0)
        assertEquals("last worked 3h ago", s.lastWorkedText(3 * 3_600_000L))
        assertEquals("last worked 5m ago", s.lastWorkedText(5 * 60_000L))
        assertEquals(null, app.thraize.nori.data.source.SourceStatus().lastWorkedText(1))
    }
}
