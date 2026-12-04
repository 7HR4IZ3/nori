package app.thraize.nori.data

import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.data.pages.PageFetcher
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.pages.hexToBytes
import app.thraize.nori.data.pages.xorDecode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MangaPlusPagesTest {
    @Test
    fun xorWithARepeatingKeyIsItsOwnInverse() {
        val key = hexToBytes("8b03")
        val original = byteArrayOf(1, 2, 3, 4, 5)
        val scrambled = xorDecode(original.copyOf(), key)

        assertEquals(
            listOf(1 xor 0x8b, 2 xor 0x03, 3 xor 0x8b, 4 xor 0x03, 5 xor 0x8b).map { it.toByte() },
            scrambled.toList(),
        )
        assertContentEquals(original, xorDecode(scrambled, key))
    }

    @Test
    fun emptyKeyLeavesBytesAlone() {
        assertContentEquals(byteArrayOf(9, 8), xorDecode(byteArrayOf(9, 8), ByteArray(0)))
    }

    @Test
    fun mangaPlusPagesAreDecodedSentWithTheViewTokenAndNeverReportedToMangaDex() = runTest {
        val key = hexToBytes("a1b2c3")
        val jpegStart = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16, 1, 2, 3, 4)
        val scrambled = xorDecode(jpegStart.copyOf(), key)
        val requests = mutableListOf<io.ktor.client.request.HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respond(scrambled, HttpStatusCode.OK)
        }
        val fs = FakeFileSystem()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val fetcher = PageFetcher(HttpClient(engine) { expectSuccess = false }, fs, AppScope(scope))

        val target = "/pages/001.jpg".toPath()
        fetcher.fetch(
            PageRequest(
                url = "https://jumpg-assets.tokyo-cdn.com/secure/title/1/chapter/2/manga_page/super_high/1.jpg?hash=h&expires=1",
                headers = mapOf("Plus-Vw-Token" to "tok"),
                xorKeyHex = "a1b2c3",
                reportToMangaDexNetwork = false,
            ),
            target,
        )

        assertContentEquals(jpegStart, fs.read(target) { readByteArray() })
        assertEquals(1, requests.size, "no MangaDex@Home report may be sent for another publisher's pages")
        assertEquals("tok", requests.single().headers["Plus-Vw-Token"])
        assertTrue(fs.list("/pages".toPath()).none { it.name.endsWith(".part") })
    }
}
