package app.thraize.nori.data

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.ResponseCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SingleFlightTest {
    @Test
    fun callersAskingForTheSameKeyAtOnceShareOneRun() = runTest {
        val flight = SingleFlight<String, Int>()
        var runs = 0
        val answers = (1..5).map { async { flight.run("k") { runs++; delay(100); 42 } } }.awaitAll()

        assertEquals(List(5) { 42 }, answers)
        assertEquals(1, runs)
    }

    @Test
    fun differentKeysDoNotWaitForEachOther() = runTest {
        val flight = SingleFlight<String, String>()
        var runs = 0
        val a = async { flight.run("a") { runs++; delay(100); "a" } }
        val b = async { flight.run("b") { runs++; delay(100); "b" } }

        assertEquals("a" to "b", a.await() to b.await())
        assertEquals(2, runs)
    }

    @Test
    fun aFailureReachesEveryoneWhoWaitedAndTheNextAskTriesAgain() = runTest {
        val flight = SingleFlight<String, String>()
        var runs = 0
        val first = (1..3).map { async { runCatching { flight.run("k") { runs++; delay(50); error("boom") } } } }.awaitAll()
        assertEquals(3, first.count { it.isFailure })
        assertEquals(1, runs)

        assertEquals("ok", flight.run("k") { runs++; "ok" })
        assertEquals(2, runs)
    }

    @Test
    fun whenTheOneDoingTheWorkIsCancelledAWaiterTakesOverInsteadOfFailing() = runTest {
        val flight = SingleFlight<String, String>()
        var runs = 0
        val gate = CompletableDeferred<Unit>()
        val leader = launch { flight.run("k") { runs++; gate.await(); "leader" } }
        advanceUntilIdle()
        val waiter = async { flight.run("k") { runs++; "waiter" } }
        advanceUntilIdle()

        leader.cancel()
        advanceUntilIdle()

        assertEquals("waiter", waiter.await())
        assertEquals(2, runs)
    }

    /** On the main thread a waiter carries on the moment the work ends, inside the call that ended it. It used to find the dead work there for ever. */
    @Test
    fun aWaiterResumedOnTheSpotTakesOverInsteadOfSpinning() = runTest {
        val flight = SingleFlight<String, String>()
        // Outside the test's own scope and on a real thread, so that a spinning waiter fails this test instead of hanging it.
        val apart = CoroutineScope(Dispatchers.Default)
        val answer = apart.async {
            val gate = CompletableDeferred<Unit>()
            val leader = launch(start = CoroutineStart.UNDISPATCHED) { flight.run("k") { gate.await(); "leader" } }
            val waiter = async(Dispatchers.Unconfined) { flight.run("k") { "waiter" } }
            leader.cancel()
            waiter.await()
        }
        try {
            assertEquals("waiter", withContext(Dispatchers.Default) { withTimeoutOrNull(5.seconds) { answer.await() } })
        } finally {
            // A spinning waiter would otherwise keep its thread busy for the rest of the test run.
            apart.cancel()
        }
    }

    @Test
    fun ttlCacheLoadsOnceWhenManyAskAtOnce() = runTest {
        val cache = TtlCache<String, String>()
        var loads = 0
        val answers = (1..6).map { async { cache.getOrLoad("home") { loads++; delay(200); "list" } } }.awaitAll()

        assertEquals(List(6) { "list" }, answers)
        assertEquals(1, loads)
        // and it is remembered afterwards
        assertEquals("list", cache.getOrLoad("home") { loads++; "other" })
        assertEquals(1, loads)
    }
}

class ResponseCacheTest {
    private val fs = FakeFileSystem()
    private val dir = "/cache/http/test".toPath()
    private var clock = 1_000_000L
    private var requests = 0
    private val seenHeaders = mutableListOf<Map<String, String>>()

    /** A site that answers with [body] and an ETag, and says 304 to anyone who already has that ETag. */
    private fun fetcher(body: () -> String = { "answer" }, etag: String? = "v1", status: HttpStatusCode = HttpStatusCode.OK): HtmlFetcher {
        val engine = MockEngine { request ->
            requests++
            seenHeaders += request.headers.entries().associate { it.key to it.value.first() }
            if (etag != null && request.headers[HttpHeaders.IfNoneMatch] == etag) {
                respond("", HttpStatusCode.NotModified)
            } else {
                respond(body(), status, if (etag != null) headersOf(HttpHeaders.ETag, etag) else headersOf())
            }
        }
        return HtmlFetcher(HttpClient(engine) { expectSuccess = false }, RateLimiter(0), ResponseCache(fs, dir) { clock })
    }

    @Test
    fun aFreshAnswerIsReusedWithoutAnyRequestEvenAfterARestart() = runTest {
        assertEquals("answer", fetcher().get("https://x/list", ttl = 15.minutes))
        assertEquals(1, requests)

        clock += 5.minutes.inWholeMilliseconds
        // A new fetcher over the same folder is what the app looks like after a relaunch.
        assertEquals("answer", fetcher().get("https://x/list", ttl = 15.minutes))
        assertEquals(1, requests)
    }

    @Test
    fun aStaleAnswerIsCheckedWithItsETagAndAnUnchangedPageCostsNoDownload() = runTest {
        val f = fetcher()
        f.get("https://x/list", ttl = 15.minutes)
        clock += 20.minutes.inWholeMilliseconds

        assertEquals("answer", f.get("https://x/list", ttl = 15.minutes))

        assertEquals(2, requests)
        assertEquals("v1", seenHeaders.last()[HttpHeaders.IfNoneMatch])
        // The 304 made it fresh again.
        assertEquals("answer", f.get("https://x/list", ttl = 15.minutes))
        assertEquals(2, requests)
    }

    @Test
    fun aChangedPageIsDownloadedAgainWhenTheETagNoLongerMatches() = runTest {
        var body = "old"
        fetcher({ body }, etag = "v1").get("https://x/p", ttl = 1.minutes)
        clock += 2.minutes.inWholeMilliseconds
        body = "new"
        // The site now has a different ETag, so it does not say 304.
        val engine = MockEngine { respond("new", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "v2")) }
        val f = HtmlFetcher(HttpClient(engine) { expectSuccess = false }, RateLimiter(0), ResponseCache(fs, dir) { clock })

        assertEquals("new", f.get("https://x/p", ttl = 1.minutes))
    }

    @Test
    fun withoutATtlNothingIsStoredAndEveryAskGoesToTheSite() = runTest {
        val f = fetcher()
        f.get("https://x/pages")
        f.get("https://x/pages")

        assertEquals(2, requests)
    }

    @Test
    fun aFailedRequestIsNeverStored() = runTest {
        val f = fetcher(body = { "nope" }, etag = null, status = HttpStatusCode.NotFound)
        assertFailsWith<Exception> { f.get("https://x/gone", ttl = 15.minutes) }
        assertNull(ResponseCache(fs, dir) { clock }.read("https://x/gone"))
    }

    @Test
    fun forgetMakesTheNextAskGoToTheSiteAgain() = runTest {
        val f = fetcher(etag = null)
        f.get("https://x/list", ttl = 15.minutes)
        f.forget()
        f.get("https://x/list", ttl = 15.minutes)

        assertEquals(2, requests)
    }

    @Test
    fun trimShrinksAFolderThatIsTooBig() {
        val cache = ResponseCache(fs, dir) { clock }
        cache.write("https://x/1", "a".repeat(1_000))
        clock += 1_000
        cache.write("https://x/2", "b".repeat(1_000))

        cache.trim(limitBytes = 1_500)

        assertEquals(1, fs.list(dir).size)
    }
}
