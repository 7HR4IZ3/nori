package app.thraize.nori.feature.title

import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.CommunityScores
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.MangaDto
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.data.settingsForTest
import app.thraize.nori.data.toDomain
import app.thraize.nori.feature.browse.BrowseViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TitleMenuDataTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @BeforeTest fun before() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun after() = Dispatchers.resetMain()

    @Test
    fun aMangaDexTitleCarriesItsAuthorsIds() {
        val dto = NoriJson.decodeFromString<MangaDto>(
            """{"id":"m1","attributes":{"title":{"en":"One Piece"}},"relationships":[
                {"id":"a1","type":"author","attributes":{"name":"Oda Eiichiro"}},
                {"id":"a1","type":"author","attributes":{"name":"Oda Eiichiro"}},
                {"id":"c1","type":"cover_art","attributes":{"fileName":"c.jpg"}},
                {"id":"x9","type":"artist","attributes":{"name":"Someone"}}]}""",
        )

        val manga = dto.toDomain()

        assertEquals(listOf("Oda Eiichiro"), manga.authors)
        assertEquals(listOf("a1"), manga.authorIds)
    }

    @Test
    fun theAuthorFilterIsSentToMangaDex() {
        val builder = HttpRequestBuilder()
        MangaQuery(limit = 24, authorOrArtist = "a1").applyTo(builder)

        assertEquals("a1", builder.url.parameters["authorOrArtist"])
        assertEquals(null, HttpRequestBuilder().also { MangaQuery().applyTo(it) }.url.parameters["authorOrArtist"])
    }

    @Test
    fun theAuthorPageAsksOnlyMangaDexAndOnlyForThatAuthor() = runTest {
        val urls = mutableListOf<String>()
        val engine = MockEngine { request -> urls += request.url.toString(); respond("""{"data":[],"total":0}""", HttpStatusCode.OK, json) }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(NoriJson) }; expectSuccess = false }
        val scores = CommunityScores(AniListApi(HttpClient(MockEngine { respond("{}", HttpStatusCode.OK, json) }), RateLimiter(0)))
        val repository = MangaRepository(
            MangaDexApi(client, RateLimiter(0)), settingsForTest(), emptyList(), scores, workContext = EmptyCoroutineContext,
        )

        val vm = BrowseViewModel(BrowseSpec.Author("Oda Eiichiro", "a1"), repository)
        vm.state.first { !it.loading }

        assertTrue(urls.isNotEmpty())
        assertTrue(urls.all { "authorOrArtist=a1" in it }, urls.toString())
        // One source can answer, so there is no source picker to show.
        assertEquals(1, vm.sources.size)
        assertEquals("By Oda Eiichiro", BrowseSpec.Author("Oda Eiichiro", "a1").title)
    }
}
