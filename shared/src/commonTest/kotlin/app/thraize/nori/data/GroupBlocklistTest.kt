package app.thraize.nori.data

import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.MangaDexApi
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Readers can hide a scanlation group, which MangaDex asks of apps that show its chapters. */
class GroupBlocklistTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private fun chapter(id: String, number: String, group: String, pages: Int) =
        """{"id":"$id","attributes":{"chapter":"$number","pages":$pages,"translatedLanguage":"en"},""" +
            """"relationships":[{"id":"g-$group","type":"scanlation_group","attributes":{"name":"$group"}}]}"""

    private fun repository(settings: Settings): MangaRepository {
        val feed = listOf(
            chapter("a1", "1", "Alpha", pages = 30), // Alpha's upload is the longer one, so it wins when both are shown
            chapter("b1", "1", "Beta", pages = 20),
            chapter("a2", "2", "Alpha", pages = 25),
        ).joinToString(",", "{\"result\":\"ok\",\"total\":3,\"data\":[", "]}")
        val engine = MockEngine { respond(feed, HttpStatusCode.OK, jsonHeaders) }
        val api = MangaDexApi(HttpClient(engine) { install(ContentNegotiation) { json(NoriJson) }; expectSuccess = false }, RateLimiter(0))
        val scores = CommunityScores(AniListApi(HttpClient(MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }), RateLimiter(0)))
        return MangaRepository(api, settings, emptyList(), scores, workContext = EmptyCoroutineContext)
    }

    @Test
    fun aBlockedGroupsChaptersDisappearAndAnotherGroupsUploadTakesTheirPlace() = runTest {
        val settings = settingsForTest()
        settings.update { it.copy(blockedGroups = setOf("alpha")) } // the name's case does not matter
        val chapters = repository(settings).chapters("manga-1")

        assertEquals(listOf("b1"), chapters.map { it.id })
        assertTrue(chapters.none { it.group == "Alpha" })
    }

    @Test
    fun withNothingBlockedEveryChapterListsAsBefore() = runTest {
        val chapters = repository(settingsForTest()).chapters("manga-1")

        assertEquals(listOf("a2", "a1"), chapters.map { it.id })
    }

    @Test
    fun hidingAGroupTakesEffectAtOnceEvenForAListAlreadyKept() = runTest {
        val settings = settingsForTest()
        val repository = repository(settings)
        assertEquals(listOf("a2", "a1"), repository.chapters("manga-1").map { it.id })

        settings.update { it.copy(blockedGroups = setOf("Alpha")) }
        assertEquals(listOf("b1"), repository.chapters("manga-1").map { it.id })

        settings.update { it.copy(blockedGroups = emptySet()) }
        assertEquals(listOf("a2", "a1"), repository.chapters("manga-1").map { it.id })
    }

    @Test
    fun groupNamesMatchWithoutRegardToCase() {
        val settings = settingsForTest()
        settings.update { it.copy(blockedGroups = setOf("Some Group")) }

        assertTrue(settings.isBlockedGroup("some group"))
        assertFalse(settings.isBlockedGroup("Another Group"))
        assertFalse(settings.isBlockedGroup(null))
    }
}
