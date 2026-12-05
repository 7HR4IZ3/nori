package app.thraize.nori.data

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.AniListApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RecommenderTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private var searches = 0
    private var recommendationAsks = 0

    private fun recommender(matchTitle: String = "Berserk"): Recommender {
        val engine = MockEngine { request ->
            val body = (request.body as TextContent).text
            if ("recommendations" in body) {
                recommendationAsks++
                respond(
                    """{"data":{"Media":{"recommendations":{"nodes":[
                        {"rating":90,"mediaRecommendation":{"id":10,"title":{"english":"Vagabond","romaji":"Vagabondo"},"coverImage":{"large":"https://s4.anilist.co/v.jpg"},"averageScore":88,"format":"MANGA","isAdult":false}},
                        {"rating":50,"mediaRecommendation":{"id":11,"title":{"romaji":"Hot One"},"averageScore":70,"format":"MANGA","isAdult":true}},
                        {"rating":40,"mediaRecommendation":{"id":12,"title":{"english":"A Light Novel"},"format":"NOVEL","isAdult":false}},
                        {"rating":30,"mediaRecommendation":{"id":10,"title":{"english":"Vagabond"},"format":"MANGA","isAdult":false}},
                        null]}}}}""",
                    HttpStatusCode.OK, json,
                )
            } else {
                searches++
                respond(
                    """{"data":{"p0":{"media":[{"id":1,"title":{"english":"$matchTitle","romaji":"$matchTitle"},"format":"MANGA","popularity":100,"isAdult":false}]}}}""",
                    HttpStatusCode.OK, json,
                )
            }
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(NoriJson) }
            defaultRequest { url("https://graphql.anilist.co") }
            expectSuccess = false
        }
        return Recommender(AniListApi(client, RateLimiter(0)))
    }

    @Test
    fun suggestionsComeFromTheExactSeriesAndLeaveOutAdultNovelAndRepeatedEntries() = runTest {
        val found = recommender().forTitle("Berserk", allowAdult = false)

        assertEquals(listOf("Vagabond"), found.map { it.title })
        assertEquals("https://s4.anilist.co/v.jpg", found[0].cover)
        assertEquals(88, found[0].score)
    }

    @Test
    fun adultSuggestionsAppearOnlyWhenAdultContentIsOn() = runTest {
        val found = recommender().forTitle("Berserk", allowAdult = true)

        assertEquals(listOf("Vagabond", "Hot One"), found.map { it.title })
    }

    @Test
    fun aNearMissInTheTitleSuggestsNothingAndSpendsNoSecondRequest() = runTest {
        val rec = recommender(matchTitle = "Berserk: The Spin-off")

        assertEquals(emptyList(), rec.forTitle("Berserk", allowAdult = false))
        assertEquals(1, searches)
        assertEquals(0, recommendationAsks)
    }

    @Test
    fun theSameTitleIsOnlyAskedAboutOncePerHalfDay() = runTest {
        val rec = recommender()
        rec.forTitle("Berserk", allowAdult = false)
        rec.forTitle("berserk!", allowAdult = false) // same series, written differently

        assertEquals(1, searches)
        assertEquals(1, recommendationAsks)
    }

    @Test
    fun aTitleWithNoLettersIsNotAskedAbout() = runTest {
        assertEquals(emptyList(), recommender().forTitle("???", allowAdult = false))
        assertEquals(0, searches)
    }
}
