package app.thraize.nori.data.remote

import app.thraize.nori.core.network.NoriJson
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Answers to GET requests, kept on disk (in the OS-clearable cache folder), so a title, a list or a chapter list that was
 * asked for recently is not asked for again, even after the app restarts. Each answer remembers when it was stored and
 * the server's `ETag` / `Last-Modified`, which lets a stale one be re-checked with a tiny "has this changed?" request
 * (a 304 with no body) instead of downloading it all again.
 *
 * One cache folder per source, so a refresh of one source never touches another's answers.
 */
class ResponseCache(
    private val fs: FileSystem,
    private val dir: Path,
    @OptIn(ExperimentalTime::class)
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    @Serializable
    private class Header(val url: String, val at: Long, val etag: String? = null, val modified: String? = null)

    class Entry(val body: String, val storedAt: Long, val etag: String?, val lastModified: String?) {
        /** Whether it is younger than [maxAgeMs] at [nowMs]. */
        fun isFresh(maxAgeMs: Long, nowMs: Long): Boolean = nowMs - storedAt in 0 until maxAgeMs
    }

    fun now(): Long = now.invoke()

    private fun fileFor(url: String): Path = dir / (url.encodeUtf8().sha256().hex() + ".json")

    fun read(url: String): Entry? = try {
        val file = fileFor(url)
        if (!fs.exists(file)) {
            null
        } else {
            val text = fs.read(file) { readUtf8() }
            val split = text.indexOf('\n')
            val header = NoriJson.decodeFromString(Header.serializer(), text.substring(0, split))
            // The file name is a hash of the URL: make sure it really is this URL's answer.
            if (header.url != url) null else Entry(text.substring(split + 1), header.at, header.etag, header.modified)
        }
    } catch (e: Exception) {
        null // unreadable or half-written: treated as never stored
    }

    fun write(url: String, body: String, etag: String? = null, lastModified: String? = null) {
        if (body.length > MAX_ENTRY_CHARS) return
        try {
            fs.createDirectories(dir)
            val file = fileFor(url)
            val tmp = dir / "${file.name}.tmp"
            val header = NoriJson.encodeToString(Header.serializer(), Header(url, now(), etag, lastModified))
            fs.write(tmp) { writeUtf8(header); writeUtf8("\n"); writeUtf8(body) }
            fs.atomicMove(tmp, file)
        } catch (e: Exception) {
            // A cache that can't write just doesn't cache.
        }
    }

    /** The server said "unchanged": keep the stored body and count it as fresh again. */
    fun touch(url: String, entry: Entry) = write(url, entry.body, entry.etag, entry.lastModified)

    /** Forget everything stored here (pull to refresh). */
    fun clear() {
        try {
            if (fs.exists(dir)) fs.deleteRecursively(dir)
        } catch (e: Exception) {
            // nothing to do
        }
    }

    /** Keeps the folder from growing without bound: past [limitBytes], the oldest answers go first. */
    fun trim(limitBytes: Long = 60L * 1024 * 1024) {
        try {
            if (!fs.exists(dir)) return
            val files = fs.list(dir).mapNotNull { p -> fs.metadataOrNull(p)?.let { m -> Triple(p, m.size ?: 0L, m.lastModifiedAtMillis ?: 0L) } }
            var total = files.sumOf { it.second }
            if (total <= limitBytes) return
            for ((path, size, _) in files.sortedBy { it.third }) {
                fs.delete(path)
                total -= size
                if (total <= limitBytes * 3 / 4) break
            }
        } catch (e: Exception) {
            // best effort
        }
    }

    private companion object {
        /** One answer is not kept past this size (the biggest real one, a 2 MB chapter list, fits comfortably). */
        const val MAX_ENTRY_CHARS = 4_000_000
    }
}
