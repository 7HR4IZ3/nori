package app.thraize.nori.data

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.coverUrl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private val SampleManga = """
{
  "result": "ok",
  "total": 1,
  "data": [{
    "id": "32d76d19-8a05-4db0-9fc2-e0b0648fe9d0",
    "type": "manga",
    "attributes": {
      "title": {"ko-ro": "Na Honjaman Level-Up"},
      "altTitles": [{"ko": "나 혼자만 레벨업"}, {"en": "Solo Leveling"}],
      "description": {"en": "Ten years ago, the Gate opened."},
      "originalLanguage": "ko",
      "status": "completed",
      "year": 2018,
      "contentRating": "safe",
      "tags": [{"id": "t1", "type": "tag", "attributes": {"name": {"en": "Action"}, "group": "genre"}}],
      "someFutureField": {"ignored": true}
    },
    "relationships": [
      {"id": "a1", "type": "author", "attributes": {"name": "Chugong"}},
      {"id": "a2", "type": "author", "attributes": {"name": "Chugong"}},
      {"id": "c1", "type": "cover_art", "attributes": {"fileName": "cover.jpg"}},
      {"id": "m2", "type": "manga", "related": "side_story"}
    ]
  }]
}
""".trimIndent()

class MangaDexApiTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun client(engine: MockEngine) = HttpClient(engine) {
        install(ContentNegotiation) { json(NoriJson) }
        expectSuccess = false
    }

    @Test
    fun parsesMangaAndMapsToDomain() = runTest {
        val api = MangaDexApi(client(MockEngine { respond(SampleManga, HttpStatusCode.OK, json) }), RateLimiter(0))

        val manga = api.listManga(MangaQuery(limit = 1)).data.single().toDomain()

        assertEquals("Solo Leveling", manga.title) // English altTitle beats romaji main title
        assertEquals(listOf("Chugong"), manga.authors) // de-duplicated
        assertEquals(MangaStatus.Completed, manga.status)
        assertEquals(2018, manga.year)
        assertEquals(listOf("Action"), manga.tags.map { it.name })
        assertEquals(
            "https://uploads.mangadex.org/covers/${manga.id}/cover.jpg.512.jpg",
            manga.coverUrl(CoverSize.Medium512),
        )
    }

    @Test
    fun sendsExpansionAndFilterParameters() = runTest {
        var captured: io.ktor.http.Url? = null
        val engine = MockEngine { request ->
            captured = request.url
            respond(SampleManga, HttpStatusCode.OK, json)
        }
        val query = MangaQuery(
            limit = 5,
            order = MangaOrder.FollowedCount,
            contentRatings = listOf("safe", "suggestive"),
            translatedLanguages = listOf("en"),
        )

        MangaDexApi(client(engine), RateLimiter(0)).listManga(query)

        val p = captured!!.parameters
        assertEquals(listOf("cover_art", "author"), p.getAll("includes[]"))
        assertEquals(listOf("safe", "suggestive"), p.getAll("contentRating[]"))
        assertEquals("desc", p["order[followedCount]"])
        assertEquals("true", p["hasAvailableChapters"])
    }

    @Test
    fun retriesAfterRateLimit() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            if (calls == 1) respond("", HttpStatusCode.TooManyRequests)
            else respond(SampleManga, HttpStatusCode.OK, json)
        }

        val result = MangaDexApi(client(engine), RateLimiter(0)).listManga(MangaQuery())

        assertEquals(2, calls)
        assertEquals(1, result.data.size)
    }

    @Test
    fun givesUpAfterMaxRetriesAndReportsRequestId() = runTest {
        val engine = MockEngine {
            respond("", HttpStatusCode.InternalServerError, headersOf("X-Request-ID", "req-123"))
        }

        val error = assertFailsWith<ApiException.Http> {
            MangaDexApi(client(engine), RateLimiter(0)).listManga(MangaQuery())
        }

        assertEquals(500, error.status)
        assertEquals("req-123", error.requestId)
    }

    @Test
    fun doesNotRetryClientErrors() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            respond("", HttpStatusCode.BadRequest)
        }

        assertFailsWith<ApiException.Http> {
            MangaDexApi(client(engine), RateLimiter(0)).listManga(MangaQuery())
        }
        assertTrue(calls == 1, "a 400 must not be retried (got $calls calls)")
    }

    @Test
    fun recentFeedAsksForOneTitlesFeedNeverAChapterListWithManyTitles() = runTest {
        // GET /chapter only accepts a single `manga` and answers 400 to `manga[]`: Updates must use the title feed.
        var url: io.ktor.http.Url? = null
        val api = MangaDexApi(
            client(MockEngine { request ->
                url = request.url
                respond("""{"result":"ok","total":0,"data":[]}""", HttpStatusCode.OK, json)
            }),
            RateLimiter(0),
        )

        api.recentFeed("abc", languages = listOf("en"), contentRatings = listOf("safe"), limit = 3)

        assertEquals("/manga/abc/feed", url!!.encodedPath)
        assertEquals("3", url!!.parameters["limit"])
        assertEquals("desc", url!!.parameters["order[readableAt]"])
        assertTrue(url!!.parameters.names().none { it.startsWith("manga") })
    }
}
