package app.thraize.nori.data.pages

import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.core.storage.AppScope
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.FileSystem
import okio.Path
import kotlin.time.TimeSource

class PageFetchException(message: String) : Exception(message)

/**
 * One page to fetch. MangaDex pages need nothing extra; MANGA Plus pages need a view token
 * header and arrive XOR-scrambled with a per-page key.
 */
class PageRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** Hex key the downloaded bytes are scrambled with, if any. */
    val xorKeyHex: String? = null,
    /** Only MangaDex@Home nodes are told about loads. */
    val reportToMangaDexNetwork: Boolean = true,
)

/** Undoes MANGA Plus' scrambling: every byte XORed with the key, repeating. Empty key = unchanged. */
fun xorDecode(bytes: ByteArray, key: ByteArray): ByteArray {
    if (key.isEmpty()) return bytes
    for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor key[i % key.size].toInt()).toByte()
    return bytes
}

fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "Odd-length hex key" }
    return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/**
 * Downloads a single page image to disk.
 *
 * Uses the bare image client (no auth headers, ever: MangaDex@Home nodes are third parties) and
 * reports every load to the MangaDex@Home network, as the API docs require.
 */
class PageFetcher(
    private val images: HttpClient,
    private val fs: FileSystem,
    private val app: AppScope,
) {
    /** Returns the number of bytes written to [target]. */
    suspend fun fetch(url: String, target: Path): Long = fetch(PageRequest(url), target)

    suspend fun fetch(request: PageRequest, target: Path): Long {
        val url = request.url
        val started = TimeSource.Monotonic.markNow()
        var response: HttpResponse? = null
        try {
            response = images.get(url) { request.headers.forEach { (k, v) -> header(k, v) } }
            if (!response.status.isSuccess()) throw PageFetchException("HTTP ${response.status.value} for ${redact(url)}")
            val raw: ByteArray = response.body()
            if (raw.isEmpty()) throw PageFetchException("Empty image for ${redact(url)}")
            val bytes = request.xorKeyHex?.let { xorDecode(raw, hexToBytes(it)) } ?: raw

            withContext(Dispatchers.IO) {
                val dir = target.parent!!
                fs.createDirectories(dir)
                val partial = dir / "${target.name}.part"
                fs.write(partial) { write(bytes) }
                fs.atomicMove(partial, target)
            }
            if (request.reportToMangaDexNetwork) report(
                url = url,
                success = true,
                bytes = bytes.size.toLong(),
                durationMs = started.elapsedNow().inWholeMilliseconds,
                cached = response.headers["X-Cache"]?.startsWith("HIT") == true,
            )
            return bytes.size.toLong()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (request.reportToMangaDexNetwork) report(
                url = url,
                success = false,
                bytes = 0, // no usable response (or an error page we don't count)
                durationMs = started.elapsedNow().inWholeMilliseconds,
                cached = response?.headers?.get("X-Cache")?.startsWith("HIT") == true,
            )
            throw e
        }
    }

    /** Fire-and-forget; reporting problems must never break reading or downloading. */
    private fun report(url: String, success: Boolean, bytes: Long, durationMs: Long, cached: Boolean) {
        // Only third-party MangaDex@Home nodes are reported; first-party hosts are not.
        val host = runCatching { Url(url).host }.getOrNull() ?: return
        if (host == "mangadex.org" || host.endsWith(".mangadex.org")) return

        val body = buildJsonObject {
            put("url", JsonPrimitive(url))
            put("success", success)
            put("bytes", bytes)
            put("duration", durationMs)
            put("cached", cached)
        }.toString().encodeToByteArray()

        app.scope.launch {
            runCatching {
                // Content-Type must be exactly application/json (no charset parameter).
                images.post(NoriConfig.MDH_REPORT_URL) { setBody(ByteArrayContent(body, ContentType.Application.Json)) }
            }
        }
    }
}

/** MANGA Plus page URLs carry a signed hash; keep it out of logs and error messages. */
private fun redact(url: String) = url.substringBefore('?')
