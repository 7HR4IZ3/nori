package app.thraize.nori.data

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.data.remote.ResponseCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** How many requests the sites actually get for things the app does a lot. */
class RequestCountsTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val fs = FakeFileSystem()
    private var clock = 5_000_000L

    private class Counter {
        val paths = mutableListOf<String>()
        fun count(prefix: String) = paths.count { it.startsWith(prefix) }
    }

    private fun mangaDex(counter: Counter, cached: Boolean = true): MangaDexApi {
        val engine = MockEngine { request ->
            counter.paths += request.url.encodedPath
            when {
                request.url.encodedPath.startsWith("/at-home") ->
                    respond("""{"baseUrl":"https://node","chapter":{"hash":"h","data":["1.png"],"dataSaver":["1.jpg"]}}""", HttpStatusCode.OK, json)
                request.url.encodedPath.startsWith("/manga/tag") -> respond("""{"data":[]}""", HttpStatusCode.OK, json)
                else -> respond("""{"data":[],"total":0}""", HttpStatusCode.OK, json)
            }
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(NoriJson) }; expectSuccess = false }
        return MangaDexApi(client, RateLimiter(0), RateLimiter(0), if (cached) ResponseCache(fs, "/cache/http/mangadex".toPath()) { clock } else null)
    }

    @Test
    fun theSameMangaDexListIsAskedOnceEvenAfterARestart() = runTest {
        val counter = Counter()
        mangaDex(counter).listManga(MangaQuery(limit = 20))
        mangaDex(counter).listManga(MangaQuery(limit = 20)) // a fresh client, as after a relaunch

        assertEquals(1, counter.count("/manga"))
    }

    @Test
    fun aDifferentQueryIsAStillAsked() = runTest {
        val counter = Counter()
        val api = mangaDex(counter)
        api.listManga(MangaQuery(limit = 20))
        api.listManga(MangaQuery(limit = 20, title = "berserk"))

        assertEquals(2, counter.count("/manga"))
    }

    @Test
    fun theTagDictionaryIsAskedOncePerDayNotPerLaunch() = runTest {
        val counter = Counter()
        mangaDex(counter).tags()
        clock += 6L * 60 * 60 * 1000
        mangaDex(counter).tags()

        assertEquals(1, counter.count("/manga/tag"))
    }

    @Test
    fun manyAtOnceShareASingleMangaDexRequest() = runTest {
        val counter = Counter()
        val api = mangaDex(counter, cached = false) // no disk cache at all: only the sharing of requests in flight
        (1..6).map { async { api.listManga(MangaQuery(limit = 20)) } }.awaitAll()

        assertEquals(1, counter.count("/manga"))
    }

    @Test
    fun aChaptersAtHomeAnswerIsSharedByThePreviewTheReaderAndTheDownloader() = runTest {
        val counter = Counter()
        val repository = repository(mangaDex(counter, cached = false), aniList = Counter())

        repository.atHome("ch1") // chapter preview
        repository.atHome("ch1") // reader
        repository.atHome("ch1") // downloader
        assertEquals(1, counter.count("/at-home"))

        repository.atHome("ch1", fresh = true) // a page failed: the node may be bad, ask again
        assertEquals(2, counter.count("/at-home"))
    }

    @Test
    fun titlesFromAdultSourcesAreNeverSentToAniList() = runTest {
        val anilist = Counter()
        val settings = settingsForTest()
        NoirMode(settings, object : app.thraize.nori.core.ui.AppIconSwitcher { override fun setNoir(on: Boolean) {} }).activate()
        val repository = repository(mangaDex(Counter(), cached = false), anilist, settings)

        val stats = repository.statistics(listOf("nh-123", "om-some-series"))

        assertEquals(emptyMap(), stats)
        assertEquals(0, anilist.paths.size)
    }

    private fun repository(api: MangaDexApi, aniList: Counter, settings: Settings = settingsForTest()): MangaRepository {
        val engine = MockEngine { request -> aniList.paths += request.url.encodedPath; respond("{}", HttpStatusCode.OK, json) }
        val scores = CommunityScores(AniListApi(HttpClient(engine), RateLimiter(0)))
        return MangaRepository(api, settings, emptyList(), scores, workContext = EmptyCoroutineContext)
    }
}
